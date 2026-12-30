package com.harugon.ocapture.core.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.harugon.ocapture.core.model.ExportOptions
import com.harugon.ocapture.core.model.FileNameTemplate
import com.harugon.ocapture.core.model.OCaptureJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** 画面の配色。 */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** 画面の向き。 */
enum class OrientationMode {
    /** 端末を傾けると回転する（端末の回転ロック中も回転する。カメラアプリ向け）。 */
    AUTO,

    /** 端末の自動回転の設定に従う。 */
    SYSTEM,
    PORTRAIT,
    LANDSCAPE,
}

/** アプリ設定（DataStore）。 */
data class AppSettings(
    val lastPresetId: String? = null,
    val lastLensKey: String? = null,
    val activeSessionId: String? = null,
    val activeTaskId: String? = null,
    val analysisEnabled: Boolean = true,
    val keepScreenOn: Boolean = true,
    val shutterSound: Boolean = true,
    val haptics: Boolean = true,
    val settingsLocked: Boolean = false,
    val volumeKeyShutter: Boolean = true,
    val fileNameTemplate: String = FileNameTemplate.DEFAULT,
    val exportOptions: ExportOptions = ExportOptions(),
    val precisionPanelExpanded: Boolean = true,
    val lastProbeFingerprint: String? = null,
    val analysisMaxFps: Int = 15,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val orientationMode: OrientationMode = OrientationMode.AUTO,
    /** 撮影画面に数値やレンズの一覧などのくわしい情報を出す。オフのときは撮るのに要るものだけを出す（12.1節）。 */
    val detailedCapture: Boolean = false,
    /** 最初の案内（UI-007）を見終えた。保存されていない端末では false になる。 */
    val introSeen: Boolean = true,
    /** 初めて起動した端末（最初の案内を見る前にアプリを閉じても、次に同じ案内を出すために覚えておく）。 */
    val firstRun: Boolean = false,
)

class AppPreferences(private val context: Context) {
    private object Keys {
        val lastPreset = stringPreferencesKey("last_preset")
        val lastLens = stringPreferencesKey("last_lens")
        val activeSession = stringPreferencesKey("active_session")
        val activeTask = stringPreferencesKey("active_task")
        val analysis = booleanPreferencesKey("analysis_enabled")
        val keepScreenOn = booleanPreferencesKey("keep_screen_on")
        val shutterSound = booleanPreferencesKey("shutter_sound")
        val haptics = booleanPreferencesKey("haptics")
        val locked = booleanPreferencesKey("settings_locked")
        val volumeKey = booleanPreferencesKey("volume_key_shutter")
        val template = stringPreferencesKey("file_name_template")
        val export = stringPreferencesKey("export_options")
        val panel = booleanPreferencesKey("precision_panel_expanded")
        val probeFingerprint = stringPreferencesKey("probe_fingerprint")
        val analysisFps = intPreferencesKey("analysis_max_fps")
        val theme = stringPreferencesKey("theme_mode")
        val orientation = stringPreferencesKey("orientation_mode")
        val detailedCapture = booleanPreferencesKey("detailed_capture")
        val introSeen = booleanPreferencesKey("intro_seen")
        val firstRun = booleanPreferencesKey("first_run")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { read(it) }

    private fun read(p: Preferences): AppSettings =
        AppSettings(
            lastPresetId = p[Keys.lastPreset],
            lastLensKey = p[Keys.lastLens],
            activeSessionId = p[Keys.activeSession],
            activeTaskId = p[Keys.activeTask],
            analysisEnabled = p[Keys.analysis] ?: true,
            keepScreenOn = p[Keys.keepScreenOn] ?: true,
            shutterSound = p[Keys.shutterSound] ?: true,
            haptics = p[Keys.haptics] ?: true,
            settingsLocked = p[Keys.locked] ?: false,
            volumeKeyShutter = p[Keys.volumeKey] ?: true,
            fileNameTemplate = p[Keys.template] ?: FileNameTemplate.DEFAULT,
            exportOptions = p[Keys.export]?.let { runCatching { OCaptureJson.default.decodeFromString(ExportOptions.serializer(), it) }.getOrNull() }
                ?: ExportOptions(),
            precisionPanelExpanded = p[Keys.panel] ?: true,
            lastProbeFingerprint = p[Keys.probeFingerprint],
            analysisMaxFps = p[Keys.analysisFps] ?: 15,
            themeMode = p[Keys.theme]?.let { v -> ThemeMode.entries.firstOrNull { it.name == v } } ?: ThemeMode.SYSTEM,
            orientationMode = p[Keys.orientation]?.let { v -> OrientationMode.entries.firstOrNull { it.name == v } } ?: OrientationMode.AUTO,
            detailedCapture = p[Keys.detailedCapture] ?: false,
            introSeen = p[Keys.introSeen] ?: false,
            firstRun = p[Keys.firstRun] ?: false,
        )

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p ->
            val current = read(p)
            val n = transform(current)
            fun <T> set(key: Preferences.Key<T>, v: T?) { if (v == null) p.remove(key) else p[key] = v }
            set(Keys.lastPreset, n.lastPresetId)
            set(Keys.lastLens, n.lastLensKey)
            set(Keys.activeSession, n.activeSessionId)
            set(Keys.activeTask, n.activeTaskId)
            p[Keys.analysis] = n.analysisEnabled
            p[Keys.keepScreenOn] = n.keepScreenOn
            p[Keys.shutterSound] = n.shutterSound
            p[Keys.haptics] = n.haptics
            p[Keys.locked] = n.settingsLocked
            p[Keys.volumeKey] = n.volumeKeyShutter
            p[Keys.template] = n.fileNameTemplate
            p[Keys.export] = OCaptureJson.default.encodeToString(ExportOptions.serializer(), n.exportOptions)
            p[Keys.panel] = n.precisionPanelExpanded
            set(Keys.probeFingerprint, n.lastProbeFingerprint)
            p[Keys.analysisFps] = n.analysisMaxFps
            p[Keys.theme] = n.themeMode.name
            p[Keys.orientation] = n.orientationMode.name
            p[Keys.detailedCapture] = n.detailedCapture
            p[Keys.introSeen] = n.introSeen
            p[Keys.firstRun] = n.firstRun
        }
    }
}
