package com.harugon.ocapture.ui

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.ConfirmDialog
import com.harugon.ocapture.core.designsystem.LocalOPalette
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.Spacing
import java.text.DateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date
import java.util.Locale

/** ViewModel を引数付きで生成するファクトリ。 */
inline fun <reified T : ViewModel> factory(crossinline create: () -> T) = object : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <V : ViewModel> create(modelClass: Class<V>, extras: CreationExtras): V = create() as V
}

/**
 * ステータスバー・ナビゲーションバーのアイコン色を背景に合わせる。
 * 暗い背景なら白いアイコン、明るい背景なら黒いアイコンにする（画面に入ったときに適用）。
 */
@Composable
fun SystemBarIcons(darkBackground: Boolean) {
    val view = LocalView.current
    DisposableEffect(darkBackground) {
        view.context.findActivity()?.window?.let { w ->
            WindowCompat.getInsetsController(w, view).apply {
                isAppearanceLightStatusBars = !darkBackground
                isAppearanceLightNavigationBars = !darkBackground
            }
        }
        onDispose { }
    }
}

/**
 * 戻るボタン付きの画面骨組み。
 *
 * 既定では Material 3 Expressive の大きな見出し（Flexible Top App Bar）を使い、一覧をスクロールすると
 * 見出しが縮んで内容に場所を譲る。画像の詳細や編集画面のように上部を広く使いたい画面は [compact] を true にする。
 * [wide] を true にすると、内容を画面の幅いっぱいに置く。
 * [subtitle] はタイトルの下に小さく出す補足（件数など）。[backIcon] は選択中の「閉じる」などに差し替える。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenScaffold(
    title: String,
    onBack: (() -> Unit)?,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    subtitle: String? = null,
    compact: Boolean = false,
    backIcon: ImageVector = Icons.AutoMirrored.Filled.ArrowBack,
    backLabel: String = stringResource(R.string.action_back),
    actions: @Composable RowScope.() -> Unit = {},
    floating: @Composable () -> Unit = {},
    floatingPosition: FabPosition = FabPosition.End,
    wide: Boolean = false,
    content: @Composable (Modifier) -> Unit,
) {
    SystemBarIcons(darkBackground = LocalOPalette.current.dark)
    val scroll = if (compact) TopAppBarDefaults.pinnedScrollBehavior() else TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val colors = TopAppBarDefaults.topAppBarColors(containerColor = OColors.Background, scrolledContainerColor = OColors.Surface)
    val navigation: @Composable () -> Unit = {
        if (onBack != null) IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
            Icon(backIcon, contentDescription = backLabel)
        }
    }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = OColors.Background,
        topBar = {
            if (compact) {
                TopAppBar(
                    title = {
                        Column {
                            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.labelMedium, color = OColors.OnSurfaceVariant, maxLines = 1)
                        }
                    },
                    navigationIcon = navigation,
                    actions = actions,
                    colors = colors,
                    scrollBehavior = scroll,
                )
            } else {
                MediumFlexibleTopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    subtitle = subtitle?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                    navigationIcon = navigation,
                    actions = actions,
                    colors = colors,
                    scrollBehavior = scroll,
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = floating,
        floatingActionButtonPosition = floatingPosition,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { padding ->
        // 横向きやタブレットで文が横に長くなりすぎないよう、幅に上限を付けて中央に置く（写真の一覧などは [wide] で全幅）
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter) {
            content(if (wide) Modifier else Modifier.widthIn(max = MAX_CONTENT_WIDTH))
        }
    }
}

/** 文や入力欄の画面で使う内容の幅の上限。 */
private val MAX_CONTENT_WIDTH = 720.dp

/** 日付と時刻（例：2026/12/29 21:05）。表示言語に合わせた並びにする。 */
fun formatDateTime(epochMs: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault()).format(Date(epochMs))

/** 秒までの日付と時刻（撮影の記録用）。 */
fun formatDateTimeSeconds(epochMs: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM, Locale.getDefault()).format(Date(epochMs))

/** 一覧の日付見出し。今日・昨日は言葉で、それ以外は曜日付きの日付で表す。 */
fun formatDayHeader(res: Resources, date: LocalDate, today: LocalDate = LocalDate.now()): String = when (date) {
    today -> res.getString(R.string.date_today)
    today.minusDays(1) -> res.getString(R.string.date_yesterday)
    else -> date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(res.configuration.locales[0]))
}

fun Context.findActivity(): ComponentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is ComponentActivity) return c
        c = c.baseContext
    }
    return null
}

fun Double.fmt(digits: Int = 1): String = "%.${digits}f".format(this)
fun Float.fmt(digits: Int = 1): String = "%.${digits}f".format(this)

/** 削除の確認ダイアログ（取り消せない操作のため確定ボタンはエラー色）。 */
@Composable
fun DeleteConfirmDialog(title: String, body: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = title,
        body = body,
        confirmLabel = stringResource(R.string.action_delete),
        dismissLabel = stringResource(R.string.action_cancel),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        destructive = true,
        icon = Icons.Default.DeleteOutline,
    )
}

/** 保存していない変更があるまま戻ろうとしたときの確認。 */
@Composable
fun DiscardChangesDialog(onDiscard: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = stringResource(R.string.discard_title),
        body = stringResource(R.string.discard_body),
        confirmLabel = stringResource(R.string.discard_confirm),
        dismissLabel = stringResource(R.string.discard_keep),
        onConfirm = onDiscard,
        onDismiss = onDismiss,
        destructive = true,
    )
}

/** 失敗したときの案内。何が起きたかを先に伝え、原因の記録（英語のこともある）は下に小さく添える。 */
@Composable
fun ProblemCard(title: String, detail: String? = null, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.errorContainer).padding(Spacing.l),
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
            if (!detail.isNullOrBlank()) Text(stringResource(R.string.problem_detail, detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}
