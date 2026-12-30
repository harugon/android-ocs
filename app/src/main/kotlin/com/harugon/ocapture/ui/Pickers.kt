package com.harugon.ocapture.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.Spacing

/** これより多いときだけ、名前で探す欄を出す。 */
private const val PICKER_SEARCH_THRESHOLD = 10

/**
 * 1つを選ぶ欄。いまの選択だけを見せ、押すと下から一覧が開く。
 * 数が増える選択肢（撮り方・参考画像など）を画面に全部並べないために使う。
 */
@Composable
fun <T> PickerField(label: String, options: List<T>, selected: T, text: @Composable (T) -> String, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(role = Role.DropdownList) { open = true },
        color = OColors.SurfaceContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = Spacing.l, vertical = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = OColors.OnSurfaceVariant)
                Text(text(selected), style = MaterialTheme.typography.bodyLarge, color = OColors.OnSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Default.ExpandMore, null, tint = OColors.OnSurfaceVariant)
        }
    }
    if (open) PickerSheet(label, options, selected, text, onSelect = { onSelect(it); open = false }, onDismiss = { open = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> PickerSheet(title: String, options: List<T>, selected: T, text: @Composable (T) -> String, onSelect: (T) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val named = options.map { it to text(it) }
    val shown = named.filter { (_, n) -> query.isBlank() || n.contains(query.trim(), ignoreCase = true) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(contentPadding = PaddingValues(start = Spacing.l, end = Spacing.l, bottom = Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            item(key = "header") {
                Column(Modifier.padding(bottom = Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                    Text(title, style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.semantics { heading() })
                    if (options.size > PICKER_SEARCH_THRESHOLD) {
                        OutlinedTextField(
                            query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                            placeholder = { Text(stringResource(R.string.picker_search)) },
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                        )
                    }
                    if (shown.isEmpty()) Text(stringResource(R.string.picker_no_match), color = OColors.OnSurfaceVariant)
                }
            }
            items(shown) { (o, name) ->
                val on = o == selected
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                        .selectable(selected = on, role = Role.RadioButton, onClick = { onSelect(o) })
                        .heightIn(min = 52.dp).padding(horizontal = Spacing.m, vertical = Spacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                ) {
                    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = if (on) OColors.Primary else OColors.OnSurface)
                    if (on) Icon(Icons.Default.Check, null, tint = OColors.Primary)
                }
            }
        }
    }
}
