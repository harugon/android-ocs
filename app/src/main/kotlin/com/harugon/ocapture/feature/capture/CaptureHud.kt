package com.harugon.ocapture.feature.capture

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import com.harugon.ocapture.R
import com.harugon.ocapture.core.camera.EngineState
import com.harugon.ocapture.core.camera.LiveCaptureInfo
import com.harugon.ocapture.core.designsystem.BadgeShape
import com.harugon.ocapture.core.designsystem.DarkPalette
import com.harugon.ocapture.core.designsystem.IconBadge
import com.harugon.ocapture.core.designsystem.MonoValue
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.designsystem.StatusDot
import com.harugon.ocapture.core.designsystem.hudSurface
import com.harugon.ocapture.core.model.AlignmentMode
import com.harugon.ocapture.core.model.AutoShutter
import com.harugon.ocapture.core.model.ExposureMath
import com.harugon.ocapture.ui.color
import com.harugon.ocapture.ui.guidanceText
import com.harugon.ocapture.ui.label
import com.harugon.ocapture.ui.lensLabel
import com.harugon.ocapture.ui.matchValue
import com.harugon.ocapture.ui.presetName

/*
 * 撮影画面のプレビュー上に重ねる表示（HUD）。写真を隠しすぎないよう、半透明の面と白文字で統一する。
 * 数値やレンズの一覧は「くわしい情報を出す」をオンにしたときだけ出す。ふだんの表示は SimpleHud.kt。
 * 撮影画面はテーマ設定にかかわらず常にダーク配色（DarkPalette）で描く。
 */

private val HudText = Color.White
private val HudTextDim = Color.White.copy(alpha = 0.7f)

/** 必須項目がすべて一致し、低信頼の項目もない状態。 */
internal val CaptureUiState.fullyMatched: Boolean
    get() = alignment?.match?.let { it.allRequiredMatched && !it.hasLowConfidence } == true

@Composable
internal fun CaptureTopBar(
    state: CaptureUiState,
    thermal: Int,
    onSelectLens: (String) -> Unit,
    onMenu: () -> Unit,
    onTitle: () -> Unit,
    onSettings: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.85f), Color.Black.copy(alpha = 0.55f), Color.Transparent)))
            .padding(horizontal = Spacing.xs, vertical = Spacing.xxs)
            .padding(bottom = Spacing.s),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onMenu, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Default.Menu, stringResource(R.string.action_menu), tint = HudText) }
            Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(onClick = onTitle).padding(horizontal = Spacing.xs, vertical = Spacing.xxs)) {
                Text(state.preset?.let { presetName(it) } ?: stringResource(R.string.preset_none), color = HudText, fontWeight = FontWeight.SemiBold, maxLines = 1)
                val sub = buildString {
                    append(state.spec?.let { s -> (s.jpegSize ?: s.rawSize)?.let { "${it.width}×${it.height} " } } ?: "")
                    state.task?.let { append("· ${it.subjectName}") }
                    state.cut?.let { append(" / $it") }
                }
                if (sub.isNotBlank()) Text(sub, color = HudTextDim, fontSize = 11.sp, maxLines = 1)
            }
            if (thermal >= android.os.PowerManager.THERMAL_STATUS_MODERATE) {
                Icon(Icons.Default.Thermostat, stringResource(R.string.thermal_warning), tint = DarkPalette.adjust, modifier = Modifier.padding(Spacing.xs))
            }
            if (state.settingsLocked) {
                Icon(Icons.Default.Lock, stringResource(R.string.settings_locked), tint = DarkPalette.accent, modifier = Modifier.padding(Spacing.xs).size(18.dp))
            }
            FilledTonalIconButton(
                onClick = onSettings,
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Color.White.copy(alpha = 0.14f), contentColor = HudText),
            ) { Icon(Icons.Default.Tune, stringResource(R.string.action_settings)) }
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.s),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.backLenses.size > 1) {
                // レンズ切替は一つの角丸の面にまとめ、選択中のレンズを白く塗る
                Row(Modifier.hudSurface(RoundedCornerShape(50)).padding(Spacing.xxs), horizontalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                    state.backLenses.forEach { l -> HudChip(lensLabel(l), selected = l.lens.key == state.lensKey) { onSelectLens(l.lens.key) } }
                }
            } else {
                state.backLenses.forEach { l -> HudChip(lensLabel(l), selected = true) { onSelectLens(l.lens.key) } }
            }
            HudChip(label(state.config.format), selected = false, onClick = onSettings)
            HudChip(label(state.config.mode), selected = false, accent = state.precision, onClick = onSettings)
        }
    }
}

/** 撮影画面用の小さなチップ。選択中は白地に黒文字。 */
@Composable
private fun HudChip(text: String, selected: Boolean, accent: Boolean = false, onClick: () -> Unit) {
    val effects = MaterialTheme.motionScheme.fastEffectsSpec<Color>()
    val bg by animateColorAsState(if (selected) Color.White else Color.Black.copy(alpha = 0.45f), effects, label = "hudChipBg")
    val fg by animateColorAsState(if (selected) Color.Black else if (accent) DarkPalette.primary else HudText, effects, label = "hudChipFg")
    Text(
        text,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(bg)
            .then(if (selected) Modifier else Modifier.border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50)))
            .clickable(onClick = onClick).padding(horizontal = Spacing.m, vertical = 6.dp),
        color = fg,
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        maxLines = 1,
    )
}

@Composable
internal fun CaptureStatusStrip(state: CaptureUiState, live: LiveCaptureInfo?, unsupported: Set<String>, engine: EngineState) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.s, vertical = Spacing.xxs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        val hasReadout = live != null || state.quality != null
        if (hasReadout) {
            Row(
                Modifier.hudSurface(RoundedCornerShape(50), alpha = 0.5f).padding(horizontal = Spacing.m, vertical = Spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                live?.iso?.let { Text("ISO $it", style = MonoValue, color = HudText) }
                live?.exposureTimeNs?.let { Text(ExposureMath.formatShutter(it), style = MonoValue, color = HudText) }
                live?.focusDistanceDiopter?.let { d ->
                    Text(ExposureMath.diopterToMm(d)?.let { "%.0fmm".format(it) } ?: "∞", style = MonoValue, color = HudText)
                }
                live?.activePhysicalId?.let { Text("P$it", style = MonoValue, color = HudTextDim) }
                state.quality?.let { q ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        StatusDot(color(q.worst), size = 8.dp)
                        Text(label(q.worst), style = MonoValue, color = HudText)
                    }
                }
            }
        }
        val paused = (engine as? EngineState.Ready)?.analysisPaused == true
        val notices = buildList {
            if (paused) add(stringResource(R.string.analysis_paused_notice) to DarkPalette.adjust)
            if (!state.analysisEnabled) add(stringResource(R.string.analysis_disabled_notice) to DarkPalette.unknown)
            if (unsupported.isNotEmpty()) add(stringResource(R.string.unsupported_settings, unsupported.joinToString()) to DarkPalette.error)
            if (state.compatibility.isNotEmpty()) add(stringResource(R.string.compat_warning, state.compatibility.size) to DarkPalette.adjust)
            if (state.analysis?.featureAspectMismatch == true) add(stringResource(R.string.reference_aspect_mismatch) to DarkPalette.adjust)
            if (engine is EngineState.Error) add(stringResource(R.string.camera_error_state, engine.message) to DarkPalette.error)
        }
        notices.forEach { (text, c) -> HudNotice(text, c) }
        BracketProgress(state)
    }
}

/** 連続撮影（ブラケット・連写）の進み具合。撮っている間だけ出す。 */
@Composable
internal fun BracketProgress(state: CaptureUiState) {
    state.bracketProgress?.let { (i, n) ->
        Column(Modifier.hudSurface(alpha = 0.5f).padding(horizontal = Spacing.m, vertical = Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(stringResource(R.string.bracket_progress, i, n), color = HudText, fontSize = 12.sp)
            LinearWavyProgressIndicator(progress = { i.toFloat() / n }, modifier = Modifier.fillMaxWidth(), color = DarkPalette.primary, trackColor = Color.White.copy(alpha = 0.2f))
        }
    }
}

/** 色付きの点と短い文で示す注意書き。 */
@Composable
private fun HudNotice(text: String, color: Color) {
    Row(
        Modifier.hudSurface(RoundedCornerShape(10.dp), alpha = 0.5f).padding(horizontal = Spacing.s, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        StatusDot(color, size = 7.dp)
        Text(text, color = HudText, fontSize = 11.sp)
    }
}

/** 位置合わせの案内。状態に応じて左端の色帯が変わる（一致＝緑、低信頼＝紫、調整中＝橙）。 */
@Composable
internal fun GuidancePanel(state: CaptureUiState) {
    val g = state.guidance
    val match = state.alignment?.match
    val visible = match != null || g.isNotEmpty()
    AnimatedVisibility(visible, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        val tone = when {
            state.fullyMatched -> DarkPalette.matched
            match?.hasLowConfidence == true -> DarkPalette.lowConfidence
            g.isEmpty() -> DarkPalette.unknown
            else -> DarkPalette.adjust
        }
        val badge = when {
            state.fullyMatched -> GuidanceBadge(Icons.Default.Check, BadgeShape.Cookie9)
            match?.hasLowConfidence == true -> GuidanceBadge(Icons.Default.QuestionMark, BadgeShape.Pentagon)
            g.isEmpty() -> GuidanceBadge(Icons.Default.HourglassEmpty, BadgeShape.Circle)
            else -> GuidanceBadge(Icons.Default.OpenWith, BadgeShape.Clover4)
        }
        Row(
            Modifier.padding(horizontal = Spacing.m, vertical = Spacing.xs).fillMaxWidth().hudSurface().padding(Spacing.s + Spacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            // 状態ごとに図形とアイコンを変え、色を見分けにくい場面でも一目で分かるようにする
            val pop = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
            AnimatedContent(badge, transitionSpec = { (scaleIn(pop) + fadeIn()) togetherWith fadeOut() }, label = "guidanceBadge") { b ->
                IconBadge(b.icon, size = 40.dp, tint = Color.Black, container = tone, shape = b.shape)
            }
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                when {
                    state.fullyMatched -> Text(stringResource(R.string.guidance_all_matched), color = DarkPalette.matched, fontWeight = FontWeight.Bold)
                    match?.hasLowConfidence == true -> Text(stringResource(R.string.guidance_low_confidence), color = DarkPalette.lowConfidence)
                    g.isEmpty() -> Text(stringResource(R.string.guidance_measuring), color = DarkPalette.unknown)
                }
                g.take(3).forEach { AnimatedContent(guidanceText(it), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "guidance") { t ->
                    Text(t, color = HudText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                } }
            }
        }
    }
}

/** 案内パネル先頭のバッジ（状態ごとのアイコンと図形）。 */
private data class GuidanceBadge(val icon: ImageVector, val shape: BadgeShape)

@Composable
internal fun PrecisionPanel(state: CaptureUiState, maxHeight: Dp) {
    val match = state.alignment?.match ?: return
    val items = match.items.filter { it.kind in match.required }
    if (items.isEmpty()) return
    Column(
        Modifier.padding(horizontal = Spacing.m, vertical = Spacing.xs).fillMaxWidth().heightIn(max = maxHeight)
            .hudSurface().verticalScroll(rememberScrollState()).padding(Spacing.m),
        verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.precision_panel_title), color = HudText, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            match.overallScore?.let { Text(stringResource(R.string.overall_score, (it * 100).toInt()), style = MonoValue, color = HudTextDim) }
        }
        items.forEach { i ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusDot(color(i.state))
                Text(label(i.kind), color = HudText, fontSize = 12.sp, modifier = Modifier.width(110.dp))
                Text(matchValue(i), style = MonoValue, color = HudText, modifier = Modifier.weight(1f))
                Text(label(i.state), color = color(i.state), fontSize = 11.sp)
            }
        }
        state.alignment?.pose?.let { p ->
            Text(stringResource(R.string.pose_summary, p.distanceMm, p.confidence * 100, p.markerCount, p.reprojectionErrorPx), style = MonoValue, color = HudTextDim)
        }
        state.alignment?.feature?.let { f ->
            Text(stringResource(R.string.feature_summary, f.inliers, f.matches, f.inlierRatio * 100, f.confidence * 100), style = MonoValue, color = HudTextDim)
        }
        if (state.intrinsicsSource != null && AlignmentMode.MARKER in state.modes) {
            Text(stringResource(R.string.intrinsics_source, state.intrinsicsSource), color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp)
        }
    }
}

@Composable
internal fun ShutterBar(
    state: CaptureUiState,
    engine: EngineState,
    vertical: Boolean,
    onShutter: () -> Unit,
    onThumb: () -> Unit,
    /** 小さなボタンの下に名前を出す。 */
    labels: Boolean,
    /** シャッターをはさんで写真と反対側に置くボタン。 */
    trailing: @Composable () -> Unit,
) {
    val thumb: @Composable () -> Unit = {
        val open = stringResource(R.string.last_capture)
        Box(
            Modifier.size(56.dp).clip(ThumbShape).background(DarkPalette.surfaceHigh)
                .border(2.dp, Color.White.copy(alpha = 0.85f), ThumbShape)
                .clickable(role = Role.Button, onClick = onThumb).semantics { contentDescription = open },
        ) {
            Crossfade(state.lastThumbnail, label = "lastThumb") { bmp ->
                if (bmp != null) {
                    Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    // まだ撮っていないときも、何のボタンか分かるようにする
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.PhotoLibrary, null, tint = HudTextDim, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }
    val shutter: @Composable () -> Unit = { ShutterButton(state, engine, onShutter) }
    val side: @Composable (Int, @Composable () -> Unit) -> Unit = { label, content ->
        if (labels) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.xs), modifier = Modifier.width(72.dp)) {
                content()
                // ボタン自体に読み上げ用の名前があるので、下の文字は読み上げない
                Text(stringResource(label), color = HudText, fontSize = 12.sp, maxLines = 1, modifier = Modifier.clearAndSetSemantics { })
            }
        } else {
            content()
        }
    }
    if (vertical) {
        // 横向き：上から撮り方（くわしい表示では自動シャッター）・シャッター・サムネイル
        Column(
            Modifier.fillMaxHeight().background(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                .padding(horizontal = Spacing.m, vertical = Spacing.xl),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            side(R.string.simple_composition, trailing)
            shutter()
            side(R.string.simple_photos, thumb)
        }
    } else {
        Row(
            Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                .padding(horizontal = Spacing.xl, vertical = Spacing.l),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            side(R.string.simple_photos, thumb)
            shutter()
            side(R.string.simple_composition, trailing)
        }
    }
}

/** 自動シャッターのオン・オフ（くわしい表示のときだけ画面に出す。ふだんは設定の中にある）。 */
@Composable
internal fun AutoShutterButton(state: CaptureUiState, onAuto: () -> Unit, onRearm: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(72.dp), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
        val target = when (state.autoShutter) {
            AutoShutter.State.DISABLED -> HudText
            AutoShutter.State.ARMED -> DarkPalette.primary
            AutoShutter.State.HOLDING -> DarkPalette.matched
            AutoShutter.State.FIRED, AutoShutter.State.WAITING_FOR_EXIT -> DarkPalette.accent
        }
        val autoColor by animateColorAsState(target, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "autoColor")
        val on = state.autoShutter != AutoShutter.State.DISABLED
        // オンにすると円から角丸四角へ形が変わる（Expressive のトグルボタン）
        FilledIconToggleButton(
            checked = on,
            onCheckedChange = { onAuto() },
            shapes = IconButtonDefaults.toggleableShapes(),
            modifier = Modifier.size(IconButtonDefaults.mediumContainerSize()),
            colors = IconButtonDefaults.filledIconToggleButtonColors(
                containerColor = Color.White.copy(alpha = 0.14f),
                contentColor = HudText,
                checkedContainerColor = autoColor,
                checkedContentColor = Color.Black,
            ),
        ) {
            Icon(Icons.Default.AutoMode, stringResource(R.string.auto_shutter))
        }
        Text(
            when (state.autoShutter) {
                AutoShutter.State.DISABLED -> stringResource(R.string.auto_off)
                AutoShutter.State.ARMED -> stringResource(R.string.auto_armed)
                AutoShutter.State.HOLDING -> stringResource(R.string.auto_holding)
                AutoShutter.State.FIRED, AutoShutter.State.WAITING_FOR_EXIT -> stringResource(R.string.auto_fired)
            },
            color = autoColor, fontSize = 10.sp, maxLines = 1,
            modifier = Modifier.clickable(enabled = state.autoShutter == AutoShutter.State.WAITING_FOR_EXIT || state.autoShutter == AutoShutter.State.FIRED, onClick = onRearm),
        )
    }
}

/** 直前の撮影のサムネイルと、撮り方のボタンの形。 */
internal val ThumbShape = RoundedCornerShape(18.dp)

/**
 * シャッターボタン。押している間はバネのように縮み、必須項目がそろうと円から波形の円（Cookie）へ
 * 形を変えて少し回転する（Material 3 Expressive の図形の変形）。撮影中は外周が波打つインジケーターになる。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShutterButton(state: CaptureUiState, engine: EngineState, onShutter: () -> Unit) {
    val ready = engine is EngineState.Ready && !state.capturing
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motion = MaterialTheme.motionScheme
    val matched = state.fullyMatched
    val scale by animateFloatAsState(if (pressed) 0.84f else 1f, motion.fastSpatialSpec(), label = "shutterScale")
    val morphProgress by animateFloatAsState(if (matched) 1f else 0f, motion.defaultSpatialSpec(), label = "shutterMorph")
    val ring by animateColorAsState(if (matched) DarkPalette.matched else Color.White, motion.defaultEffectsSpec(), label = "shutterRing")
    val disc by animateColorAsState(if (ready) Color.White else Color.White.copy(alpha = 0.35f), motion.defaultEffectsSpec(), label = "shutterDisc")
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    val path = remember { Path() }
    val matrix = remember { Matrix() }
    val label = stringResource(R.string.action_shutter)
    Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
        if (state.capturing) {
            CircularWavyProgressIndicator(Modifier.fillMaxSize(), color = ring, trackColor = Color.White.copy(alpha = 0.2f))
        } else {
            Box(Modifier.fillMaxSize().border(4.dp, ring, CircleShape))
        }
        Canvas(
            Modifier.size(66.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale; rotationZ = morphProgress * 40f }
                .clickable(interactionSource = interaction, indication = null, enabled = ready, role = Role.Button, onClick = onShutter)
                .semantics { contentDescription = label },
        ) {
            morph.toPath(morphProgress, path)
            matrix.reset()
            matrix.scale(size.width, size.height)
            path.transform(matrix)
            drawPath(path, disc)
        }
    }
}

/** 自動シャッターの待機中に、撮影までの残り時間を円弧で示す。 */
@Composable
internal fun AutoShutterRing(state: CaptureUiState) {
    if (state.autoShutter != AutoShutter.State.HOLDING) return
    Canvas(Modifier.fillMaxSize()) {
        val r = size.minDimension * 0.18f
        val topLeft = Offset(center.x - r, center.y - r)
        drawCircle(Color.Black.copy(alpha = 0.35f), r, center, style = Stroke(10f))
        drawArc(DarkPalette.matched, -90f, 360f * state.autoShutterProgress, false, topLeft = topLeft, size = Size(2 * r, 2 * r), style = Stroke(10f, cap = StrokeCap.Round))
    }
}

/** 撮影した瞬間にプレビューを白く光らせ、撮れたことを目で分かるようにする。 */
@Composable
internal fun CaptureFlash(capturing: Boolean) {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(capturing) {
        if (capturing) {
            alpha.snapTo(0.55f)
            alpha.animateTo(0f, tween(durationMillis = 260))
        }
    }
    if (alpha.value > 0f) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = alpha.value)))
}
