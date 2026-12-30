package com.harugon.ocapture.feature.help

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.ExpandableCard
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.ui.ScreenScaffold

/** 使い方の各節（見出しと本文の文字列リソース）。 */
private val sections = listOf(
    R.string.help_flow_title to R.string.help_flow_body,
    R.string.help_screen_title to R.string.help_screen_body,
    R.string.help_step1_title to R.string.help_step1_body,
    R.string.help_step2_title to R.string.help_step2_body,
    R.string.help_step3_title to R.string.help_step3_body,
    R.string.help_colors_title to R.string.help_colors_body,
    R.string.help_gallery_title to R.string.help_gallery_body,
    R.string.help_display_title to R.string.help_display_body,
    R.string.help_presets_title to R.string.help_presets_body,
    R.string.help_sessions_title to R.string.help_sessions_body,
    R.string.help_kit_title to R.string.help_kit_body,
    R.string.help_markers_title to R.string.help_markers_body,
    R.string.help_calibration_title to R.string.help_calibration_body,
    R.string.help_faq_title to R.string.help_faq_body,
)

@Composable
fun HelpScreen(onBack: () -> Unit) {
    ScreenScaffold(title = stringResource(R.string.nav_help), onBack = onBack) { mod ->
        Column(
            mod.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.m),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            Text(stringResource(R.string.help_intro), style = MaterialTheme.typography.bodyLarge)
            sections.forEachIndexed { i, (title, body) ->
                // 最初の節だけ開いておき、残りは見出しから探せるようにたたむ
                ExpandableCard(stringResource(title), initiallyExpanded = i == 0) {
                    Text(stringResource(body), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
