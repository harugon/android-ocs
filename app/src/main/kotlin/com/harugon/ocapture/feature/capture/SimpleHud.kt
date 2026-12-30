package com.harugon.ocapture.feature.capture

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.BadgeShape
import com.harugon.ocapture.core.designsystem.DarkPalette
import com.harugon.ocapture.core.designsystem.IconBadge
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.designsystem.hudSurface
import com.harugon.ocapture.core.model.AutoShutter
import com.harugon.ocapture.core.model.CaptureHint
import com.harugon.ocapture.core.model.CaptureTask
import com.harugon.ocapture.core.model.LensChoice
import com.harugon.ocapture.core.model.ReferenceImage
import com.harugon.ocapture.core.model.TaskStatus
import com.harugon.ocapture.ui.label
import com.harugon.ocapture.ui.shortGuidanceText
import kotlinx.coroutines.delay

/*
 * ふだんの撮影画面（12.1節）。撮るのに要るものだけをプレビューの上に置く。
 * 数値・レンズの一覧・構図カードの列は「くわしい情報を出す」をオンにしたときだけ出す（CaptureHud.kt）。
 */

/** 案内が一瞬だけ出たり消えたりしないよう、続いたときだけ切り替えるまでの時間。 */
private const val HINT_DEBOUNCE_MS = 350L

private val HudButtonColor = Color.Black.copy(alpha = 0.45f)

@Composable
private fun HudIconButton(icon: ImageVector, label: String, onClick: () -> Unit, highlighted: Boolean = false) {
    FilledTonalIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        modifier = Modifier.size(48.dp),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = if (highlighted) DarkPalette.primary else HudButtonColor,
            contentColor = if (highlighted) DarkPalette.onPrimary else Color.White,
        ),
    ) { Icon(icon, label) }
}

/** 上の帯：メニュー、いま撮るもの（撮影リストを使っているときだけ）、設定。 */
@Composable
internal fun SimpleTopBar(
    state: CaptureUiState,
    tasks: List<CaptureTask>,
    thermal: Int,
    onMenu: () -> Unit,
    onTasks: () -> Unit,
    onNext: () -> Unit,
    onSettings: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent)))
            .padding(horizontal = Spacing.s, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        HudIconButton(Icons.Default.Menu, stringResource(R.string.action_menu), onMenu)
        if (state.session != null) {
            // 横向きでは帯が画面いっぱいに伸びて被写体を隠すので、幅に上限を付けて左に寄せる
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                CurrentTask(state, tasks, onTasks, Modifier.weight(1f, fill = false).widthIn(max = 360.dp))
                val status = tasks.firstOrNull { it.id == state.task?.id }?.status
                // 撮り終えたら「次へ」を目立たせる
                if (state.task != null) {
                    HudIconButton(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.next_task), onNext, highlighted = status == TaskStatus.CAPTURED || status == TaskStatus.ACCEPTED)
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }
        if (thermal >= android.os.PowerManager.THERMAL_STATUS_MODERATE) {
            Icon(Icons.Default.Thermostat, stringResource(R.string.thermal_warning), tint = DarkPalette.adjust)
        }
        if (state.settingsLocked) {
            Icon(Icons.Default.Lock, stringResource(R.string.settings_locked), tint = DarkPalette.accent, modifier = Modifier.size(18.dp))
        }
        HudIconButton(Icons.Default.Tune, stringResource(R.string.action_settings), onSettings)
    }
}

/** いま撮るものの名前と進み具合。押すと一覧を開く。 */
@Composable
private fun CurrentTask(state: CaptureUiState, tasks: List<CaptureTask>, onClick: () -> Unit, modifier: Modifier) {
    val index = tasks.indexOfFirst { it.id == state.task?.id }
    val task = tasks.getOrNull(index) ?: state.task
    Row(
        modifier.heightIn(min = 48.dp).hudSurface(RoundedCornerShape(24.dp), alpha = 0.45f).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.m, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(task?.subjectName ?: stringResource(R.string.simple_pick_task), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = if (task != null) {
                listOfNotNull(
                    if (index >= 0) stringResource(R.string.simple_task_position, index + 1, tasks.size) else null,
                    label(task.status),
                    state.cut?.takeIf { task.requiredCuts.size > 1 },
                ).joinToString("・")
            } else {
                state.session?.name.orEmpty()
            }
            Text(sub, color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Default.ExpandMore, null, tint = Color.White)
    }
}

/**
 * いま何をすればよいかを1文だけで伝える（UI-006）。
 * 位置合わせ中は押すと数値の表が開く。
 */
@Composable
internal fun HintPill(state: CaptureUiState, hint: CaptureHint?, engineMessage: String?, hasDetails: Boolean, expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    // しきい値の境目で案内が入れ替わり続けないよう、少し続いたときだけ切り替える
    var shown by remember { mutableStateOf<CaptureHint?>(null) }
    LaunchedEffect(hint) {
        if (hint != CaptureHint.READY && hint != CaptureHint.CAMERA_ERROR) delay(HINT_DEBOUNCE_MS)
        shown = hint
    }
    var last by remember { mutableStateOf(CaptureHint.READY) }
    shown?.let { last = it }
    AnimatedVisibility(shown != null, modifier, enter = fadeIn(), exit = fadeOut()) {
        val h = last
        val tone by animateColorAsState(
            when (h.tone) {
                CaptureHint.Tone.GOOD -> DarkPalette.matched
                CaptureHint.Tone.ADJUST -> DarkPalette.adjust
                CaptureHint.Tone.INFO -> Color.White
                CaptureHint.Tone.ERROR -> DarkPalette.error
            },
            label = "hintTone",
        )
        Row(
            Modifier.widthIn(max = 420.dp).heightIn(min = 44.dp).hudSurface(RoundedCornerShape(22.dp))
                .then(if (hasDetails) Modifier.clickable(role = Role.Button, onClick = onToggle) else Modifier)
                .padding(horizontal = Spacing.l, vertical = Spacing.s)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            // 色だけに頼らず、状態ごとにアイコンも変える
            Icon(
                when (h.tone) {
                    CaptureHint.Tone.GOOD -> Icons.Default.Check
                    CaptureHint.Tone.ADJUST -> if (h == CaptureHint.MOVE) Icons.Default.OpenWith else Icons.Default.Info
                    CaptureHint.Tone.INFO -> Icons.Default.Info
                    CaptureHint.Tone.ERROR -> Icons.Default.ErrorOutline
                },
                null, tint = tone, modifier = Modifier.size(20.dp),
            )
            Text(hintText(h, state, engineMessage), color = if (h.tone == CaptureHint.Tone.GOOD) tone else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f, fill = false))
            if (hasDetails) {
                Icon(if (expanded) Icons.Default.ExpandMore else Icons.Default.ExpandLess, stringResource(if (expanded) R.string.simple_details_hide else R.string.simple_details_show), tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun hintText(h: CaptureHint, state: CaptureUiState, engineMessage: String?): String = when (h) {
    CaptureHint.CAMERA_ERROR -> stringResource(R.string.camera_error_state, engineMessage.orEmpty())
    CaptureHint.READY -> stringResource(R.string.hint_ready)
    CaptureHint.MOVE -> state.guidance.firstOrNull()?.let { shortGuidanceText(it) } ?: stringResource(R.string.guidance_measuring)
    CaptureHint.WRONG_LENS -> stringResource(R.string.hint_wrong_lens)
    CaptureHint.ASPECT_MISMATCH -> stringResource(R.string.hint_aspect)
    CaptureHint.TOO_DARK -> stringResource(R.string.hint_dark)
    CaptureHint.TOO_BRIGHT -> stringResource(R.string.hint_bright)
    CaptureHint.MOVING -> stringResource(R.string.hint_moving)
    CaptureHint.BLURRY -> stringResource(R.string.hint_blurry)
    CaptureHint.ALIGN_UNAVAILABLE -> stringResource(R.string.hint_align_unavailable)
    CaptureHint.SHOW_MARKER -> stringResource(R.string.hint_show_marker)
    CaptureHint.MATCH_REFERENCE -> stringResource(R.string.hint_match_reference)
}

/** レンズの切り替え。倍率の数字だけを並べる。1つしかないときは出さない。 */
@Composable
internal fun LensPill(choices: List<LensChoice>, selectedKey: String?, onSelect: (String) -> Unit) {
    if (choices.size < 2) return
    Row(Modifier.hudSurface(CircleShape, alpha = 0.45f).padding(horizontal = Spacing.xs)) {
        choices.forEach { c ->
            val selected = c.contains(selectedKey)
            val number = c.zoomText ?: "?"
            val description = stringResource(R.string.simple_lens_zoom, number)
            // 見た目は小さく、押せる範囲は48dpにする
            Box(
                Modifier.size(48.dp).clip(CircleShape)
                    .selectable(selected = selected, role = Role.RadioButton) { if (!selected) onSelect(c.lens.lens.key) }
                    .semantics { contentDescription = description },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(38.dp).clip(CircleShape).background(if (selected) Color.White else Color.Transparent), contentAlignment = Alignment.Center) {
                    Text(if (selected) "$number×" else number, color = if (selected) Color.Black else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

/** 自動シャッターがオンのときだけ出す印。撮ったあとは押すと次の1枚を待つ。 */
@Composable
internal fun AutoShutterPill(state: CaptureUiState, onRearm: () -> Unit) {
    val s = state.autoShutter
    if (s == AutoShutter.State.DISABLED) return
    val waiting = s == AutoShutter.State.FIRED || s == AutoShutter.State.WAITING_FOR_EXIT
    Row(
        Modifier.heightIn(min = 40.dp).hudSurface(CircleShape, alpha = 0.55f)
            .then(if (waiting) Modifier.clickable(role = Role.Button, onClick = onRearm) else Modifier)
            .padding(horizontal = Spacing.m, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Icon(Icons.Default.AutoMode, null, tint = if (s == AutoShutter.State.HOLDING) DarkPalette.matched else DarkPalette.primary, modifier = Modifier.size(18.dp))
        Text(
            stringResource(
                when (s) {
                    AutoShutter.State.HOLDING -> R.string.simple_auto_holding
                    AutoShutter.State.FIRED, AutoShutter.State.WAITING_FOR_EXIT -> R.string.simple_auto_fired
                    else -> R.string.simple_auto_armed
                },
            ),
            color = Color.White, fontSize = 13.sp,
        )
    }
}

/** シャッターの横のボタン。いまの撮り方（点線の形、または参考画像）を小さく見せ、押すと一覧を開く。 */
@Composable
internal fun CompositionButton(state: CaptureUiState, references: List<ReferenceImage>, thumbnail: suspend (ReferenceImage) -> Bitmap?, onClick: () -> Unit) {
    val label = stringResource(R.string.simple_composition)
    Box(
        Modifier.size(56.dp).clip(ThumbShape).background(DarkPalette.surfaceHigh)
            .border(2.dp, Color.White.copy(alpha = 0.85f), ThumbShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val ref = state.reference
        val preset = state.preset
        when {
            ref != null -> ReferenceThumb(ref, thumbnail, Modifier.fillMaxSize())
            preset != null && !state.compositionGuide.isEmpty -> PresetThumb(preset, references, thumbnail, Modifier.fillMaxSize())
            else -> Icon(Icons.Default.CropFree, null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
    }
}

private data class IntroRow(val icon: ImageVector, val shape: BadgeShape, val title: Int, val body: Int)

private val firstRows = listOf(
    IntroRow(Icons.Default.ViewCarousel, BadgeShape.Cookie9, R.string.intro_first_1_title, R.string.intro_first_1_body),
    IntroRow(Icons.Default.CropFree, BadgeShape.Clover4, R.string.intro_first_2_title, R.string.intro_first_2_body),
    IntroRow(Icons.Default.PhotoCamera, BadgeShape.Cookie12, R.string.intro_first_3_title, R.string.intro_first_3_body),
)

private val updatedRows = listOf(
    IntroRow(Icons.AutoMirrored.Filled.FormatListBulleted, BadgeShape.Cookie9, R.string.intro_updated_1_title, R.string.intro_updated_1_body),
    IntroRow(Icons.Default.ViewCarousel, BadgeShape.Clover4, R.string.intro_updated_2_title, R.string.intro_updated_2_body),
    IntroRow(Icons.Default.Tune, BadgeShape.Cookie12, R.string.intro_updated_3_title, R.string.intro_updated_3_body),
)

/** 最初の1度だけ出す案内（UI-007）。カメラの許可を求める前に、何のためのアプリかと撮り方を伝える。 */
@Composable
internal fun IntroScreen(intro: CaptureIntro, needsPermission: Boolean, onStart: () -> Unit) {
    val rows = if (intro == CaptureIntro.FIRST) firstRows else updatedRows
    Column(
        Modifier.fillMaxSize().background(DarkPalette.background).safeDrawingPadding().padding(horizontal = Spacing.xl, vertical = Spacing.l),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.weight(1f).widthIn(max = 480.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Spacing.xl, Alignment.CenterVertically),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Text(
                    stringResource(if (intro == CaptureIntro.FIRST) R.string.intro_first_title else R.string.intro_updated_title),
                    style = MaterialTheme.typography.headlineMediumEmphasized, color = DarkPalette.onSurface,
                )
                Text(
                    stringResource(if (intro == CaptureIntro.FIRST) R.string.intro_first_lead else R.string.intro_updated_lead),
                    style = MaterialTheme.typography.bodyLarge, color = DarkPalette.onSurfaceVariant,
                )
            }
            rows.forEach { r ->
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.l), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(r.icon, size = 56.dp, tint = DarkPalette.onPrimaryContainer, container = DarkPalette.primaryContainer, shape = r.shape)
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                        Text(stringResource(r.title), style = MaterialTheme.typography.titleMedium, color = DarkPalette.onSurface)
                        Text(stringResource(r.body), style = MaterialTheme.typography.bodyMedium, color = DarkPalette.onSurfaceVariant)
                    }
                }
            }
        }
        if (needsPermission) {
            Text(
                stringResource(R.string.intro_permission_note), style = MaterialTheme.typography.bodySmall, color = DarkPalette.onSurfaceVariant,
                textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = Spacing.s),
            )
        }
        Button(onClick = onStart, shapes = ButtonDefaults.shapes(), modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().heightIn(min = 56.dp)) {
            Text(stringResource(R.string.intro_start), style = MaterialTheme.typography.titleMedium)
        }
    }
}
