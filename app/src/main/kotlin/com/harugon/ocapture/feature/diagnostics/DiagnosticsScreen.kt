package com.harugon.ocapture.feature.diagnostics

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.harugon.ocapture.AppContainer
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.BusyIndicator
import com.harugon.ocapture.core.designsystem.ExpandableCard
import com.harugon.ocapture.core.designsystem.LabeledValue
import com.harugon.ocapture.core.designsystem.MonoValue
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.ScreenNote
import com.harugon.ocapture.core.designsystem.SectionCard
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.designsystem.WavyProgress
import com.harugon.ocapture.core.model.CameraCapabilityReport
import com.harugon.ocapture.core.model.ExposureMath
import com.harugon.ocapture.core.model.LensCapability
import com.harugon.ocapture.core.model.LensFacing
import com.harugon.ocapture.core.model.OCaptureJson
import com.harugon.ocapture.core.model.StreamProbeResult
import com.harugon.ocapture.data.ErrorReporter
import com.harugon.ocapture.ui.CollectMessages
import com.harugon.ocapture.ui.MessageChannel
import com.harugon.ocapture.ui.ScreenScaffold
import com.harugon.ocapture.ui.UiMessage
import com.harugon.ocapture.ui.formatDateTime
import com.harugon.ocapture.ui.lensName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DiagnosticsViewModel(private val c: AppContainer) : ViewModel() {
    val report: StateFlow<CameraCapabilityReport?> = c.capabilities.report
    val busy = MutableStateFlow<String?>(null)
    private val msg = MessageChannel()
    val messages = msg.messages

    init {
        viewModelScope.launch { if (report.value == null) runCatching { c.capabilities.load() } }
    }

    fun reprobe() = viewModelScope.launch {
        busy.value = "probe"
        runCatching { c.capabilities.load(force = true) }.onFailure { ErrorReporter.report(it, "diagnostics.probe"); msg.send(UiMessage(R.string.msg_probe_failed, listOf(it.message ?: ""))) }
        busy.value = null
    }

    /** 実際にセッションを生成して撮影し、申告値と実測値を記録する（CAM-004）。 */
    fun measure(lens: LensCapability) = viewModelScope.launch {
        busy.value = lens.lens.key
        try {
            val results = c.measurement.measure(lens, onProgress = { combo -> busy.value = "${lens.lens.key}: ${combo.name}" })
            c.capabilities.updateMeasured(lens.lens.key, results)
            msg.send(UiMessage(R.string.msg_measure_done, listOf(results.count { it.captureSucceeded == true }, results.size)))
        } catch (e: Exception) {
            ErrorReporter.report(e, "diagnostics.measure")
            msg.send(UiMessage(R.string.msg_probe_failed, listOf(e.message ?: e.javaClass.simpleName)))
        } finally {
            busy.value = null
        }
    }

    fun export(context: Context, uri: Uri) = viewModelScope.launch {
        val r = report.value ?: return@launch
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openOutputStream(uri, "w")?.use { it.write(OCaptureJson.pretty.encodeToString(CameraCapabilityReport.serializer(), r).toByteArray()) }
            }.isSuccess
        }
        msg.send(UiMessage((if (ok) R.string.msg_diag_exported else R.string.msg_diag_export_failed), emptyList()))
    }
}

/** 端末診断（仕様書4.2節・CAM-004）。申告値と実測値を区別して表示する。 */
@Composable
fun DiagnosticsScreen(vm: DiagnosticsViewModel, onBack: () -> Unit) {
    val report by vm.report.collectAsState()
    val busy by vm.busy.collectAsState()
    val ctx = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let { vm.export(ctx, it) } }
    CollectMessages(vm.messages, snackbar)
    ScreenScaffold(
        title = stringResource(R.string.nav_diagnostics),
        onBack = onBack,
        snackbar = snackbar,
        actions = {
            IconButton(onClick = { vm.reprobe() }, enabled = busy == null) { Icon(Icons.Default.Refresh, stringResource(R.string.reprobe)) }
            IconButton(onClick = { exporter.launch("ocapture_diagnostics.json") }, enabled = report != null) { Icon(Icons.Default.Share, stringResource(R.string.export_json)) }
        },
    ) { mod ->
        Column(mod.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            ScreenNote(stringResource(R.string.diag_intro))
            if (busy != null) {
                WavyProgress(Modifier.fillMaxWidth())
                Text(stringResource(R.string.diag_busy), style = MaterialTheme.typography.bodyMedium)
            }
            val r = report
            if (r == null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                    BusyIndicator(Modifier.size(40.dp))
                    Text(stringResource(R.string.loading))
                }
                return@Column
            }
            SectionCard(stringResource(R.string.device)) {
                LabeledValue(stringResource(R.string.meta_device), "${r.device.manufacturer} ${r.device.model} (${r.device.device})")
                LabeledValue("Android", "${r.device.androidRelease} (SDK ${r.device.sdkInt})")
                LabeledValue(stringResource(R.string.security_patch), r.device.securityPatch ?: "—")
                LabeledValue(stringResource(R.string.probed_at), formatDateTime(r.probedAtEpochMs))
                Text(r.device.fingerprint, style = MonoValue, color = OColors.OnSurfaceVariant)
                r.notes.forEach { Text(it, color = OColors.Adjust) }
            }
            r.lenses.forEach { l -> LensCard(l, busy == null) { vm.measure(l) } }
        }
    }
}

@Composable
private fun LensCard(l: LensCapability, enabled: Boolean, onMeasure: () -> Unit) {
    ExpandableCard(lensName(l), summary = facingLabel(l.lens.facing)) {
        LabeledValue(stringResource(R.string.diag_lens_id), l.lens.key)
        LabeledValue(stringResource(R.string.diag_hw_level), l.hardwareLevel.name)
        LabeledValue(stringResource(R.string.meta_focal_length), l.lens.focalLengthsMm.joinToString { "%.2f".format(it) } + " mm" +
            (l.lens.equivalentFocalLengthMm?.let { " (≈%.0f mm)".format(it) } ?: ""))
        LabeledValue(stringResource(R.string.meta_aperture), l.lens.apertures.joinToString { "f/%.2f".format(it) })
        LabeledValue(stringResource(R.string.diag_fov), l.lens.horizontalFovDeg?.let { "%.1f°".format(it) } ?: "—")
        LabeledValue(stringResource(R.string.diag_sensor), l.lens.pixelArraySize?.let { "${it.width}×${it.height}" } ?: "—")
        LabeledValue(stringResource(R.string.diag_min_focus), l.lens.minFocusDistanceDiopter?.let { d -> if (d > 0) "%.1f D (%.0f mm)".format(d, 1000 / d) else stringResource(R.string.fixed_focus) } ?: "—")
        LabeledValue(stringResource(R.string.diag_focus_calibration), l.lens.focusDistanceCalibration ?: "—")
        LabeledValue("ISO", l.isoRange?.let { "${it.lower}–${it.upper}" } ?: "—")
        LabeledValue(stringResource(R.string.meta_shutter), l.exposureTimeRangeNs?.let { "${ExposureMath.formatShutter(it.lower)} – ${ExposureMath.formatShutter(it.upper)}" } ?: "—")
        LabeledValue("RAW", yes(l.rawSupported))
        LabeledValue(stringResource(R.string.manual_exposure), yes(l.manualSensor))
        LabeledValue(stringResource(R.string.diag_manual_wb), yes(l.manualPostProcessing))
        LabeledValue(stringResource(R.string.capture_mode_max_resolution), yes(l.ultraHighResolutionSensor))
        LabeledValue(stringResource(R.string.diag_logical), yes(l.logicalMultiCamera))
        LabeledValue(stringResource(R.string.diag_intrinsics), l.intrinsics?.let { "fx %.0f fy %.0f".format(it.fx, it.fy) } ?: stringResource(R.string.not_provided))
        LabeledValue(stringResource(R.string.diag_jpeg_max), l.jpegSizes.maxByOrNull { it.pixels }?.let { "${it.width}×${it.height}" } ?: "—")
        LabeledValue(stringResource(R.string.diag_raw_max), l.rawSizes.maxByOrNull { it.pixels }?.let { "${it.width}×${it.height}" } ?: "—")
        if (l.maxResolutionJpegSizes.isNotEmpty()) LabeledValue(stringResource(R.string.diag_maxres_jpeg), l.maxResolutionJpegSizes.maxBy { it.pixels }.let { "${it.width}×${it.height}" })
        LabeledValue(stringResource(R.string.diag_extensions), l.extensions.ifEmpty { listOf("—") }.joinToString())
        Text(l.capabilities.joinToString(), style = MonoValue, color = OColors.Unknown)
        Text(stringResource(R.string.diag_streams), modifier = Modifier.padding(top = Spacing.s), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.diag_legend), color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Row { Text("", Modifier.weight(1f)); listOf("1", "2", "3").forEach { Text(it, Modifier.width(28.dp), style = MonoValue) } }
        l.streams.forEach { s -> StreamRow(s) }
        Button(onClick = onMeasure, enabled = enabled) { Text(stringResource(R.string.measure_streams)) }
    }
}

@Composable
private fun StreamRow(s: StreamProbeResult) {
    Row {
        Text(s.combination.name, Modifier.weight(1f), style = MonoValue, color = if (s.usable) OColors.Matched else OColors.Error)
        listOf(s.queried, s.sessionCreated, s.captureSucceeded).forEach { v ->
            Text(when (v) { true -> "✓"; false -> "✗"; null -> "·" }, Modifier.width(28.dp), style = MonoValue,
                color = when (v) { true -> OColors.Matched; false -> OColors.Error; null -> OColors.Unknown })
        }
    }
    s.detail?.let { Text(it, style = MonoValue, color = OColors.Unknown) }
}

@Composable
private fun yes(b: Boolean) = stringResource(if (b) R.string.yes else R.string.no)

@Composable
private fun facingLabel(f: LensFacing) = stringResource(
    when (f) {
        LensFacing.BACK -> R.string.facing_back
        LensFacing.FRONT -> R.string.facing_front
        LensFacing.EXTERNAL -> R.string.facing_external
        LensFacing.UNKNOWN -> R.string.unknown
    },
)
