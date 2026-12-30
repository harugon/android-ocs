package com.harugon.ocapture.feature.kit

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.harugon.ocapture.AppContainer
import com.harugon.ocapture.core.model.KitExisting
import com.harugon.ocapture.core.model.KitImportRecord
import com.harugon.ocapture.core.model.KitPlan
import com.harugon.ocapture.core.model.KitPlanner
import com.harugon.ocapture.core.model.KitPresetPolicy
import com.harugon.ocapture.core.model.KitProblem
import com.harugon.ocapture.core.model.KitProblemKind
import com.harugon.ocapture.core.model.KitTaskTarget
import com.harugon.ocapture.core.model.ReferenceImage
import com.harugon.ocapture.core.model.ShootingKit
import com.harugon.ocapture.core.storage.ImageOps
import com.harugon.ocapture.core.storage.KitReadResult
import com.harugon.ocapture.core.storage.KitReader
import com.harugon.ocapture.data.ErrorReporter
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 確認画面に出す参考画像。 */
class KitThumbnail(val name: String, val bitmap: Bitmap)

sealed interface KitImportState {
    /** ファイルを選ぶ前。 */
    data object Idle : KitImportState

    data object Reading : KitImportState

    /** 読み込む前の確認。まだ何も書き込んでいない。 */
    data class Ready(
        val kit: ShootingKit,
        val existing: KitExisting,
        val thumbnails: List<KitThumbnail>,
        val plan: KitPlan,
        val presetPolicy: KitPresetPolicy = KitPresetPolicy.ADD_COPY,
    ) : KitImportState

    data class Importing(val ready: Ready) : KitImportState

    data class Done(val plan: KitPlan) : KitImportState

    /** 読み込めなかった。何も追加していない。 */
    data class Failed(val problem: KitProblem) : KitImportState
}

/** 撮影キット（参考画像・プリセット・タスク）をまとめて読み込む（仕様書11.6節）。 */
class KitImportViewModel(private val c: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow<KitImportState>(KitImportState.Idle)
    val state: StateFlow<KitImportState> = _state.asStateFlow()

    /** ファイルを読んで中身を確かめ、確認画面を出す。ここではまだ何も書き込まない。 */
    fun open(context: Context, uri: Uri, fallbackSessionName: String) {
        if (_state.value is KitImportState.Reading || _state.value is KitImportState.Importing) return
        _state.value = KitImportState.Reading
        viewModelScope.launch {
            _state.value = withContext(Dispatchers.IO) {
                try {
                    prepare(context, uri, fallbackSessionName)
                } catch (_: OutOfMemoryError) {
                    KitImportState.Failed(KitProblem(KitProblemKind.TOO_LARGE))
                }
            }
        }
    }

    private suspend fun prepare(context: Context, uri: Uri, fallbackSessionName: String): KitImportState {
        val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readAtMost(KitReader.MAX_FILE_BYTES + 1) } }.getOrNull()
            ?: return KitImportState.Failed(KitProblem(KitProblemKind.READ_ERROR))
        val kit = when (val r = KitReader.read(bytes)) {
            is KitReadResult.Failure -> return KitImportState.Failed(r.problems.first())
            is KitReadResult.Success -> r.kit
        }
        // 開けない画像が1枚でもあれば、書き込む前に止める
        val thumbnails = kit.references.distinctBy { it.id }.map { r ->
            val bmp = runCatching { ImageOps.decodeUpright({ r.bytes.inputStream() }, THUMBNAIL_EDGE) }.getOrNull()
                ?: return KitImportState.Failed(KitProblem(KitProblemKind.INVALID_IMAGE, r.name))
            KitThumbnail(r.name, bmp)
        }
        sessionName = fallbackSessionName
        fileName = context.displayName(uri)
        val existing = c.repository.kitExisting()
        return KitImportState.Ready(kit, existing, thumbnails, plan(kit, existing, KitPresetPolicy.ADD_COPY, null))
    }

    private var sessionName = ""
    private var fileName = ""

    private fun plan(kit: ShootingKit, existing: KitExisting, policy: KitPresetPolicy, target: KitTaskTarget?) = KitPlanner.plan(
        kit, existing, System.currentTimeMillis(), sessionName, policy, target,
    ) { UUID.randomUUID().toString() }

    fun setPresetPolicy(policy: KitPresetPolicy) {
        val r = _state.value as? KitImportState.Ready ?: return
        // プリセットの扱いでタスクの比べ方も変わるため、入れ先は決め直す
        _state.value = r.copy(presetPolicy = policy, plan = plan(r.kit, r.existing, policy, null))
    }

    fun setTaskTarget(target: KitTaskTarget) {
        val r = _state.value as? KitImportState.Ready ?: return
        _state.value = r.copy(plan = plan(r.kit, r.existing, r.presetPolicy, target))
    }

    /** 確認した内容を書き込む。失敗したら、作りかけの画像ファイルも消して元に戻す。 */
    fun import() {
        val ready = _state.value as? KitImportState.Ready ?: return
        if (ready.plan.isEmpty) return
        _state.value = KitImportState.Importing(ready)
        viewModelScope.launch {
            // 画面を閉じても途中で止めない
            _state.value = withContext(NonCancellable + Dispatchers.IO) { write(ready.plan, ready.kit.name.ifBlank { fileName }) }
        }
    }

    private suspend fun write(plan: KitPlan, name: String): KitImportState {
        val prepared = mutableListOf<ReferenceImage>()
        return try {
            for (image in plan.newReferences) {
                val ref = c.referenceService.prepare(image)
                if (ref == null) {
                    prepared.forEach(c.referenceService::discard)
                    return KitImportState.Failed(KitProblem(KitProblemKind.INVALID_IMAGE, image.name))
                }
                prepared += ref
            }
            c.repository.importKit(prepared, plan, KitImportRecord.of(UUID.randomUUID().toString(), name, System.currentTimeMillis(), plan))
            KitImportState.Done(plan)
        } catch (e: Exception) {
            prepared.forEach(c.referenceService::discard)
            ErrorReporter.report(e, "kit.import")
            KitImportState.Failed(KitProblem(KitProblemKind.WRITE_ERROR, detail = e.message.orEmpty()))
        }
    }

    private fun Context.displayName(uri: Uri): String = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment.orEmpty()

    private fun InputStream.readAtMost(limit: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (out.size() < limit) {
            val n = read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private companion object {
        const val THUMBNAIL_EDGE = 360
    }
}
