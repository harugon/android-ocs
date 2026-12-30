package com.harugon.ocapture.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.ExpandableCard
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.ScreenNote
import com.harugon.ocapture.core.designsystem.SectionCard
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.ui.ScreenScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext


/** アプリに組み込んでいるソフトウェア。増減したら、ここも直す（gradle/libs.versions.toml の implementation）。 */
private data class UsedSoftware(val name: String, val holder: String, val license: License)

private enum class License(val title: String, val text: Int) {
    APACHE_2("Apache License 2.0", R.raw.license_apache_2_0),
    MIT_SENTRY("MIT License", R.raw.license_mit_sentry),
}

private val used = listOf(
    UsedSoftware("AndroidX（Jetpack Compose, Room, DataStore, WorkManager）", "The Android Open Source Project", License.APACHE_2),
    UsedSoftware("Material Icons", "Google", License.APACHE_2),
    UsedSoftware("Kotlin, kotlinx.coroutines, kotlinx.serialization", "JetBrains", License.APACHE_2),
    UsedSoftware("OpenCV", "OpenCV team", License.APACHE_2),
    UsedSoftware("Sentry Android SDK", "Sentry", License.MIT_SENTRY),
)

/** 横幅の決まった原文の改行をほどき、画面の幅で折り返せるようにする（段落の区切りは残す）。 */
private fun paragraphs(text: String): String =
    text.trim().split(Regex("\\n\\s*\\n")).joinToString("\n\n") { p -> p.lines().joinToString(" ") { it.trim() }.trim() }

/** 使っているソフトウェアとライセンスの全文。 */
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val res = LocalResources.current
    ScreenScaffold(title = stringResource(R.string.licenses_short), onBack = onBack) { mod ->
        Column(mod.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            ScreenNote(stringResource(R.string.licenses_note))
            SectionCard {
                used.forEach { u ->
                    Column(Modifier.fillMaxWidth().padding(vertical = Spacing.xs)) {
                        Text(u.name, style = MaterialTheme.typography.titleSmall)
                        Text("${u.holder} · ${u.license.title}", style = MaterialTheme.typography.bodySmall, color = OColors.OnSurfaceVariant)
                    }
                }
            }
            License.entries.forEach { l ->
                ExpandableCard(l.title) {
                    val text by produceState("", l) {
                        value = withContext(Dispatchers.IO) { res.openRawResource(l.text).bufferedReader().use { paragraphs(it.readText()) } }
                    }
                    Text(text, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
