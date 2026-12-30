package com.harugon.ocapture.feature.alignment

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumExtendedFloatingActionButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.harugon.ocapture.R
import com.harugon.ocapture.core.designsystem.EmptyState
import com.harugon.ocapture.core.designsystem.OColors
import com.harugon.ocapture.core.designsystem.ScreenNote
import com.harugon.ocapture.core.designsystem.Spacing
import com.harugon.ocapture.core.model.ReferenceImage
import com.harugon.ocapture.ui.ScreenScaffold
import kotlinx.coroutines.launch

@Composable
fun ReferenceListScreen(vm: ReferencesViewModel, onBack: () -> Unit, edit: (String) -> Unit) {
    val refs by vm.references.collectAsState()
    val strings = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.importFromUri(uri, strings.getString(R.string.reference_default_name, refs.size + 1)) { r ->
            if (r == null) scope.launch { snackbar.showSnackbar(strings.getString(R.string.msg_reference_failed)) } else edit(r.id)
        }
    }
    val pick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(refs, query) { if (query.isBlank()) refs else refs.filter { it.name.contains(query.trim(), ignoreCase = true) } }
    ScreenScaffold(
        title = stringResource(R.string.nav_references),
        onBack = onBack,
        wide = true,
        snackbar = snackbar,
        floating = {
            if (refs.isNotEmpty()) MediumExtendedFloatingActionButton(onClick = pick, icon = { Icon(Icons.Default.AddPhotoAlternate, null) }, text = { Text(stringResource(R.string.reference_import)) })
        },
    ) { mod ->
        if (refs.isEmpty()) {
            EmptyState(
                stringResource(R.string.references_empty), mod, icon = Icons.Default.Image, body = stringResource(R.string.references_empty_body),
                actionLabel = stringResource(R.string.reference_import), onAction = pick,
            )
            return@ScreenScaffold
        }
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp), mod.fillMaxSize(),
            contentPadding = PaddingValues(start = Spacing.m, end = Spacing.m, top = Spacing.s, bottom = 96.dp),
            horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            if (refs.size > REF_SEARCH_THRESHOLD) item(key = "search", span = { GridItemSpan(maxLineSpan) }) {
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text(stringResource(R.string.picker_search)) }, leadingIcon = { Icon(Icons.Default.Search, null) },
                )
            }
            if (shown.isEmpty()) item(key = "none", span = { GridItemSpan(maxLineSpan) }) { ScreenNote(stringResource(R.string.picker_no_match)) }
            items(shown, key = { it.id }) { r -> RefCard(vm, r) { edit(r.id) } }
        }
    }
}

/** これより多いときだけ、名前で探す欄を出す。 */
private const val REF_SEARCH_THRESHOLD = 8

@Composable
private fun RefCard(vm: ReferencesViewModel, r: ReferenceImage, onClick: () -> Unit) {
    val bmp by produceState<Bitmap?>(null, r.id) { value = vm.bitmap(r, 400) }
    Column(Modifier.clip(MaterialTheme.shapes.medium).clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.medium).background(OColors.SurfaceHigh), contentAlignment = Alignment.Center) {
            bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                ?: Icon(Icons.Default.Image, null, tint = OColors.OnSurfaceVariant)
        }
        Column(Modifier.padding(horizontal = Spacing.xs).padding(bottom = Spacing.s)) {
            Text(r.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            val marks = r.anchors.anchors.size
            val notes = listOfNotNull(
                if (r.roi != null) stringResource(R.string.reference_has_roi) else null,
                if (marks > 0) pluralStringResource(R.plurals.reference_marks, marks, marks) else null,
            )
            if (notes.isNotEmpty()) Text(notes.joinToString(" · "), color = OColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}
