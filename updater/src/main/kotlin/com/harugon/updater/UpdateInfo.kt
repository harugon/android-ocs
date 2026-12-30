package com.harugon.updater

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `GET /{appId}.json` のレスポンス。取れなかった項目は null（配信側の update.json が無いリリースなど）。
 * 未知の項目は読み飛ばす。
 */
@Serializable
internal data class UpdateJson(
    val appId: String? = null,
    val name: String? = null,
    val packageName: String? = null,
    val versionName: String? = null,
    val versionCode: Long? = null,
    val releaseTag: String? = null,
    val downloadUrl: String? = null,
    val apkAssetName: String? = null,
    val sizeBytes: Long? = null,
    val sha256: String? = null,
    val signingCertificateSha256: String? = null,
    val minSdk: Int? = null,
    val targetSdk: Int? = null,
    val publishedAt: String? = null,
    val releaseNotes: String? = null,
)

/** 更新の対象となるリリース。端末側の検証（13章）に必要な値をすべて持つ。 */
@Serializable
data class UpdateInfo(
    val packageName: String,
    val versionCode: Long,
    val versionName: String,
    val releaseTag: String,
    val minSdk: Int,
    val targetSdk: Int,
    val sizeBytes: Long,
    val sha256: String,
    val signingCertificateSha256: String,
    val downloadUrl: String,
    val forceUpdate: Boolean = false,
    val publishedAt: String? = null,
    val releaseNotes: String = "",
)

/** 更新履歴の1件（16章「更新履歴」）。 */
@Serializable
data class UpdateHistoryEntry(
    @SerialName("at") val atEpochMillis: Long,
    val versionName: String,
    val versionCode: Long,
    val result: String,
    val message: String? = null,
)
