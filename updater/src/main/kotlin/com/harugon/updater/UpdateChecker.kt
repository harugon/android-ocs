package com.harugon.updater

/** 端末側の情報。 */
internal data class LocalAppInfo(
    val packageName: String,
    val versionCode: Long,
    val sdkInt: Int,
)

/** 更新確認の判定結果。 */
internal sealed interface CheckDecision {
    data object UpToDate : CheckDecision
    data class Available(val info: UpdateInfo) : CheckDecision
    /** 端末が対応しない、または配信側で止められている。 */
    data class NotApplicable(val reason: String) : CheckDecision
    /** 配信側の応答が端末の条件と矛盾する（不正な応答として扱う）。 */
    data class Invalid(val reason: String) : CheckDecision
}

/**
 * バージョン・互換性の判定。配信 Worker の応答を信用しきらず、端末側で再検証する。
 * 更新するのは `remoteVersionCode > localVersionCode` のときだけで、versionName は判定に使わない。
 * versionCode・sha256・署名証明書・minSdk のどれかが取れない応答（配信側に update.json が無いリリース）は更新対象にしない。
 */
internal object UpdateChecker {
    private val HEX64 = Regex("^[0-9a-f]{64}$")
    private val TAG = Regex("^[A-Za-z0-9._-]{1,64}$")

    fun decide(local: LocalAppInfo, res: UpdateJson, expectedApiBase: String): CheckDecision {
        val code = res.versionCode ?: return CheckDecision.NotApplicable("NO_METADATA")
        if (code <= local.versionCode) return CheckDecision.UpToDate
        val pkg = res.packageName ?: return CheckDecision.Invalid("packageName missing")
        if (pkg != local.packageName) return CheckDecision.Invalid("packageName mismatch")
        val minSdk = res.minSdk ?: return CheckDecision.Invalid("minSdk missing")
        if (minSdk > local.sdkInt) return CheckDecision.NotApplicable("INCOMPATIBLE_SDK")
        val tag = res.releaseTag?.takeIf { TAG.matches(it) } ?: return CheckDecision.Invalid("releaseTag")
        val sha = res.sha256?.lowercase()?.takeIf { HEX64.matches(it) } ?: return CheckDecision.Invalid("sha256")
        val cert = res.signingCertificateSha256?.lowercase()?.takeIf { HEX64.matches(it) }
            ?: return CheckDecision.Invalid("signingCertificateSha256")
        val size = res.sizeBytes?.takeIf { it > 0 } ?: return CheckDecision.Invalid("sizeBytes")
        val url = res.downloadUrl ?: return CheckDecision.Invalid("downloadUrl missing")
        // APK の取得先は設定した配信ホストに限る
        if (!isAllowedDownloadUrl(url, expectedApiBase)) return CheckDecision.Invalid("downloadUrl host")
        return CheckDecision.Available(
            UpdateInfo(
                packageName = pkg,
                versionCode = code,
                versionName = res.versionName ?: tag.removePrefix("v"),
                releaseTag = tag,
                minSdk = minSdk,
                targetSdk = res.targetSdk ?: 0,
                sizeBytes = size,
                sha256 = sha,
                signingCertificateSha256 = cert,
                downloadUrl = url,
                publishedAt = res.publishedAt,
                releaseNotes = res.releaseNotes.orEmpty(),
            ),
        )
    }

    /** ダウンロード URL が設定したベース URL と同じ https のスキーム・ホスト・ポート・パス配下か。 */
    fun isAllowedDownloadUrl(url: String, apiBase: String): Boolean {
        val u = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        val b = runCatching { java.net.URI(apiBase) }.getOrNull() ?: return false
        if (u.scheme != "https" || b.scheme != "https") return false
        if (u.rawUserInfo != null) return false
        if (!u.host.equals(b.host, ignoreCase = true) || u.port != b.port) return false
        val basePath = b.rawPath.trimEnd('/')
        val path = u.rawPath ?: return false
        if (path.contains("..")) return false
        return path.startsWith("$basePath/")
    }
}
