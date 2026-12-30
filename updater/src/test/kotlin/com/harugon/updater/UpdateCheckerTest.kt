package com.harugon.updater

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    private val base = "https://updates.example.com"
    private val local = LocalAppInfo("com.harugon.ocapture", 1001, 37)

    private fun res(
        code: Long? = 1012,
        pkg: String? = "com.harugon.ocapture",
        minSdk: Int? = 37,
        url: String? = "$base/ocapture.apk",
        sha: String? = "A".repeat(64),
        cert: String? = "b".repeat(64),
        tag: String? = "v0.4.0",
    ) = UpdateJson(
        appId = "ocapture",
        packageName = pkg,
        versionName = "0.4.0",
        versionCode = code,
        releaseTag = tag,
        downloadUrl = url,
        apkAssetName = "OCaptureStudio-0.4.0.apk",
        sizeBytes = 100,
        sha256 = sha,
        signingCertificateSha256 = cert,
        minSdk = minSdk,
        targetSdk = 37,
    )

    @Test fun newerVersionIsAvailable() {
        val d = UpdateChecker.decide(local, res(), base)
        assertTrue(d is CheckDecision.Available)
        d as CheckDecision.Available
        assertEquals(1012L, d.info.versionCode)
        assertEquals("a".repeat(64), d.info.sha256) // 小文字にそろえる
        assertEquals("$base/ocapture.apk", d.info.downloadUrl)
    }

    @Test fun sameOrLowerVersionIsNotAnUpdate() {
        assertEquals(CheckDecision.UpToDate, UpdateChecker.decide(local, res(code = 1001), base))
        assertEquals(CheckDecision.UpToDate, UpdateChecker.decide(local, res(code = 900), base))
    }

    @Test fun releaseWithoutVersionCodeIsNotApplicable() { // update.json が無いリリース
        val noMeta = res(code = null, sha = null, cert = null, minSdk = null)
        assertEquals(CheckDecision.NotApplicable("NO_METADATA"), UpdateChecker.decide(local, noMeta, base))
    }

    @Test fun newerReleaseMissingDigestOrCertIsRejected() {
        assertTrue(UpdateChecker.decide(local, res(sha = null), base) is CheckDecision.Invalid)
        assertTrue(UpdateChecker.decide(local, res(cert = null), base) is CheckDecision.Invalid)
    }

    @Test fun otherPackageIsRejected() {
        assertTrue(UpdateChecker.decide(local, res(pkg = "com.evil"), base) is CheckDecision.Invalid)
    }

    @Test fun unsupportedSdkIsNotApplicable() {
        assertEquals(CheckDecision.NotApplicable("INCOMPATIBLE_SDK"), UpdateChecker.decide(local, res(minSdk = 38), base))
    }

    @Test fun malformedDigestOrTagIsRejected() {
        assertTrue(UpdateChecker.decide(local, res(sha = "xyz"), base) is CheckDecision.Invalid)
        assertTrue(UpdateChecker.decide(local, res(tag = "v1/../x"), base) is CheckDecision.Invalid)
    }

    @Test fun downloadMustStayOnTheConfiguredHost() {
        assertTrue(UpdateChecker.decide(local, res(url = "https://evil.example.com/ocapture.apk"), base) is CheckDecision.Invalid)
        assertTrue(UpdateChecker.decide(local, res(url = null), base) is CheckDecision.Invalid)
        assertFalse(UpdateChecker.isAllowedDownloadUrl("http://updates.example.com/ocapture.apk", base))
        assertFalse(UpdateChecker.isAllowedDownloadUrl("https://updates.example.com:8443/ocapture.apk", base))
        assertFalse(UpdateChecker.isAllowedDownloadUrl("https://user@updates.example.com/ocapture.apk", base))
        assertFalse(UpdateChecker.isAllowedDownloadUrl("https://updates.example.com/../ocapture.apk", base))
        assertTrue(UpdateChecker.isAllowedDownloadUrl("https://UPDATES.example.com/ocapture.apk", base))
    }

    @Test fun baseUrlWithPathKeepsDownloadUnderIt() {
        val b = "https://example.com/updates"
        assertTrue(UpdateChecker.isAllowedDownloadUrl("$b/ocapture.apk", b))
        assertFalse(UpdateChecker.isAllowedDownloadUrl("https://example.com/other/ocapture.apk", b))
    }

    @Test fun parsesTheWorkerResponse() { // GET /ocapture.json（Worker の payload と同じ形。未知の項目は読み飛ばす）
        val text = """
            {"appId":"ocapture","name":"OCapture Studio","packageName":"com.harugon.ocapture","versionName":"0.4.0",
             "versionCode":1012,"releaseTag":"v0.4.0","downloadUrl":"$base/ocapture.apk","apkAssetName":"OCaptureStudio-0.4.0.apk",
             "sizeBytes":31811925,"sha256":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","signingCertificateSha256":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb","minSdk":37,"targetSdk":37,
             "publishedAt":"2026-12-11T10:00:00Z","releaseNotes":"notes","futureField":1}
        """.trimIndent()
        val parsed = Json { ignoreUnknownKeys = true }.decodeFromString(UpdateJson.serializer(), text)
        assertEquals(1012L, parsed.versionCode)
        assertTrue(UpdateChecker.decide(local, parsed, base) is CheckDecision.Available)
    }

    @Test fun parsesTheWorkerResponseWithNulls() { // update.json の無いリリース
        val text = """{"appId":"ocapture","packageName":"com.harugon.ocapture","versionName":"0.4.0","versionCode":null,
            "releaseTag":"v0.4.0","downloadUrl":"$base/ocapture.apk","sizeBytes":1,"sha256":null,"signingCertificateSha256":null,
            "minSdk":null,"targetSdk":null,"publishedAt":null,"releaseNotes":""}"""
        val parsed = Json { ignoreUnknownKeys = true }.decodeFromString(UpdateJson.serializer(), text)
        assertEquals(CheckDecision.NotApplicable("NO_METADATA"), UpdateChecker.decide(local, parsed, base))
    }
}
