package com.harugon.ocapture.core.model

import kotlinx.serialization.json.Json

/** スキーマ識別子（仕様書1.4節）。JSONのルートに `schema` として埋め込む。 */
object SchemaIds {
    const val PREFIX = "com.harugon.ocapture"
    const val PRESET = "$PREFIX.preset"
    const val PRESET_PACKAGE = "$PREFIX.preset-package"
    const val TASKS = "$PREFIX.tasks"
    const val KIT = "$PREFIX.kit"
    const val CAPTURE = "$PREFIX.capture"
    const val DIAGNOSTICS = "$PREFIX.diagnostics"
    const val CALIBRATION = "$PREFIX.calibration"
    const val EXPORT_MANIFEST = "$PREFIX.export"

    /** 現行のスキーマバージョン。互換性のない変更を加えたら上げる。 */
    const val CURRENT_VERSION = 1
}

/** アプリ全体で共通のJSON設定。 */
object OCaptureJson {
    /** 保存・書き出し用。未知のキーは無視し、既定値も出力する。 */
    val default: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = true
        prettyPrint = false
    }

    /** 人が読むファイル（診断結果・書き出し）用。 */
    val pretty: Json = Json(default) {
        prettyPrint = true
        prettyPrintIndent = "  "
    }
}
