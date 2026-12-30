package com.harugon.ocapture.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * テーマごとの配色。Material 3 の色の役割（primary / secondary / tertiary とその container、
 * 5 段階の surface container）に、撮影アプリ固有の状態色（一致・調整・低信頼など）を加えたもの。
 */
@Immutable
data class OPalette(
    val dark: Boolean,
    /** 画面の地。 */
    val background: Color,
    /** カードなど、地の上に一段持ち上げた面。 */
    val surface: Color,
    /** サムネイルの下地・進捗バーの溝など、さらに一段強い面。 */
    val surfaceHigh: Color,
    /** 地とカードの中間の面（入れ子のカード・選択肢の下地）。 */
    val surfaceContainer: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val primary: Color,
    val onPrimary: Color,
    /** 選択中の項目やアイコンの下地など、主色を薄く敷く場所に使う。 */
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    /** 主色と対になる暖色。強調したい操作・アクセントの図形に使う。 */
    val tertiary: Color,
    val onTertiary: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    val accent: Color,
    val matched: Color,
    val adjust: Color,
    val lowConfidence: Color,
    val unknown: Color,
    val error: Color,
    val overlay: Color,
    /** カードの縁取り・区切り線。 */
    val outline: Color,
    val inverseSurface: Color,
    val inverseOnSurface: Color,
    val inversePrimary: Color,
)

/**
 * 撮影画面の視認性を優先したダークテーマ（仕様書15.5節）。撮影画面は常にこの配色。
 * 地はほぼ黒に抑え、主色（水色）と暖色（琥珀）は彩度を上げて Expressive らしい鮮やかさを出す。
 */
val DarkPalette = OPalette(
    dark = true,
    background = Color(0xFF0B0F12),
    surface = Color(0xFF1A2025),
    surfaceHigh = Color(0xFF2A3137),
    surfaceContainer = Color(0xFF141A1E),
    onSurface = Color(0xFFE2E6EB),
    onSurfaceVariant = Color(0xFFBFC7CF),
    primary = Color(0xFF7FD0FF),
    onPrimary = Color(0xFF00344F),
    primaryContainer = Color(0xFF004C6F),
    onPrimaryContainer = Color(0xFFCCE8FF),
    secondary = Color(0xFFB6C9DA),
    onSecondary = Color(0xFF203240),
    secondaryContainer = Color(0xFF34495A),
    onSecondaryContainer = Color(0xFFD3E6F7),
    tertiary = Color(0xFFFFB870),
    onTertiary = Color(0xFF4A2800),
    tertiaryContainer = Color(0xFF6C3D00),
    onTertiaryContainer = Color(0xFFFFDCBF),
    accent = Color(0xFFFFC857),
    matched = Color(0xFF34C759),
    adjust = Color(0xFFFF9F0A),
    lowConfidence = Color(0xFFBF5AF2),
    unknown = Color(0xFF8E9399),
    error = Color(0xFFFF453A),
    overlay = Color(0xCC000000),
    outline = Color(0xFF333B42),
    inverseSurface = Color(0xFFE2E6EB),
    inverseOnSurface = Color(0xFF2C3135),
    inversePrimary = Color(0xFF006590),
)

/** 明るい場所で見やすいライトテーマ。白背景で文字のコントラストを確保するため状態色も濃くしている。 */
val LightPalette = OPalette(
    dark = false,
    background = Color(0xFFEFF3F7),
    surface = Color(0xFFFFFFFF),
    surfaceHigh = Color(0xFFDEE4EA),
    surfaceContainer = Color(0xFFF6F9FC),
    onSurface = Color(0xFF151A1E),
    onSurfaceVariant = Color(0xFF41484E),
    primary = Color(0xFF006590),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCCE8FF),
    onPrimaryContainer = Color(0xFF004C6F),
    secondary = Color(0xFF4F606F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD3E6F7),
    onSecondaryContainer = Color(0xFF374958),
    tertiary = Color(0xFF8B5000),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDCBF),
    onTertiaryContainer = Color(0xFF6C3D00),
    accent = Color(0xFF9A5B00),
    matched = Color(0xFF1B7F3B),
    adjust = Color(0xFFB45300),
    lowConfidence = Color(0xFF8E24AA),
    unknown = Color(0xFF5F6368),
    error = Color(0xFFC62828),
    overlay = Color(0xCC000000),
    outline = Color(0xFFD5DCE2),
    inverseSurface = Color(0xFF2C3135),
    inverseOnSurface = Color(0xFFEDF1F5),
    inversePrimary = Color(0xFF7FD0FF),
)

val LocalOPalette = staticCompositionLocalOf { DarkPalette }

/** ユーザーが選んだテーマ（撮影画面のように常にダークで描く場所から、設定シートなどを元のテーマに戻すために使う）。 */
val LocalUserPalette = staticCompositionLocalOf { DarkPalette }

/** 現在のテーマの色。 */
object OColors {
    val Background: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.background
    val Surface: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.surface
    val SurfaceHigh: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.surfaceHigh
    val SurfaceContainer: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.surfaceContainer
    val OnSurface: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.onSurface
    val OnSurfaceVariant: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.onSurfaceVariant
    val Primary: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.primary
    val OnPrimary: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.onPrimary
    val PrimaryContainer: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.primaryContainer
    val OnPrimaryContainer: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.onPrimaryContainer
    val SecondaryContainer: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.secondaryContainer
    val OnSecondaryContainer: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.onSecondaryContainer
    val Tertiary: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.tertiary
    val OnTertiary: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.onTertiary
    val TertiaryContainer: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.tertiaryContainer
    val OnTertiaryContainer: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.onTertiaryContainer
    val Accent: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.accent
    val Matched: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.matched
    val Adjust: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.adjust
    val LowConfidence: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.lowConfidence
    val Unknown: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.unknown
    val Error: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.error
    val Overlay: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.overlay
    val Outline: Color @Composable @ReadOnlyComposable get() = LocalOPalette.current.outline
}

/** 余白の段階。画面ごとにばらばらの値を使わないよう、ここから選ぶ。 */
object Spacing {
    val xxs = 2.dp
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

/**
 * 角丸の段階（Material 3 Expressive の角丸スケールに合わせ、全体に丸みを強めている）。
 * カードは large、ボトムシートやダイアログは extraLarge 以上を使う。
 */
val OShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
    largeIncreased = RoundedCornerShape(28.dp),
    extraLargeIncreased = RoundedCornerShape(36.dp),
    extraExtraLarge = RoundedCornerShape(48.dp),
)

/**
 * 文字の段階。Expressive の「強調（Emphasized）」書体を見出し・ボタンに使い、
 * 情報の階層を太さで分かりやすくする。
 */
/**
 * 日本語が「ありませ／ん」のように言葉の途中で折り返されないよう、文節で改行する。
 * 見出しは行の長さもそろえ、本文は行を長く使う。
 */
private val HeadingBreak = LineBreak.Heading
private val BodyBreak = LineBreak(LineBreak.Strategy.HighQuality, LineBreak.Strictness.Strict, LineBreak.WordBreak.Phrase)

private val OTypography: Typography = Typography().run {
    copy(
        headlineLarge = headlineLarge.copy(lineBreak = HeadingBreak, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp),
        headlineMedium = headlineMedium.copy(lineBreak = HeadingBreak, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
        headlineSmall = headlineSmall.copy(lineBreak = HeadingBreak, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
        titleLarge = titleLarge.copy(lineBreak = HeadingBreak, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
        titleMedium = titleMedium.copy(lineBreak = HeadingBreak, fontWeight = FontWeight.SemiBold),
        titleSmall = titleSmall.copy(lineBreak = HeadingBreak, fontWeight = FontWeight.SemiBold),
        bodyLarge = bodyLarge.copy(lineBreak = BodyBreak),
        bodyMedium = bodyMedium.copy(lineBreak = BodyBreak),
        bodySmall = bodySmall.copy(lineBreak = BodyBreak),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
        labelSmall = labelSmall.copy(letterSpacing = 0.4.sp),
        displaySmallEmphasized = displaySmallEmphasized.copy(lineBreak = HeadingBreak, fontWeight = FontWeight.Bold),
        headlineLargeEmphasized = headlineLargeEmphasized.copy(lineBreak = HeadingBreak, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
        headlineMediumEmphasized = headlineMediumEmphasized.copy(lineBreak = HeadingBreak, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
        headlineSmallEmphasized = headlineSmallEmphasized.copy(lineBreak = HeadingBreak, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
        titleLargeEmphasized = titleLargeEmphasized.copy(lineBreak = HeadingBreak, fontWeight = FontWeight.Bold, letterSpacing = (-0.1).sp),
        titleMediumEmphasized = titleMediumEmphasized.copy(lineBreak = HeadingBreak, fontWeight = FontWeight.Bold),
        titleSmallEmphasized = titleSmallEmphasized.copy(lineBreak = HeadingBreak, fontWeight = FontWeight.Bold),
        labelLargeEmphasized = labelLargeEmphasized.copy(fontWeight = FontWeight.Bold),
    )
}

/** [OPalette] から Material の全ての色の役割を組み立てる（未指定の役割が既定の紫系にならないように）。 */
private fun OPalette.scheme(): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        inversePrimary = inversePrimary,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        background = background,
        onBackground = onSurface,
        surface = background,
        onSurface = onSurface,
        surfaceVariant = surfaceHigh,
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = primary,
        inverseSurface = inverseSurface,
        inverseOnSurface = inverseOnSurface,
        // 面の段階：ダークは上の段ほど明るく、ライトは上の段ほど灰色が濃くなる（M3 の surface container と同じ並び）
        surfaceDim = if (dark) background else Color(0xFFD6DCE2),
        surfaceBright = if (dark) surfaceHigh else surface,
        surfaceContainerLowest = if (dark) Color(0xFF06090B) else surface,
        surfaceContainerLow = surfaceContainer,
        surfaceContainer = if (dark) surface else Color(0xFFE9EEF2),
        surfaceContainerHigh = if (dark) Color(0xFF21282D) else Color(0xFFE3E8ED),
        surfaceContainerHighest = surfaceHigh,
        outline = onSurfaceVariant.copy(alpha = 0.6f),
        outlineVariant = outline,
        error = error,
        errorContainer = if (dark) Color(0xFF8C1D18) else Color(0xFFFFDAD6),
        onErrorContainer = if (dark) Color(0xFFFFDAD6) else Color(0xFF7A1410),
        scrim = Color.Black,
    )
}

/**
 * [palette] の配色でテーマを適用する。省略時はユーザーが選んだテーマ。
 * Material 3 Expressive のテーマ（バネのように弾む動き・強調書体・大きめの角丸）を使う。
 */
@Composable
fun OCaptureTheme(palette: OPalette = LocalUserPalette.current, content: @Composable () -> Unit) {
    val scheme = remember(palette) { palette.scheme() }
    CompositionLocalProvider(LocalOPalette provides palette) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            motionScheme = MotionScheme.expressive(),
            shapes = OShapes,
            typography = OTypography,
            content = content,
        )
    }
}

/** 計測値の表示（等幅で桁が揃う）。 */
val MonoValue = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
