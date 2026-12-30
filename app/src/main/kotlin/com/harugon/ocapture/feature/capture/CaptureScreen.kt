package com.harugon.ocapture.feature.capture

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MoveToInbox
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.harugon.ocapture.MainActivity
import com.harugon.ocapture.R
import com.harugon.ocapture.core.camera.EngineState
import com.harugon.ocapture.core.designsystem.BadgeShape
import com.harugon.ocapture.core.designsystem.DarkPalette
import com.harugon.ocapture.core.designsystem.IconBadge
import com.harugon.ocapture.core.designsystem.MonoValue
import com.harugon.ocapture.core.designsystem.OCaptureTheme
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.model.AlignmentMode
import com.harugon.ocapture.core.model.LensChoices
import com.harugon.ocapture.ui.CollectMessages
import com.harugon.ocapture.ui.SystemBarIcons
import com.harugon.ocapture.ui.UiAction
import com.harugon.ocapture.ui.findActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 一致の振動を鳴らすまでに一致が続く必要のある時間。 */
private const val MATCH_HAPTIC_DEBOUNCE_MS = 200L

/** 画面遷移先。 */
enum class Destination { GALLERY, PRESETS, REFERENCES, SESSIONS, DIAGNOSTICS, CALIBRATION, SETTINGS, MARKER_BOARDS, HELP, KIT_IMPORT, KIT_REMOVE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptureScreen(
    vm: CaptureViewModel,
    navigate: (Destination) -> Unit,
    openCapture: (String) -> Unit,
    openComposite: (List<String>) -> Unit,
) {
    val context = LocalContext.current
    val state by vm.state.collectAsState()
    val engine by vm.engineState.collectAsState()
    val live by vm.live.collectAsState()
    val motion by vm.motion.collectAsState()
    val thermal by vm.thermal.collectAsState()
    val unsupported by vm.unsupportedSettings.collectAsState()
    val settings by vm.appSettings.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    var showSheet by remember { mutableStateOf(false) }
    var showComposition by rememberSaveable { mutableStateOf(false) }
    var showTasks by rememberSaveable { mutableStateOf(false) }
    var showDetails by rememberSaveable { mutableStateOf(false) }
    val tasks by vm.tasks.collectAsState()
    val references by vm.references.collectAsState()
    val detailed = settings.detailedCapture
    var hasPermission by remember {
        mutableStateOf(context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    // 「許可しない」を2回選ばれると Android はもう確認を出さないので、設定アプリへ案内する
    var permissionBlocked by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        permissionBlocked = !granted && context.findActivity()?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == false
        if (granted) vm.onResume()
    }

    // ライフサイクル（バックグラウンド移行時にカメラを解放：15.2節）
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, hasPermission) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> if (hasPermission) vm.onResume()
                Lifecycle.Event.ON_PAUSE -> vm.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        if (hasPermission && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) vm.onResume()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            vm.onPause()
        }
    }
    // 初めての人には、先に何のためのアプリかを伝えてから許可を求める（UI-007）
    LifecycleResumeEffect(Unit) {
        // 設定アプリで許可して戻ってきたとき
        hasPermission = context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        onPauseOrDispose { }
    }
    LaunchedEffect(state.prefsLoaded, state.intro) {
        if (state.prefsLoaded && state.intro == null && !hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    // 画面の回転
    val displayRotationDeg = rememberDisplayRotationDeg()
    LaunchedEffect(displayRotationDeg) { vm.setDisplayRotation(displayRotationDeg) }

    // 音量キーシャッター
    DisposableEffect(Unit) {
        val activity = context.findActivity() as? MainActivity
        activity?.shutterKeyActive = true
        onDispose { activity?.shutterKeyActive = false }
    }
    LaunchedEffect(Unit) {
        (context.findActivity() as? MainActivity)?.shutterKeys?.collect {
            if (vm.state.value.intro != null) return@collect
            if (vm.appSettings.value.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            vm.shutter()
        }
    }

    // メッセージ
    CollectMessages(vm.messages, snackbar) { a ->
        when (a) {
            is UiAction.OpenComposite -> openComposite(a.captureIds)
            is UiAction.OpenCapture -> openCapture(a.captureId)
        }
    }

    // 必須項目がそろったら軽く振動して知らせる（画面を見ていなくても気づけるように）。
    // 許容誤差の境目で一致・不一致がちらついても震え続けないよう、少し続いたときだけ鳴らす
    val matched = state.fullyMatched
    LaunchedEffect(matched) {
        if (matched && settings.haptics) {
            delay(MATCH_HAPTIC_DEBOUNCE_MS)
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        }
    }

    // 撮影画面（ファインダー）はライトテーマ選択時も常にダークで描く
    OCaptureTheme(DarkPalette) {
    SystemBarIcons(darkBackground = true)
    // メニューを開いたまま戻るを押しても、アプリを閉じずにメニューだけを閉じる
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = drawer.isOpen,
        drawerContent = {
            CaptureDrawer(onNavigate = { d -> scope.launch { drawer.close() }; navigate(d) })
        },
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (!hasPermission) {
                PermissionPrompt(permissionBlocked) {
                    if (permissionBlocked) context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                    else permissionLauncher.launch(Manifest.permission.CAMERA)
                }
            } else {
                PreviewArea(vm, state, motion, displayRotationDeg, detailed)
            }

            val alignable = state.modes.enabled.any { it != AlignmentMode.FREE } || state.precision
            val openMenu: () -> Unit = { scope.launch { drawer.open() } }
            val openSettings = { showSheet = true }
            val shutterBar: @Composable (Boolean) -> Unit = { vertical ->
                ShutterBar(
                    state = state,
                    engine = engine,
                    vertical = vertical,
                    onShutter = { if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress); vm.shutter() },
                    onThumb = { state.lastCapture?.let { openCapture(it.captureId) } ?: navigate(Destination.GALLERY) },
                    labels = !detailed,
                    trailing = {
                        if (detailed) AutoShutterButton(state, onAuto = vm::toggleAutoShutter, onRearm = vm::rearmAutoShutter)
                        else CompositionButton(state, references, vm::referenceThumbnail) { showComposition = true }
                    },
                )
            }
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                val portrait = maxWidth <= maxHeight
                if (detailed) {
                    val topBar: @Composable () -> Unit = {
                        CaptureTopBar(
                            state, thermal, onSelectLens = vm::selectLens, onMenu = openMenu,
                            onTitle = { if (state.session != null) showTasks = true else showSheet = true }, onSettings = openSettings,
                        )
                    }
                    if (portrait) {
                        // 縦向き：上に情報、下にシャッター
                        Column(Modifier.fillMaxSize()) {
                            topBar()
                            CaptureStatusStrip(state, live, unsupported, engine)
                            Spacer(Modifier.weight(1f))
                            GuidancePanel(state)
                            if (alignable) PrecisionPanel(state, maxHeight = 180.dp)
                            CompositionStrip(vm, state, Modifier.padding(top = Spacing.s))
                            shutterBar(false)
                        }
                    } else {
                        // 横向き：シャッターを右端（端末を持つ手の側）に縦に並べ、プレビューを広く使う
                        Row(Modifier.fillMaxSize()) {
                            Column(Modifier.weight(1f).fillMaxHeight()) {
                                topBar()
                                CaptureStatusStrip(state, live, unsupported, engine)
                                Spacer(Modifier.weight(1f))
                                Row(verticalAlignment = Alignment.Bottom) {
                                    Box(Modifier.weight(1f)) { GuidancePanel(state) }
                                    if (alignable) Box(Modifier.weight(1f)) { PrecisionPanel(state, maxHeight = 140.dp) }
                                }
                                CompositionStrip(vm, state, Modifier.padding(vertical = Spacing.s))
                            }
                            shutterBar(true)
                        }
                    }
                } else {
                    val lensChoices = remember(state.report) { LensChoices.of(state.backLenses) }
                    val topBar: @Composable () -> Unit = {
                        SimpleTopBar(state, tasks, thermal, onMenu = openMenu, onTasks = { showTasks = true }, onNext = vm::nextTask, onSettings = openSettings)
                    }
                    // シャッターの近くに、案内・自動シャッターの印・レンズの倍率だけを出す
                    val hud: @Composable (Dp) -> Unit = { detailsHeight ->
                        if (hasPermission) {
                            val hasDetails = alignable && state.alignment?.match?.required?.isNotEmpty() == true
                            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                                if (hasDetails && showDetails) PrecisionPanel(state, maxHeight = detailsHeight)
                                HintPill(
                                    state,
                                    hint = state.hint(cameraError = engine is EngineState.Error, analysisPaused = (engine as? EngineState.Ready)?.analysisPaused == true),
                                    engineMessage = (engine as? EngineState.Error)?.message,
                                    hasDetails = hasDetails, expanded = showDetails, onToggle = { showDetails = !showDetails },
                                    modifier = Modifier.padding(horizontal = Spacing.m),
                                )
                                BracketProgress(state)
                                AutoShutterPill(state, vm::rearmAutoShutter)
                                LensPill(lensChoices, state.lensKey, vm::selectLens)
                            }
                        }
                    }
                    if (portrait) {
                        Column(Modifier.fillMaxSize()) {
                            topBar()
                            Spacer(Modifier.weight(1f))
                            hud(180.dp)
                            shutterBar(false)
                        }
                    } else {
                        Row(Modifier.fillMaxSize()) {
                            Column(Modifier.weight(1f).fillMaxHeight().padding(bottom = Spacing.m)) {
                                topBar()
                                Spacer(Modifier.weight(1f))
                                hud(120.dp)
                            }
                            shutterBar(true)
                        }
                    }
                }
            }
            // ふだんの表示では、撮るものとシャッターを隠さないよう上に出す
            SnackbarHost(
                snackbar,
                if (detailed) Modifier.align(Alignment.Center).padding(24.dp)
                else Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(start = Spacing.l, end = Spacing.l, top = 72.dp),
            )

            state.sessionProblem?.let { p ->
                AlertDialog(
                    onDismissRequest = {},
                    title = { Text(stringResource(R.string.session_unsupported_title)) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.session_unsupported_body))
                            Text(p.message, style = MonoValue)
                            p.suggestions.forEach { s ->
                                TextButton(onClick = { vm.applySuggestion(s) }) { Text(stringResource(R.string.session_apply_suggestion, s)) }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { showSheet = true }) { Text(stringResource(R.string.action_change_settings)) } },
                )
            }

            state.intro?.let { IntroScreen(it, needsPermission = !hasPermission, onStart = vm::finishIntro) }
        }
    }

    }

    // 一覧と設定はユーザーが選んだテーマ（ライト／ダーク）で表示する
    if (showSheet) {
        OCaptureTheme {
            // 値を変えながらプレビューを見られるよう、半分の高さで開き、後ろを暗くしない
            ModalBottomSheet(onDismissRequest = { showSheet = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false), scrimColor = Color.Transparent) {
                CaptureControlsSheet(vm, state, live, navigate, openTasks = { showSheet = false; showTasks = true })
            }
        }
    }
    if (showComposition) OCaptureTheme { CompositionSheet(vm, state, navigate) { showComposition = false } }
    if (showTasks) OCaptureTheme { TaskSheet(vm, state, navigate) { showTasks = false } }
}

/**
 * 画面の回転角（度）。90°→270°のように縦横が変わらない回転では構成変更が通知されないため、
 * ディスプレイの変更も監視する（見逃すとプレビューや保存画像が上下逆になる）。
 */
@Composable
private fun rememberDisplayRotationDeg(): Int {
    val view = LocalView.current
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    fun read() = when (view.display?.rotation ?: Surface.ROTATION_0) {
        Surface.ROTATION_90 -> 90
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 270
        else -> 0
    }
    var rotation by remember { mutableIntStateOf(read()) }
    LaunchedEffect(configuration) { rotation = read() }
    DisposableEffect(view) {
        val dm = context.getSystemService(DisplayManager::class.java)
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                if (displayId == view.display?.displayId) rotation = read()
            }
        }
        dm?.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        onDispose { dm?.unregisterDisplayListener(listener) }
    }
    return rotation
}

@Composable
private fun PermissionPrompt(blocked: Boolean, onRequest: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        IconBadge(Icons.Default.PhotoCamera, size = 112.dp, tint = DarkPalette.onTertiaryContainer, container = DarkPalette.tertiaryContainer, shape = BadgeShape.Cookie12)
        Spacer(Modifier.height(Spacing.xl))
        Text(stringResource(R.string.permission_camera_title), color = Color.White, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Spacing.s))
        Text(
            stringResource(if (blocked) R.string.permission_camera_blocked else R.string.permission_camera_rationale),
            color = Color.White, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Spacing.l))
        Button(onClick = onRequest, shapes = ButtonDefaults.shapes()) { Text(stringResource(if (blocked) R.string.permission_open_settings else R.string.permission_grant)) }
    }
}

@Composable
private fun PreviewArea(vm: CaptureViewModel, state: CaptureUiState, motion: com.harugon.ocapture.core.sensor.MotionState?, displayRotationDeg: Int, detailed: Boolean) {
    val spec = state.spec
    val oriented = spec?.previewSize?.let { if (state.bufferRotation % 180 == 90) it.height.toFloat() / it.width else it.width.toFloat() / it.height } ?: (3f / 4f)
    val controller = remember {
        PreviewSurfaceController(onAvailable = { ctl -> vm.onPreviewAvailable { size -> ctl.provide(size) } }, onDestroyed = { vm.onPreviewDestroyed() })
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(Modifier.aspectRatio(oriented, matchHeightConstraintsFirst = maxWidth / maxHeight > oriented)) {
            AndroidView(
                factory = { ctx -> SurfaceView(ctx).apply { holder.addCallback(controller) } },
                modifier = Modifier.fillMaxSize(),
            )
            ReferenceOverlay(state)
            AnalysisBitmaps(state, detailed)
            GuideCanvas(state, motion, displayRotationDeg, detailed)
            AutoShutterRing(state)
            CaptureFlash(state.capturing)
            Box(
                Modifier.fillMaxSize().pointerInput(state.spec, state.bufferRotation) {
                    detectTapGestures(
                        onTap = { o -> vm.onTap(o.x, o.y, size.width.toFloat(), size.height.toFloat()) },
                        onLongPress = { vm.clearFocusPoint() },
                    )
                },
            )
        }
    }
}

private data class DrawerEntry(val destination: Destination, val label: Int, val icon: ImageVector)

/** メニュー項目。ふだん使うものだけを並べる。 */
private val drawerMain = listOf(
    DrawerEntry(Destination.GALLERY, R.string.nav_gallery, Icons.Default.PhotoLibrary),
    DrawerEntry(Destination.SESSIONS, R.string.nav_sessions, Icons.Default.Folder),
    DrawerEntry(Destination.KIT_IMPORT, R.string.kit_import, Icons.Default.MoveToInbox),
    DrawerEntry(Destination.SETTINGS, R.string.nav_settings, Icons.Default.Settings),
    DrawerEntry(Destination.HELP, R.string.nav_help, Icons.AutoMirrored.Filled.HelpOutline),
)

/** たまにしか使わないもの。「そのほかの機能」を押すと開く。 */
private val drawerMore = listOf(
    DrawerEntry(Destination.PRESETS, R.string.nav_presets, Icons.Default.Tune),
    DrawerEntry(Destination.REFERENCES, R.string.nav_references, Icons.Default.Image),
    DrawerEntry(Destination.KIT_REMOVE, R.string.kit_remove, Icons.Default.DeleteSweep),
    DrawerEntry(Destination.MARKER_BOARDS, R.string.nav_marker_boards, Icons.Default.QrCode2),
    DrawerEntry(Destination.CALIBRATION, R.string.nav_calibration, Icons.Default.GridOn),
    DrawerEntry(Destination.DIAGNOSTICS, R.string.nav_diagnostics, Icons.Default.Memory),
)

@Composable
private fun CaptureDrawer(onNavigate: (Destination) -> Unit) {
    ModalDrawerSheet(drawerContainerColor = DarkPalette.surface) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = Spacing.l)) {
            Row(Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.xl), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                IconBadge(Icons.Default.CenterFocusStrong, size = 52.dp, tint = DarkPalette.onTertiaryContainer, container = DarkPalette.tertiaryContainer, shape = BadgeShape.SoftBurst)
                Column {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLargeEmphasized)
                    Text(stringResource(R.string.app_tagline), style = MaterialTheme.typography.bodySmall, color = DarkPalette.onSurfaceVariant)
                }
            }
            var more by rememberSaveable { mutableStateOf(false) }
            val entry: @Composable (DrawerEntry) -> Unit = { e ->
                NavigationDrawerItem(
                    label = { Text(stringResource(e.label)) },
                    icon = { Icon(e.icon, contentDescription = null) },
                    selected = false,
                    onClick = { onNavigate(e.destination) },
                    modifier = Modifier.padding(horizontal = Spacing.m),
                )
            }
            drawerMain.forEach { entry(it) }
            HorizontalDivider(Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.s), color = DarkPalette.outline)
            NavigationDrawerItem(
                label = { Text(stringResource(R.string.menu_more)) },
                icon = { Icon(Icons.Default.MoreHoriz, contentDescription = null) },
                badge = { Icon(if (more) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null) },
                selected = false,
                onClick = { more = !more },
                modifier = Modifier.padding(horizontal = Spacing.m),
            )
            if (more) drawerMore.forEach { entry(it) }
        }
    }
}
