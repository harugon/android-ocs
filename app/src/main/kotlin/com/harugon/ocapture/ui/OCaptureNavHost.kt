package com.harugon.ocapture.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.harugon.ocapture.AppContainer
import com.harugon.ocapture.feature.capture.CaptureScreen
import com.harugon.ocapture.feature.capture.CaptureViewModel
import com.harugon.ocapture.feature.capture.Destination

object Routes {
    const val CAPTURE = "capture"
    const val GALLERY = "gallery"
    const val CAPTURE_DETAIL = "capture/{id}"
    const val COMPARE = "compare/{a}/{b}"
    const val EXPORT = "export/{ids}"
    const val COMPOSITE = "composite/{ids}"
    const val PRESETS = "presets"
    const val PRESET_EDIT = "preset/{id}"
    const val REFERENCES = "references"
    const val REFERENCE_EDIT = "reference/{id}"
    const val MARKER_BOARDS = "markerBoards"
    const val SESSIONS = "sessions"
    const val SESSION_DETAIL = "session/{id}"
    const val DIAGNOSTICS = "diagnostics"
    const val CALIBRATION = "calibration"
    const val SETTINGS = "settings"
    const val HELP = "help"
    const val LICENSES = "licenses"
    const val KIT_IMPORT = "kitImport"
    const val KIT_REMOVE = "kitRemove"

    fun captureDetail(id: String) = "capture/$id"
    fun compare(a: String, b: String) = "compare/$a/$b"
    fun export(ids: List<String>) = "export/${ids.joinToString(",")}"
    fun composite(ids: List<String>) = "composite/${ids.joinToString(",")}"
    fun presetEdit(id: String) = "preset/$id"
    fun referenceEdit(id: String) = "reference/$id"
    fun sessionDetail(id: String) = "session/$id"
}

@Composable
fun OCaptureNavHost(container: AppContainer) {
    val nav = rememberNavController()
    val back: () -> Unit = { nav.popBackStack() }
    NavHost(nav, startDestination = Routes.CAPTURE) {
        composable(Routes.CAPTURE) {
            val vm: CaptureViewModel = viewModel(factory = factory { CaptureViewModel(container) })
            CaptureScreen(
                vm = vm,
                navigate = { d ->
                    nav.navigate(
                        when (d) {
                            Destination.GALLERY -> Routes.GALLERY
                            Destination.PRESETS -> Routes.PRESETS
                            Destination.REFERENCES -> Routes.REFERENCES
                            Destination.SESSIONS -> Routes.SESSIONS
                            Destination.DIAGNOSTICS -> Routes.DIAGNOSTICS
                            Destination.CALIBRATION -> Routes.CALIBRATION
                            Destination.SETTINGS -> Routes.SETTINGS
                            Destination.MARKER_BOARDS -> Routes.MARKER_BOARDS
                            Destination.HELP -> Routes.HELP
                            Destination.KIT_IMPORT -> Routes.KIT_IMPORT
                            Destination.KIT_REMOVE -> Routes.KIT_REMOVE
                        },
                    )
                },
                openCapture = { nav.navigate(Routes.captureDetail(it)) },
                openComposite = { nav.navigate(Routes.composite(it)) },
            )
        }
        otherRoutes(container, nav, back)
    }
}

internal fun idsArg(s: String?): List<String> = s?.split(",")?.filter { it.isNotBlank() }.orEmpty()

internal val stringArg = listOf(navArgument("id") { type = NavType.StringType })
