package com.harugon.ocapture.core.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 状態を表す小さな丸。色の変化はアニメーションする。 */
@Composable
fun StatusDot(color: Color, modifier: Modifier = Modifier, size: Dp = 10.dp) {
    val animated by animateColorAsState(color, label = "statusDot")
    Spacer(modifier.size(size).background(animated, CircleShape))
}

/**
 * アイコンの下地に使う図形。Material 3 Expressive の図形ライブラリ（MaterialShapes）から、
 * 用途ごとに見分けやすいものを選んで使う。[Rounded] は従来の角丸四角。
 */
enum class BadgeShape { Rounded, Circle, Cookie4, Cookie6, Cookie9, Cookie12, Clover4, Sunny, SoftBurst, Flower, Pentagon }

/** [BadgeShape] を描画用の [Shape] にする。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BadgeShape.toShape(): Shape = when (this) {
    BadgeShape.Rounded -> MaterialTheme.shapes.medium
    BadgeShape.Circle -> CircleShape
    BadgeShape.Cookie4 -> MaterialShapes.Cookie4Sided.toShape()
    BadgeShape.Cookie6 -> MaterialShapes.Cookie6Sided.toShape()
    BadgeShape.Cookie9 -> MaterialShapes.Cookie9Sided.toShape()
    BadgeShape.Cookie12 -> MaterialShapes.Cookie12Sided.toShape()
    BadgeShape.Clover4 -> MaterialShapes.Clover4Leaf.toShape()
    BadgeShape.Sunny -> MaterialShapes.Sunny.toShape()
    BadgeShape.SoftBurst -> MaterialShapes.SoftBurst.toShape()
    BadgeShape.Flower -> MaterialShapes.Flower.toShape()
    BadgeShape.Pentagon -> MaterialShapes.Pentagon.toShape()
}

/** 図形の内側にアイコンが収まる大きさの比率（凹凸のある図形は角丸四角より小さめにする）。 */
private val BadgeShape.iconRatio: Float
    get() = when (this) {
        BadgeShape.Rounded, BadgeShape.Circle -> 0.56f
        BadgeShape.SoftBurst, BadgeShape.Sunny, BadgeShape.Flower -> 0.46f
        else -> 0.5f
    }

/** 主色を薄く敷いた図形の下地にアイコンを置く（カード見出し・一覧の先頭用）。 */
@Composable
fun IconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = OColors.OnPrimaryContainer,
    container: Color = OColors.PrimaryContainer,
    size: Dp = 36.dp,
    shape: BadgeShape = BadgeShape.Cookie9,
) {
    val bg by animateColorAsState(container, label = "iconBadgeBg")
    Box(modifier.size(size).clip(shape.toShape()).background(bg), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * shape.iconRatio))
    }
}

/**
 * 見出し付きのカード。[icon] を渡すと見出しの左に図形付きのアイコンを、[action] を渡すと右端に操作を置く。
 * 縁取りは使わず、地との色の差（トーン）でまとまりを示す。
 */
@Composable
fun SectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    subtitle: String? = null,
    iconShape: BadgeShape = BadgeShape.Cookie9,
    action: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = OColors.Surface),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.padding(horizontal = Spacing.l + Spacing.xxs, vertical = Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (title != null || action != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                    if (icon != null) IconBadge(icon, shape = iconShape)
                    Column(Modifier.weight(1f)) {
                        if (title != null) {
                            Text(
                                title,
                                modifier = Modifier.semantics { heading() },
                                style = if (icon != null) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleSmallEmphasized,
                                color = if (icon != null) OColors.OnSurface else OColors.Primary,
                            )
                        }
                        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = OColors.OnSurfaceVariant)
                    }
                    action?.invoke(this)
                }
            }
            content()
        }
    }
}

/**
 * 項目名と値の1行。値が長くて横に収まらないときは、値を次の行に送る（名前と値が重ならないように）。
 * 読み上げでは名前と値を続けて1つの項目として読む。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LabeledValue(label: String, value: String, modifier: Modifier = Modifier) {
    FlowRow(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = OColors.OnSurfaceVariant, modifier = Modifier.padding(end = Spacing.m))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = OColors.OnSurface)
    }
}

/** スイッチ。オンのときはつまみにチェックを出し、色だけに頼らず状態が分かるようにする。 */
@Composable
fun OSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        thumbContent = if (checked) {
            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
        } else {
            null
        },
    )
}

@Composable
fun LabeledSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, supporting: String? = null) {
    // 行のどこを押しても切り替わり、読み上げでも1つのスイッチとして扱う
    Row(
        modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange).heightIn(min = 48.dp).padding(vertical = Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = Spacing.s)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (supporting != null) Text(supporting, style = MaterialTheme.typography.bodySmall, color = OColors.OnSurfaceVariant)
        }
        OSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
fun Pill(text: String, color: Color = OColors.SurfaceHigh, textColor: Color = if (color == OColors.SurfaceHigh) OColors.OnSurface else Color.White, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.background(color, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = Spacing.xs),
        color = textColor,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
    )
}

/** 状態色を薄く敷いた丸いラベル（白地・黒地どちらでも読める）。 */
@Composable
fun StatusBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier
            .background(color.copy(alpha = if (LocalOPalette.current.dark) 0.2f else 0.14f), RoundedCornerShape(50))
            .padding(horizontal = Spacing.s + Spacing.xxs, vertical = Spacing.xxs),
        color = color,
        style = MaterialTheme.typography.labelMediumEmphasized,
        maxLines = 1,
    )
}

/**
 * 進捗（完了数 / 全体数）を数値と波形のバーで示す。途中は波打ち、そろうと平らな線になる。
 * 一覧に並べても画面が騒がしくならないよう、波は動かさない。全体が 0 のときはバーを出さない。
 */
@Composable
fun ProgressSummary(done: Int, total: Int, modifier: Modifier = Modifier, label: String? = null, color: Color = OColors.Matched) {
    val fraction = if (total > 0) done.toFloat() / total else 0f
    val animated by animateFloatAsState(fraction, MaterialTheme.motionScheme.slowSpatialSpec(), label = "progress")
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (label != null) Text(label, style = MaterialTheme.typography.bodySmall, color = OColors.OnSurfaceVariant, modifier = Modifier.weight(1f))
            Text("$done / $total", style = MonoValue, color = if (total > 0 && done >= total) color else OColors.OnSurface)
        }
        if (total > 0) WavyProgress(progress = { animated }, Modifier.fillMaxWidth(), color = color, moving = false)
    }
}

/** 波形の進捗バー（確定値）。[moving] が true なら処理中であることを示すため波を流す。 */
@Composable
fun WavyProgress(progress: () -> Float, modifier: Modifier = Modifier, color: Color = OColors.Primary, moving: Boolean = true) {
    LinearWavyProgressIndicator(
        progress = progress,
        modifier = modifier,
        color = color,
        trackColor = OColors.SurfaceHigh,
        waveSpeed = if (moving) WavyProgressIndicatorDefaults.LinearDeterminateWavelength else 0.dp,
    )
}

/** 終わりの分からない処理中を示す波形のバー。 */
@Composable
fun WavyProgress(modifier: Modifier = Modifier, color: Color = OColors.Primary) {
    LinearWavyProgressIndicator(modifier = modifier, color = color, trackColor = OColors.SurfaceHigh)
}

/** 処理中を示す、形が変わり続けるインジケーター（Expressive の LoadingIndicator）。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BusyIndicator(modifier: Modifier = Modifier, color: Color = OColors.Primary) {
    LoadingIndicator(modifier = modifier, color = color)
}

/** 空の画面に出す案内（図形付きのアイコン・見出し・説明・操作）。画面が低いときや文字が大きいときはスクロールできる。 */
@Composable
fun EmptyState(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    body: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    iconShape: BadgeShape = BadgeShape.Cookie12,
) {
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val short = maxHeight < 420.dp
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Spacing.xxl, vertical = Spacing.xl).widthIn(max = 400.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (icon != null) {
                IconBadge(icon, size = if (short) 64.dp else 112.dp, tint = OColors.OnTertiaryContainer, container = OColors.TertiaryContainer, shape = iconShape)
                Spacer(Modifier.height(Spacing.m))
            }
            Text(
                title, style = MaterialTheme.typography.titleLargeEmphasized, color = OColors.OnSurface, textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            if (body != null) Text(body, style = MaterialTheme.typography.bodyMedium, color = OColors.OnSurfaceVariant, textAlign = TextAlign.Center)
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(Spacing.s))
                Button(onClick = onAction, shapes = ButtonDefaults.shapes()) { Text(actionLabel) }
            }
            if (secondaryLabel != null && onSecondary != null) {
                TextButton(onClick = onSecondary, shapes = ButtonDefaults.shapes()) { Text(secondaryLabel) }
            }
        }
    }
}

/**
 * 見出しを押すと開くカード。ふだん使わない細かい項目を、名前だけ見せてしまっておく。
 * [summary] は閉じているときに見せる今の値など。
 */
@Composable
fun ExpandableCard(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: ImageVector? = null,
    initiallyExpanded: Boolean = false,
    content: @Composable () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val turn by animateFloatAsState(if (expanded) 180f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "expand")
    val stateText = stringResource(if (expanded) R.string.ds_expanded else R.string.ds_collapsed)
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = OColors.Surface), shape = MaterialTheme.shapes.large) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics { stateDescription = stateText; heading() }
                .heightIn(min = 56.dp).padding(horizontal = Spacing.l + Spacing.xxs, vertical = Spacing.m),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            if (icon != null) Icon(icon, contentDescription = null, tint = OColors.OnSurfaceVariant)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = OColors.OnSurface)
                if (summary != null && !expanded) Text(summary, style = MaterialTheme.typography.bodySmall, color = OColors.OnSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Filled.ExpandMore, contentDescription = null, tint = OColors.OnSurfaceVariant, modifier = Modifier.rotate(turn))
        }
        AnimatedVisibility(expanded) {
            Column(
                Modifier.fillMaxWidth().padding(start = Spacing.l + Spacing.xxs, end = Spacing.l + Spacing.xxs, bottom = Spacing.l),
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
            ) { content() }
        }
    }
}

/** 画面の上に置く短い説明。 */
@Composable
fun ScreenNote(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.fillMaxWidth().padding(horizontal = Spacing.xs), style = MaterialTheme.typography.bodyMedium, color = OColors.OnSurfaceVariant)
}

/**
 * 確認ダイアログ。[destructive] が true なら確定ボタンをエラー色にする（削除など取り消せない操作）。
 */
@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    dismissLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    icon: ImageVector? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = icon?.let { { Icon(it, contentDescription = null, tint = if (destructive) OColors.Error else OColors.Primary) } },
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = onConfirm, shapes = ButtonDefaults.shapes()) { Text(confirmLabel, color = if (destructive) OColors.Error else OColors.Primary) }
        },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(dismissLabel) } },
    )
}

/** 一覧の小見出し（日付ごとの区切りなど）。 */
@Composable
fun ListHeader(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(modifier.fillMaxWidth().padding(horizontal = Spacing.l, vertical = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmallEmphasized, color = OColors.OnSurface, modifier = Modifier.weight(1f).semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.labelMedium, color = OColors.OnSurfaceVariant)
    }
}

/* ---------- 選択肢 ---------- */

/**
 * 一つだけ選ぶ選択肢を、つながったボタンの列（Connected Button Group）で示す。
 * 選んだボタンは主色で塗られ、角が丸く変形する。ラベルが長いときは 2 行まで折り返す。
 */
@Composable
fun <T> ConnectedChoiceGroup(
    options: List<T>,
    selected: T?,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: (T) -> Boolean = { true },
    icon: ((T) -> ImageVector?)? = null,
) {
    Row(
        modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { i, o ->
            val checked = o == selected
            ToggleButton(
                checked = checked,
                onCheckedChange = { onSelect(o) },
                modifier = Modifier.weight(1f).fillMaxHeight().semantics { role = Role.RadioButton },
                enabled = enabled(o),
                shapes = when {
                    options.size == 1 -> ToggleButtonDefaults.shapesFor(ToggleButtonDefaults.size)
                    i == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    i == options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                colors = ToggleButtonDefaults.colors(containerColor = OColors.SecondaryContainer, contentColor = OColors.OnSecondaryContainer),
                contentPadding = PaddingValues(horizontal = CONNECTED_PADDING, vertical = Spacing.s),
            ) {
                val ic = icon?.invoke(o)
                if (ic != null) {
                    Icon(ic, contentDescription = null, modifier = Modifier.size(CONNECTED_ICON))
                    Spacer(Modifier.width(Spacing.xs))
                }
                Text(label(o), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/**
 * 一つだけ選ぶ選択肢。少なく短い選択肢はつながったボタンの列で、多い・長いものは折り返すチップで示す。
 * つながったボタンに収まるかは、実際の幅とラベルの文字幅を測って決める（収まらなければアイコンを外し、
 * それでも収まらなければチップにする）。
 */
@Composable
fun <T> ChoiceSelector(
    options: List<T>,
    selected: T?,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: (T) -> Boolean = { true },
    icon: ((T) -> ImageVector?)? = null,
) {
    val labels = options.map { label(it) }
    if (options.size !in 2..MAX_CONNECTED) {
        ChoiceChips(options, selected, labels, onSelect, modifier, enabled, icon)
        return
    }
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val maxPx = if (constraints.hasBoundedWidth) constraints.maxWidth else -1
        val layout = remember(labels, maxPx, style, density, icon != null) {
            if (maxPx < 0) ChoiceLayout.Chips else chooseLayout(labels, icon != null, maxPx, measurer, style, density)
        }
        val byOption = { o: T -> labels[options.indexOf(o)] }
        when (layout) {
            ChoiceLayout.ConnectedWithIcons -> ConnectedChoiceGroup(options, selected, byOption, onSelect, enabled = enabled, icon = icon)
            ChoiceLayout.Connected -> ConnectedChoiceGroup(options, selected, byOption, onSelect, enabled = enabled)
            ChoiceLayout.Chips -> ChoiceChips(options, selected, labels, onSelect, Modifier, enabled, icon)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChoiceChips(
    options: List<T>,
    selected: T?,
    labels: List<String>,
    onSelect: (T) -> Unit,
    modifier: Modifier,
    enabled: (T) -> Boolean,
    icon: ((T) -> ImageVector?)?,
) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.s - Spacing.xxs)) {
        options.forEachIndexed { i, o ->
            val checked = o == selected
            FilterChip(
                selected = checked,
                enabled = enabled(o),
                onClick = { onSelect(o) },
                label = { Text(labels[i]) },
                leadingIcon = if (checked) {
                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                } else {
                    icon?.invoke(o)?.let { ic -> { Icon(ic, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) } }
                },
            )
        }
    }
}

private enum class ChoiceLayout { ConnectedWithIcons, Connected, Chips }

/**
 * つながったボタンに収まるかを測る。各ボタンは等幅なので、どのラベルも
 * 1 行に収まるか、折り返せるラベル（日本語、または空白を含む長い英語）なら 2 行に収まる必要がある。
 * 短いラベル（「縦に固定」など）が 1 文字だけ次の行に送られるような折り返しは許さない。
 */
private fun chooseLayout(
    labels: List<String>,
    hasIcons: Boolean,
    maxWidthPx: Int,
    measurer: TextMeasurer,
    style: TextStyle,
    density: Density,
): ChoiceLayout {
    fun width(text: String) = measurer.measure(text, style, maxLines = 1, softWrap = false, density = density).size.width
    val widths = labels.map(::width)
    val px = { dp: Dp -> with(density) { dp.toPx() } }
    val button = (maxWidthPx - px(ButtonGroupDefaults.ConnectedSpaceBetween) * (labels.size - 1)) / labels.size
    val textWithoutIcon = button - px(CONNECTED_PADDING * 2)
    fun fits(textWidth: Float) = labels.indices.all { i ->
        val l = labels[i]
        val w = widths[i]
        w <= textWidth || (
            l.length >= MIN_WRAP_CHARS && w <= textWidth * WRAP_FACTOR && when {
                l.any { it.code >= CJK_START } -> true
                ' ' in l -> l.split(' ').all { word -> width(word) <= textWidth }
                else -> false
            }
            )
    }
    return when {
        hasIcons && fits(textWithoutIcon - px(CONNECTED_ICON + Spacing.xs)) -> ChoiceLayout.ConnectedWithIcons
        fits(textWithoutIcon) -> ChoiceLayout.Connected
        else -> ChoiceLayout.Chips
    }
}

/** つながったボタンで示す選択肢の最大数。これを超えるとチップにする。 */
private const val MAX_CONNECTED = 4

/** 2 行に折り返してよいラベルの最小文字数。これより短いラベルは 1 行に収める。 */
private const val MIN_WRAP_CHARS = 6

/** 2 行に折り返すときの 1 行の幅に対する上限（2 行目があふれないよう余裕を持たせる）。 */
private const val WRAP_FACTOR = 1.8f

/** これ以上の文字コードは日本語など、語の途中でも折り返せる文字として扱う。 */
private const val CJK_START = 0x3000

private val CONNECTED_PADDING = Spacing.s
private val CONNECTED_ICON = 18.dp

/* ---------- 区切られた一覧（設定画面など） ---------- */

/**
 * 角丸のタイルを小さな隙間で並べた一覧（Expressive の Segmented List）。[title] はタイルの上に出す見出し。
 * 各項目は受け取った [ListItemShapes] を使い、先頭と末尾だけ大きく丸める。
 */
@Composable
fun SegmentedSection(
    title: String?,
    modifier: Modifier = Modifier,
    items: List<@Composable (ListItemShapes) -> Unit>,
) {
    Column(modifier.fillMaxWidth()) {
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = OColors.Primary,
                modifier = Modifier.padding(start = Spacing.l, end = Spacing.l, bottom = Spacing.s).semantics { heading() },
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            items.forEachIndexed { i, item -> item(ListItemDefaults.segmentedShapes(index = i, count = items.size)) }
        }
    }
}

@Composable
private fun segmentedColors() = ListItemDefaults.segmentedColors(containerColor = OColors.Surface)

/**
 * スイッチ項目の色。状態はスイッチが示すので、オンの項目だけ地の色や形が変わって
 * 一覧がまだらに見えないよう、選択中も通常と同じ色にする。
 */
@Composable
private fun segmentedToggleColors(): ListItemColors {
    val base = segmentedColors()
    return base.copy(
        selectedContainerColor = base.containerColor,
        selectedContentColor = base.contentColor,
        selectedLeadingContentColor = base.leadingContentColor,
        selectedTrailingContentColor = base.trailingContentColor,
        selectedOverlineContentColor = base.overlineContentColor,
        selectedSupportingContentColor = base.supportingContentColor,
    )
}

/** スイッチ付きの一覧項目。項目全体を押しても切り替わる。 */
@Composable
fun SegmentedSwitchItem(
    shapes: ListItemShapes,
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onChange,
        shapes = shapes.copy(selectedShape = shapes.shape),
        modifier = modifier,
        enabled = enabled,
        leadingContent = icon?.let { { Icon(it, contentDescription = null) } },
        trailingContent = { OSwitch(checked = checked, onCheckedChange = null, enabled = enabled) },
        supportingContent = supporting?.let { { Text(it) } },
        colors = segmentedToggleColors(),
    ) { Text(label) }
}

/** 押せる一覧項目（または内容を並べるだけの項目）。 */
@Composable
fun SegmentedItem(
    shapes: ListItemShapes,
    label: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val leading: (@Composable () -> Unit)? = icon?.let { { Icon(it, contentDescription = null) } }
    val support: (@Composable () -> Unit)? = supporting?.let { { Text(it) } }
    if (onClick != null) {
        SegmentedListItem(onClick = onClick, shapes = shapes, modifier = modifier, leadingContent = leading, trailingContent = trailing, supportingContent = support, colors = segmentedColors()) { Text(label) }
    } else {
        SegmentedListItem(shapes = shapes, modifier = modifier, leadingContent = leading, trailingContent = trailing, supportingContent = support, colors = segmentedColors()) { Text(label) }
    }
}

/** 一覧のタイルの形をした自由な内容の面（選択肢やスライダーを置く）。 */
@Composable
fun SegmentedPanel(shapes: ListItemShapes, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(shapes.shape).background(OColors.Surface).padding(horizontal = Spacing.l, vertical = Spacing.m),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) { content() }
}

/**
 * 撮影画面のプレビュー上に重ねる半透明の面。写真を隠しすぎないよう黒の透過と細い縁で区切る。
 */
fun Modifier.hudSurface(shape: Shape = RoundedCornerShape(20.dp), alpha: Float = 0.62f): Modifier =
    this.clip(shape).background(Color.Black.copy(alpha = alpha)).border(1.dp, Color.White.copy(alpha = 0.08f), shape)
