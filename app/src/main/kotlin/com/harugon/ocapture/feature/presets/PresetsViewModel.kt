package com.harugon.ocapture.feature.presets

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.harugon.ocapture.AppContainer
import com.harugon.ocapture.R
import com.harugon.ocapture.core.model.CalibrationProfile
import com.harugon.ocapture.core.model.CameraCapabilityReport
import com.harugon.ocapture.core.model.CapturePreset
import com.harugon.ocapture.core.model.CompatibilityIssue
import com.harugon.ocapture.core.model.MarkerBoard
import com.harugon.ocapture.core.model.PresetCompatibility
import com.harugon.ocapture.core.model.PresetValidator
import com.harugon.ocapture.core.model.ReferenceImage
import com.harugon.ocapture.core.storage.PresetImportResult
import com.harugon.ocapture.core.storage.PresetPackage
import com.harugon.ocapture.core.storage.PresetPackager
import com.harugon.ocapture.ui.MessageChannel
import com.harugon.ocapture.ui.UiMessage
import com.harugon.ocapture.ui.inDisplayOrder
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PresetsViewModel(private val c: AppContainer) : ViewModel() {
    val presets: StateFlow<List<CapturePreset>> = c.repository.presets.map { it.inDisplayOrder() }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val references: StateFlow<List<ReferenceImage>> = c.repository.referenceImages.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val boards: StateFlow<List<MarkerBoard>> = c.repository.markerBoards.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val calibrations: StateFlow<List<CalibrationProfile>> = c.repository.calibrations.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val report: StateFlow<CameraCapabilityReport?> = c.capabilities.report

    private val msg = MessageChannel()
    val messages = msg.messages

    init {
        viewModelScope.launch { if (c.capabilities.report.value == null) runCatching { c.capabilities.load() } }
    }

    suspend fun preset(id: String) = c.repository.preset(id)

    fun newPreset(name: String): CapturePreset {
        val now = System.currentTimeMillis()
        return CapturePreset(id = "user_" + UUID.randomUUID().toString().take(12), name = name, deviceModel = Build.MODEL, createdAtEpochMs = now, updatedAtEpochMs = now)
    }

    /** 保存。検証エラーがあれば保存せずに返す。 */
    suspend fun save(p: CapturePreset): List<String> {
        val lens = p.capture.lensKey?.let { report.value?.lens(it) }
        val withLens = if (lens != null) p.copy(lens = lens.lens) else p
        val errors = PresetValidator.validate(withLens)
        if (errors.isEmpty()) c.repository.savePreset(withLens.copy(updatedAtEpochMs = System.currentTimeMillis()))
        return errors
    }

    /** [name] という名前で複製し、できたものの ID を [onDone] に渡す。[instructions] は画面に出ていた説明（標準の撮り方では表示言語の文）。 */
    fun duplicate(p: CapturePreset, name: String, instructions: String, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val id = "user_" + UUID.randomUUID().toString().take(12)
            c.repository.savePreset(p.copy(id = id, name = name, instructions = instructions, builtIn = false, createdAtEpochMs = now, updatedAtEpochMs = now))
            onDone(id)
        }
    }

    fun delete(p: CapturePreset) {
        if (p.builtIn) return
        viewModelScope.launch { c.repository.deletePreset(p.id) }
    }

    /** この撮り方で撮影画面へ戻る。画面が閉じても選択が残るようにする。 */
    fun use(p: CapturePreset) {
        viewModelScope.launch(NonCancellable) { c.preferences.update { it.copy(lastPresetId = p.id) } }
    }

    fun compatibility(p: CapturePreset): List<CompatibilityIssue> {
        val lens = p.capture.lensKey?.let { report.value?.lens(it) }
        val calOk = p.calibrationProfileId == null || calibrations.value.any { it.id == p.calibrationProfileId }
        return PresetCompatibility.check(p, Build.MODEL, lens, calOk)
    }

    /** JSON（単体）またはZIP（基準画像・特徴点付き）で書き出す（10.5節）。 */
    fun export(context: Context, p: CapturePreset, uri: Uri, zip: Boolean) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = if (!zip) PresetPackager.toJson(p) else {
                        val ref = p.referenceImageId?.let { c.repository.referenceImage(it) }
                        val img = ref?.let { c.referenceStore.referenceFile(it.fileName).takeIf { f -> f.exists() }?.readBytes() }
                        val feat = ref?.featureSetId?.let { c.referenceStore.featureFile(it).takeIf { f -> f.exists() }?.readBytes() }
                        PresetPackager.toZip(PresetPackage(p, ref, img, feat))
                    }
                    context.contentResolver.openOutputStream(uri, "w")?.use { it.write(bytes) } ?: error("cannot open")
                }.isSuccess
            }
            msg.send(UiMessage((if (ok) R.string.msg_preset_exported else R.string.msg_preset_export_failed), emptyList()))
        }
    }

    /**
     * プリセットの読み込み（10.5節）。複数のファイルを選んだときは順に読み込み、最後にまとめて結果を出す。
     * 1つ失敗しても残りは読み込む。
     */
    fun import(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val imported = mutableListOf<String>()
            val failures = mutableListOf<String>()
            for (uri in uris) {
                when (val r = importOne(context, uri)) {
                    is ImportOutcome.Imported -> imported += r.name
                    is ImportOutcome.Failed -> failures += if (uris.size == 1) r.reason else "${displayName(context, uri)}: ${r.reason}"
                }
            }
            val message = when {
                uris.size == 1 && imported.size == 1 -> UiMessage(R.string.msg_preset_imported, listOf(imported.single()))
                uris.size == 1 -> UiMessage(R.string.msg_preset_import_failed, listOf(failures.single()))
                failures.isEmpty() -> UiMessage(R.string.msg_presets_imported, listOf(imported.size))
                else -> UiMessage(R.string.msg_presets_import_partial, listOf(imported.size, failures.size, failures.joinToString(" / ")))
            }
            msg.send(message)
        }
    }

    private sealed interface ImportOutcome {
        data class Imported(val name: String) : ImportOutcome
        data class Failed(val reason: String) : ImportOutcome
    }

    private suspend fun importOne(context: Context, uri: Uri): ImportOutcome {
        val result = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()?.let { PresetPackager.import(it) }
        }
        return when (result) {
            null -> ImportOutcome.Failed("read error")
            is PresetImportResult.Failure -> ImportOutcome.Failed(result.errors.joinToString("; "))
            is PresetImportResult.Success -> {
                val pkg = result.pkg
                var preset = pkg.preset
                // 既存IDや標準プリセットと衝突する場合は新しいIDで取り込む（上書きしない）
                if (preset.builtIn || c.repository.preset(preset.id) != null) {
                    preset = preset.copy(id = "user_" + UUID.randomUUID().toString().take(12), builtIn = false)
                }
                val ref = pkg.reference
                if (ref != null && pkg.referenceImage != null) {
                    withContext(Dispatchers.IO) {
                        val newRefId = if (c.repository.referenceImage(ref.id) != null) "ref_" + UUID.randomUUID().toString().take(12) else ref.id
                        val fileName = "$newRefId.jpg"
                        c.referenceStore.referenceFile(fileName).writeBytes(pkg.referenceImage!!)
                        val featName = pkg.features?.let { bytes -> "${newRefId}_import.feat".also { c.referenceStore.featureFile(it).writeBytes(bytes) } }
                        c.repository.saveReferenceImage(ref.copy(id = newRefId, fileName = fileName, featureSetId = featName))
                        preset = preset.copy(referenceImageId = newRefId, featureSetId = featName)
                    }
                }
                c.repository.savePreset(preset.copy(updatedAtEpochMs = System.currentTimeMillis()))
                ImportOutcome.Imported(preset.name)
            }
        }
    }

    /** 失敗したファイルを示すための表示名。取れなければ URI の末尾。 */
    private suspend fun displayName(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: uri.toString()
    }
}
