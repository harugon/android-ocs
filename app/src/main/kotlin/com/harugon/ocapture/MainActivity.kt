package com.harugon.ocapture

import android.content.pm.ActivityInfo
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import com.harugon.ocapture.core.designsystem.DarkPalette
import com.harugon.ocapture.core.designsystem.LightPalette
import com.harugon.ocapture.core.designsystem.LocalUserPalette
import com.harugon.ocapture.core.designsystem.OCaptureTheme
import com.harugon.ocapture.core.storage.OrientationMode
import com.harugon.ocapture.core.storage.ThemeMode
import com.harugon.ocapture.ui.OCaptureNavHost
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val container get() = (application as OCaptureApp).container

    /** 音量キーによるシャッター要求（撮影画面が購読する）。 */
    private val _shutterKeys = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val shutterKeys: SharedFlow<Unit> = _shutterKeys.asSharedFlow()

    @Volatile
    private var volumeKeyShutter = true

    @Volatile
    var shutterKeyActive = false

    override fun onCreate(savedInstanceState: Bundle?) {
        // 初期表示（撮影画面）はダークのためアイコンは白。画面ごとの切り替えは SystemBarIcons が行う
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            container.preferences.settings.collect { s ->
                volumeKeyShutter = s.volumeKeyShutter
                requestedOrientation = when (s.orientationMode) {
                    OrientationMode.AUTO -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                    OrientationMode.SYSTEM -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
                    OrientationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
                    OrientationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
                }
                if (s.keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
        setContent {
            val settings by container.preferences.settings.collectAsState(initial = null)
            val dark = when (settings?.themeMode ?: ThemeMode.SYSTEM) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            CompositionLocalProvider(LocalUserPalette provides if (dark) DarkPalette else LightPalette) {
                OCaptureTheme {
                    OCaptureNavHost(container)
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (volumeKeyShutter && shutterKeyActive && isShutterKey(keyCode)) {
            if (event.repeatCount == 0) _shutterKeys.tryEmit(Unit)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (volumeKeyShutter && shutterKeyActive && isShutterKey(keyCode)) return true
        return super.onKeyUp(keyCode, event)
    }

    private fun isShutterKey(keyCode: Int) =
        keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_CAMERA
}
