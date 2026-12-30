package com.harugon.ocapture.feature.gallery

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.harugon.ocapture.AppContainer
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.ChoiceSelector
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.ScreenNote
import com.harugon.ocapture.core.designsystem.SectionCard
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.designsystem.WavyProgress
import com.harugon.ocapture.core.model.CaptureRecord
import com.harugon.ocapture.core.model.CompositeOperation
import com.harugon.ocapture.core.model.ExposureMath
import com.harugon.ocapture.core.vision.Compositor
import com.harugon.ocapture.core.vision.OpenCv
import com.harugon.ocapture.data.ErrorReporter
import com.harugon.ocapture.ui.ProblemCard
import com.harugon.ocapture.ui.ScreenScaffold
import com.harugon.ocapture.ui.formatDateTime
import com.harugon.ocapture.ui.label
import com.harugon.ocapture.ui.rememberCaptureBitmap
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CompositeUiState(
    val sources: List<CaptureRecord> = emptyList(),
    val operation: CompositeOperation = CompositeOperation.FOCUS_STACK,
    val running: Boolean = false,
    val result: CaptureRecord? = null,
    val error: String? = null,
)

/** 合成処理（Phase 4）。原本は変更せず、結果を派生画像として処理履歴とともに保存する。 */
class CompositeViewModel(private val c: AppContainer, ids: List<String>) : ViewModel() {
    val state = MutableStateFlow(CompositeUiState())
    val storage = c.storage

    init {
        viewModelScope.launch {
            val sources = c.repository.captures(ids).filter { it.hasJpeg }.sortedBy { it.capturedAtEpochMs }
            state.value = state.value.copy(sources = sources, operation = suggest(sources))
        }
    }

    /** ブラケットの種類から既定の処理を選ぶ。 */
    private fun suggest(sources: List<CaptureRecord>): CompositeOperation {
        val plan = sources.firstOrNull()?.metadata?.warnings?.firstOrNull { it.startsWith("bracket-plan:") }?.substringAfter(":")
        return when (plan) {
            "Exposure" -> CompositeOperation.EXPOSURE_FUSION
            "Burst" -> CompositeOperation.MULTI_FRAME_DENOISE
            else -> CompositeOperation.FOCUS_STACK
        }
    }

    fun select(op: CompositeOperation) {
        state.value = state.value.copy(operation = op, result = null, error = null)
    }

    fun run() {
        val st = state.value
        if (st.running || st.sources.size < 2) return
        viewModelScope.launch {
            state.value = st.copy(running = true, result = null, error = null)
            try {
                val record = withContext(Dispatchers.Default) {
                    check(OpenCv.ensureInitialized()) { "OpenCV unavailable" }
                    c.storage.clearWork()
                    val files = st.sources.mapIndexed { i, r ->
                        val f = r.metadata.files.first { it.mimeType == "image/jpeg" }
                        c.storage.copyToWork(f.uri, "src_$i.jpg") ?: error("cannot read ${f.fileName}")
                    }
                    val times = st.sources.map { it.metadata.exposureTimeNs.actual ?: it.metadata.exposureTimeNs.requested ?: 0L }
                    val out = Compositor.run(st.operation, files, if (times.all { it > 0 }) times else null)
                    val outFile = File(files.first().parentFile, "composite.jpg")
                    try {
                        check(Compositor.writeJpeg(out.image, outFile, 95)) { "write failed" }
                        val params = out.parameters + mapOf(
                            "frames" to st.sources.size.toString(),
                            "exposures" to times.joinToString(",") { ExposureMath.formatShutter(it) },
                        )
                        c.captureService.saveComposite(st.sources, outFile, st.operation, params, out.image.cols(), out.image.rows())
                    } finally {
                        out.image.release()
                    }
                }
                state.value = state.value.copy(result = record)
            } catch (e: Exception) {
                ErrorReporter.report(e, "gallery.composite")
                state.value = state.value.copy(error = e.message ?: e.javaClass.simpleName)
            } finally {
                c.storage.clearWork()
                state.value = state.value.copy(running = false)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompositeScreen(vm: CompositeViewModel, onBack: () -> Unit, openCapture: (String) -> Unit) {
    val st by vm.state.collectAsState()
    ScreenScaffold(compact = true, title = stringResource(R.string.composite_title), onBack = onBack) { mod ->
        Column(mod.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            ScreenNote(stringResource(R.string.composite_intro))
            SectionCard(stringResource(R.string.composite_sources, st.sources.size)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    st.sources.forEach { r -> SourceThumb(vm, r) }
                }
                if (st.sources.size < 2) Text(stringResource(R.string.composite_need_two), color = OColors.Error, style = MaterialTheme.typography.bodyMedium)
            }
            SectionCard(stringResource(R.string.composite_operation)) {
                ChoiceSelector(CompositeOperation.entries, st.operation, label = { label(it) }, onSelect = vm::select)
                Text(stringResource(when (st.operation) {
                    CompositeOperation.FOCUS_STACK -> R.string.op_focus_stack_desc
                    CompositeOperation.EXPOSURE_FUSION -> R.string.op_exposure_fusion_desc
                    CompositeOperation.HDR_MERGE -> R.string.op_hdr_desc
                    CompositeOperation.MULTI_FRAME_DENOISE -> R.string.op_denoise_desc
                    CompositeOperation.MULTI_FRAME_SUPER_RESOLUTION -> R.string.op_super_resolution_desc
                }), color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            if (st.running) {
                Text(stringResource(R.string.composite_running), style = MaterialTheme.typography.bodyMedium)
                WavyProgress(Modifier.fillMaxWidth())
            }
            Button(shapes = ButtonDefaults.shapes(), onClick = vm::run, enabled = !st.running && st.sources.size >= 2, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.composite_run)) }
            ScreenNote(stringResource(R.string.composite_note))
            st.error?.let { ProblemCard(stringResource(R.string.composite_failed), it) }
            st.result?.let { r ->
                SectionCard(stringResource(R.string.composite_result), icon = Icons.Default.Check) {
                    val bmp = rememberCaptureBitmap(vm.storage, r, 1600)
                    bmp?.let { Image(it.asImageBitmap(), stringResource(R.string.composite_result), Modifier.fillMaxWidth().height(320.dp), contentScale = ContentScale.Fit) }
                    OutlinedButton(onClick = { openCapture(r.captureId) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.composite_open)) }
                }
            }
            Spacer(Modifier.height(Spacing.l))
        }
    }
}

/** 合成する元の写真。見分けられるよう、縮小画像に明るさとピントの値を添える。 */
@Composable
private fun SourceThumb(vm: CompositeViewModel, r: CaptureRecord) {
    val bmp = rememberCaptureBitmap(vm.storage, r, 320)
    Column(Modifier.width(104.dp), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Box(Modifier.size(104.dp).clip(MaterialTheme.shapes.medium).background(OColors.SurfaceHigh)) {
            bmp?.let { Image(it.asImageBitmap(), stringResource(R.string.photo_taken_at, formatDateTime(r.capturedAtEpochMs)), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        Text(
            listOfNotNull(r.metadata.exposureTimeNs.actual?.let { ExposureMath.formatShutter(it) }, r.metadata.focusDistanceDiopter.actual?.let { "%.2f D".format(it) }).joinToString(" · "),
            style = MaterialTheme.typography.labelSmall, color = OColors.OnSurfaceVariant,
        )
    }
}
