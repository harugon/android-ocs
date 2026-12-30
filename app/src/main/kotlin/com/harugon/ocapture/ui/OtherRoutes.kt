package com.harugon.ocapture.ui

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.harugon.ocapture.AppContainer
import com.harugon.ocapture.feature.alignment.MarkerBoardsScreen
import com.harugon.ocapture.feature.alignment.MarkerBoardsViewModel
import com.harugon.ocapture.feature.alignment.ReferenceEditorScreen
import com.harugon.ocapture.feature.alignment.ReferenceListScreen
import com.harugon.ocapture.feature.alignment.ReferencesViewModel
import com.harugon.ocapture.feature.calibration.CalibrationScreen
import com.harugon.ocapture.feature.calibration.CalibrationViewModel
import com.harugon.ocapture.feature.diagnostics.DiagnosticsScreen
import com.harugon.ocapture.feature.diagnostics.DiagnosticsViewModel
import com.harugon.ocapture.feature.gallery.CaptureDetailScreen
import com.harugon.ocapture.feature.gallery.CompareScreen
import com.harugon.ocapture.feature.gallery.CompositeScreen
import com.harugon.ocapture.feature.gallery.CompositeViewModel
import com.harugon.ocapture.feature.gallery.ExportScreen
import com.harugon.ocapture.feature.gallery.ExportViewModel
import com.harugon.ocapture.feature.gallery.GalleryScreen
import com.harugon.ocapture.feature.gallery.GalleryViewModel
import com.harugon.ocapture.feature.help.HelpScreen
import com.harugon.ocapture.feature.kit.KitImportScreen
import com.harugon.ocapture.feature.kit.KitImportViewModel
import com.harugon.ocapture.feature.kit.KitRemoveScreen
import com.harugon.ocapture.feature.kit.KitRemoveViewModel
import com.harugon.ocapture.feature.presets.PresetEditorScreen
import com.harugon.ocapture.feature.presets.PresetListScreen
import com.harugon.ocapture.feature.presets.PresetsViewModel
import com.harugon.ocapture.feature.sessions.SessionDetailScreen
import com.harugon.ocapture.feature.sessions.SessionsScreen
import com.harugon.ocapture.feature.sessions.SessionsViewModel
import com.harugon.ocapture.feature.settings.LicensesScreen
import com.harugon.ocapture.feature.settings.SettingsScreen
import com.harugon.ocapture.feature.settings.SettingsViewModel

/** 撮影画面以外の全画面のルート。 */
internal fun NavGraphBuilder.otherRoutes(container: AppContainer, nav: NavHostController, back: () -> Unit) {
    val toCapture: () -> Unit = { nav.popBackStack(Routes.CAPTURE, inclusive = false) }
    val idsArgs = listOf(navArgument("ids") { type = NavType.StringType })

    composable(Routes.GALLERY) {
        val vm: GalleryViewModel = viewModel(factory = factory { GalleryViewModel(container) })
        GalleryScreen(
            vm = vm,
            onBack = back,
            openDetail = { nav.navigate(Routes.captureDetail(it)) },
            openCompare = { a, b -> nav.navigate(Routes.compare(a, b)) },
            openExport = { nav.navigate(Routes.export(it)) },
            openComposite = { nav.navigate(Routes.composite(it)) },
        )
    }
    composable(Routes.CAPTURE_DETAIL, arguments = stringArg) { entry ->
        val vm: GalleryViewModel = viewModel(factory = factory { GalleryViewModel(container) })
        CaptureDetailScreen(
            vm = vm,
            captureId = entry.arguments?.getString("id").orEmpty(),
            onBack = back,
            openCompare = { a, b -> nav.navigate(Routes.compare(a, b)) },
            openExport = { nav.navigate(Routes.export(it)) },
        )
    }
    composable(Routes.COMPARE, arguments = listOf(navArgument("a") { type = NavType.StringType }, navArgument("b") { type = NavType.StringType })) { entry ->
        val vm: GalleryViewModel = viewModel(factory = factory { GalleryViewModel(container) })
        CompareScreen(vm, entry.arguments?.getString("a").orEmpty(), entry.arguments?.getString("b").orEmpty(), back)
    }
    composable(Routes.EXPORT, arguments = idsArgs) { entry ->
        val ids = idsArg(entry.arguments?.getString("ids"))
        val vm: ExportViewModel = viewModel(factory = factory { ExportViewModel(container, ids) })
        ExportScreen(vm, back)
    }
    composable(Routes.COMPOSITE, arguments = idsArgs) { entry ->
        val ids = idsArg(entry.arguments?.getString("ids"))
        val vm: CompositeViewModel = viewModel(factory = factory { CompositeViewModel(container, ids) })
        CompositeScreen(vm, back, openCapture = { nav.navigate(Routes.captureDetail(it)) })
    }
    composable(Routes.PRESETS) {
        val vm: PresetsViewModel = viewModel(factory = factory { PresetsViewModel(container) })
        PresetListScreen(vm, back, onUse = toCapture, edit = { nav.navigate(Routes.presetEdit(it)) })
    }
    composable(Routes.PRESET_EDIT, arguments = stringArg) { entry ->
        val vm: PresetsViewModel = viewModel(factory = factory { PresetsViewModel(container) })
        PresetEditorScreen(
            vm, entry.arguments?.getString("id").orEmpty(), back, onUse = toCapture,
            openCopy = { id -> nav.navigate(Routes.presetEdit(id)) { popUpTo(Routes.PRESET_EDIT) { inclusive = true } } },
        )
    }
    composable(Routes.REFERENCES) {
        val vm: ReferencesViewModel = viewModel(factory = factory { ReferencesViewModel(container) })
        ReferenceListScreen(vm, back, edit = { nav.navigate(Routes.referenceEdit(it)) })
    }
    composable(Routes.REFERENCE_EDIT, arguments = stringArg) { entry ->
        val vm: ReferencesViewModel = viewModel(factory = factory { ReferencesViewModel(container) })
        ReferenceEditorScreen(vm, entry.arguments?.getString("id").orEmpty(), back)
    }
    composable(Routes.MARKER_BOARDS) {
        val vm: MarkerBoardsViewModel = viewModel(factory = factory { MarkerBoardsViewModel(container) })
        MarkerBoardsScreen(vm, back)
    }
    composable(Routes.SESSIONS) {
        val vm: SessionsViewModel = viewModel(factory = factory { SessionsViewModel(container) })
        SessionsScreen(vm, back, open = { nav.navigate(Routes.sessionDetail(it)) }, importKit = { nav.navigate(Routes.KIT_IMPORT) })
    }
    composable(Routes.KIT_REMOVE) {
        val vm: KitRemoveViewModel = viewModel(factory = factory { KitRemoveViewModel(container) })
        KitRemoveScreen(vm, back)
    }
    composable(Routes.KIT_IMPORT) {
        val vm: KitImportViewModel = viewModel(factory = factory { KitImportViewModel(container) })
        KitImportScreen(vm, back, openSession = { id ->
            nav.navigate(Routes.sessionDetail(id)) { popUpTo(Routes.KIT_IMPORT) { inclusive = true } }
        })
    }
    composable(Routes.SESSION_DETAIL, arguments = stringArg) { entry ->
        val vm: SessionsViewModel = viewModel(factory = factory { SessionsViewModel(container) })
        SessionDetailScreen(
            vm = vm,
            sessionId = entry.arguments?.getString("id").orEmpty(),
            onBack = back,
            openCapture = { nav.navigate(Routes.captureDetail(it)) },
            startCapture = { nav.popBackStack(Routes.CAPTURE, inclusive = false) },
            openExport = { nav.navigate(Routes.export(it)) },
        )
    }
    composable(Routes.DIAGNOSTICS) {
        val vm: DiagnosticsViewModel = viewModel(factory = factory { DiagnosticsViewModel(container) })
        DiagnosticsScreen(vm, back)
    }
    composable(Routes.CALIBRATION) {
        val vm: CalibrationViewModel = viewModel(factory = factory { CalibrationViewModel(container) })
        CalibrationScreen(vm, back)
    }
    composable(Routes.SETTINGS) {
        val vm: SettingsViewModel = viewModel(factory = factory { SettingsViewModel(container) })
        SettingsScreen(vm, back, openLicenses = { nav.navigate(Routes.LICENSES) })
    }
    composable(Routes.LICENSES) { LicensesScreen(back) }
    composable(Routes.HELP) {
        HelpScreen(back)
    }
}
