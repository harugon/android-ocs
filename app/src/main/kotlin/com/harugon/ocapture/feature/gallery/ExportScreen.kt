package com.harugon.ocapture.feature.gallery

import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.harugon.ocapture.AppContainer
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.ChoiceSelector
import com.harugon.ocapture.core.designsystem.ExpandableCard
import com.harugon.ocapture.core.designsystem.LabeledSwitch
import com.harugon.ocapture.core.designsystem.MonoValue
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.ScreenNote
import com.harugon.ocapture.core.designsystem.SectionCard
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.designsystem.WavyProgress
import com.harugon.ocapture.core.model.AspectRatioOption
import com.harugon.ocapture.core.model.CaptureRecord
import com.harugon.ocapture.core.model.ExportContent
import com.harugon.ocapture.core.model.ExportOptions
import com.harugon.ocapture.core.model.FileNameTemplate
import com.harugon.ocapture.core.model.ResizeOption
import com.harugon.ocapture.core.storage.ExportNaming
import com.harugon.ocapture.core.storage.ExportResult
import com.harugon.ocapture.core.storage.ExportTarget
import com.harugon.ocapture.core.storage.ExtraFile
import com.harugon.ocapture.core.storage.ImageOps
import com.harugon.ocapture.data.ErrorReporter
import com.harugon.ocapture.ui.ProblemCard
import com.harugon.ocapture.ui.ScreenScaffold
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ExportUiState(
    val records: List<CaptureRecord> = emptyList(),
    val options: ExportOptions = ExportOptions(),
    val running: Boolean = false,
    val progress: Pair<Int, Int>? = null,
    val result: ExportResult? = null,
    val error: String? = null,
)

class ExportViewModel(private val c: AppContainer, private val ids: List<String>) : ViewModel() {
    val state = MutableStateFlow(ExportUiState())

    init {
        viewModelScope.launch {
            val opts = c.preferences.settings.first().exportOptions
            state.value = state.value.copy(records = c.repository.captures(ids).sortedBy { it.capturedAtEpochMs }, options = opts)
        }
    }

    fun update(transform: (ExportOptions) -> ExportOptions) {
        state.value = state.value.copy(options = transform(state.value.options), result = null)
    }

    fun export(target: ExportTarget) {
        val st = state.value
        if (st.running) return
        viewModelScope.launch {
            c.preferences.update { it.copy(exportOptions = st.options) }
            state.value = st.copy(running = true, result = null, error = null, progress = 0 to st.records.size)
            try {
                val names = buildNames(st.records)
                val extras = if (ExportContent.COMPARISON in st.options.contents && st.records.size >= 2) listOfNotNull(comparison(st.records[0], st.records[1])) else emptyList()
                val result = c.exportManager.export(st.records, st.options, target, naming = { names[it.captureId] ?: ExportNaming() }, extras = extras,
                    onProgress = { i, n -> state.value = state.value.copy(progress = i to n) })
                state.value = state.value.copy(result = result)
            } catch (e: Exception) {
                ErrorReporter.report(e, "gallery.export")
                state.value = state.value.copy(error = e.message ?: e.javaClass.simpleName)
            } finally {
                state.value = state.value.copy(running = false)
            }
        }
    }

    private suspend fun buildNames(records: List<CaptureRecord>): Map<String, ExportNaming> = records.associate { r ->
        val session = r.sessionId?.let { c.repository.session(it) }
        val project = session?.projectId?.let { c.repository.project(it) }
        val task = r.taskId?.let { c.repository.task(it) }
        r.captureId to ExportNaming(
            project = project?.name, session = session?.name, task = task?.subjectName,
            preset = r.metadata.presetSnapshot?.name, lens = r.metadata.physicalCameraId.actual ?: r.metadata.cameraId,
        )
    }

    /** 比較画像（左右並べ）を書き出し用に生成する（14.1節）。 */
    private suspend fun comparison(a: CaptureRecord, b: CaptureRecord): ExtraFile? = withContext(Dispatchers.IO) {
        fun load(r: CaptureRecord): Bitmap? {
            val f = r.metadata.files.firstOrNull { it.mimeType == "image/jpeg" } ?: return null
            return ImageOps.decodeUpright({ c.storage.openInput(f.uri) }, 2048)
        }
        val ba = load(a) ?: return@withContext null
        val bb = load(b) ?: return@withContext null
        val h = minOf(ba.height, bb.height)
        val wa = ba.width * h / ba.height
        val wb = bb.width * h / bb.height
        val out = Bitmap.createBitmap(wa + wb, h, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawBitmap(ba, null, android.graphics.Rect(0, 0, wa, h), null)
            drawBitmap(bb, null, android.graphics.Rect(wa, 0, wa + wb, h), null)
        }
        val bytes = ByteArrayOutputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 92, it); it.toByteArray() }
        ba.recycle(); bb.recycle(); out.recycle()
        ExtraFile("compare_${a.captureId}_${b.captureId}.jpg", "image/jpeg", bytes)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportScreen(vm: ExportViewModel, onBack: () -> Unit) {
    val st by vm.state.collectAsState()
    val o = st.options
    val treeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) vm.export(ExportTarget.Folder(uri))
    }
    val zipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri != null) vm.export(ExportTarget.Zip(uri))
    }
    ScreenScaffold(compact = true, title = stringResource(R.string.export_title, st.records.size), onBack = onBack) { mod ->
        Column(mod.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            ScreenNote(stringResource(R.string.export_offline_note))
            SectionCard(stringResource(R.string.export_contents), subtitle = stringResource(R.string.export_original_note)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    ExportContent.entries.forEach { c ->
                        val on = c in o.contents
                        FilterChip(selected = on, onClick = { vm.update { it.copy(contents = if (c in it.contents) it.contents - c else it.contents + c) } },
                            label = { Text(stringResource(contentLabel(c))) },
                            leadingIcon = if (on) ({ Icon(Icons.Default.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }) else null)
                    }
                }
                if (o.contents.isEmpty()) Text(stringResource(R.string.export_pick_content), color = OColors.Error, style = MaterialTheme.typography.bodySmall)
                LabeledSwitch(stringResource(R.string.export_zip), o.zip, onChange = { z -> vm.update { it.copy(zip = z) } })
            }
            ExpandableCard(
                stringResource(R.string.export_derived),
                summary = listOf(o.aspect?.label ?: stringResource(R.string.aspect_native), resizeLabel(o.resize)).joinToString(" · "),
                initiallyExpanded = o.requiresDerived,
            ) {
                Text(stringResource(R.string.crop_frame), style = MaterialTheme.typography.labelLarge)
                ChoiceSelector(listOf<AspectRatioOption?>(null) + AspectRatioOption.PRESETS, o.aspect, { it?.label ?: stringResource(R.string.aspect_native) }, { a -> vm.update { it.copy(aspect = a) } })
                Text(stringResource(R.string.export_resize), style = MaterialTheme.typography.labelLarge)
                ChoiceSelector(ResizeOption.PRESETS, o.resize, { resizeLabel(it) }, { r -> vm.update { it.copy(resize = r) } })
                if (o.requiresDerived) {
                    Text(stringResource(R.string.jpeg_quality_value, o.jpegQuality), style = MaterialTheme.typography.labelLarge)
                    Slider(o.jpegQuality.toFloat(), { v -> vm.update { it.copy(jpegQuality = v.roundToInt()) } }, valueRange = 50f..100f)
                }
                Text(stringResource(R.string.export_derived_note), color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            val nameErrors = FileNameTemplate.validate(o.fileNameTemplate)
            val example = st.records.firstOrNull()?.let { r ->
                FileNameTemplate.render(o.fileNameTemplate, FileNameTemplate.Values(epochMs = r.capturedAtEpochMs, sequence = 1, captureId = r.captureId, preset = r.metadata.presetSnapshot?.name))
            }
            ExpandableCard(stringResource(R.string.export_naming), summary = example?.let { stringResource(R.string.template_preview, it) }, initiallyExpanded = nameErrors.isNotEmpty()) {
                OutlinedTextField(o.fileNameTemplate, { t -> vm.update { it.copy(fileNameTemplate = t) } }, label = { Text(stringResource(R.string.file_name_template)) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, isError = nameErrors.isNotEmpty(),
                    supportingText = if (nameErrors.isNotEmpty()) ({ Text(stringResource(R.string.template_invalid)) }) else null)
                example?.let { Text(stringResource(R.string.template_preview, it), style = MonoValue) }
                Text(stringResource(R.string.template_variables, FileNameTemplate.VARIABLES.joinToString(" ") { "{$it}" }), style = MonoValue, color = OColors.OnSurfaceVariant)
            }
            st.progress?.takeIf { st.running }?.let { (i, n) ->
                Text(stringResource(R.string.export_running, i, n), style = MaterialTheme.typography.bodyMedium)
                WavyProgress(progress = { if (n == 0) 0f else i.toFloat() / n }, modifier = Modifier.fillMaxWidth())
            }
            Button(
                shapes = ButtonDefaults.shapes(),
                enabled = !st.running && st.records.isNotEmpty() && o.contents.isNotEmpty() && nameErrors.isEmpty(),
                onClick = { if (o.zip) zipLauncher.launch("ocapture_export_${System.currentTimeMillis()}.zip") else treeLauncher.launch(null) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(if (o.zip) R.string.export_choose_zip else R.string.export_choose_folder)) }
            st.result?.let { r ->
                SectionCard(
                    stringResource(if (r.errors.isEmpty()) R.string.export_done else R.string.export_done_partly),
                    icon = if (r.errors.isEmpty()) Icons.Default.Check else Icons.Default.ErrorOutline,
                ) {
                    Text(stringResource(R.string.export_written, r.written.size), style = MaterialTheme.typography.bodyMedium)
                    if (r.errors.isNotEmpty()) {
                        Text(stringResource(R.string.export_some_failed, r.errors.size), color = OColors.Error, style = MaterialTheme.typography.bodyMedium)
                        r.errors.forEach { Text(it, color = OColors.OnSurfaceVariant, style = MonoValue) }
                    }
                }
            }
            st.error?.let { ProblemCard(stringResource(R.string.export_failed), it) }
            Spacer(Modifier.height(Spacing.l))
        }
    }
}

@Composable
private fun resizeLabel(r: ResizeOption): String = when (r) {
    ResizeOption.Original -> stringResource(R.string.resize_original)
    is ResizeOption.LongEdge -> stringResource(R.string.resize_long_edge, r.pixels)
}

private fun contentLabel(c: ExportContent) = when (c) {
    ExportContent.ORIGINAL -> R.string.content_original
    ExportContent.JPEG -> R.string.content_jpeg
    ExportContent.RAW -> R.string.content_raw
    ExportContent.METADATA -> R.string.content_metadata
    ExportContent.COMPARISON -> R.string.content_comparison
}

