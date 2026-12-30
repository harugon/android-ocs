package com.harugon.ocapture.feature.alignment

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.harugon.ocapture.AppContainer
import com.harugon.ocapture.core.model.Anchor
import com.harugon.ocapture.core.model.MarkerBoard
import com.harugon.ocapture.core.model.NormalizedRect
import com.harugon.ocapture.core.model.ReferenceImage
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReferencesViewModel(private val c: AppContainer) : ViewModel() {
    val references: StateFlow<List<ReferenceImage>> = c.repository.referenceImages.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val boards: StateFlow<List<MarkerBoard>> = c.repository.markerBoards.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun importFromUri(uri: Uri, name: String, onDone: (ReferenceImage?) -> Unit) {
        viewModelScope.launch { onDone(c.referenceService.createFromUri(uri, name)) }
    }

    suspend fun reference(id: String) = c.repository.referenceImage(id)

    suspend fun bitmap(ref: ReferenceImage, longEdge: Int): Bitmap? = withContext(Dispatchers.IO) { c.referenceService.loadBitmap(ref, longEdge) }

    fun delete(ref: ReferenceImage) {
        // 消したあと画面を閉じるので、画面が消えても最後まで行う
        viewModelScope.launch(NonCancellable) { c.referenceService.delete(ref) }
    }

    /** 名前・アンカー・マーカーボードを保存し、ROI/除外領域が変わった場合は特徴点を再計算する。 */
    suspend fun save(original: ReferenceImage, name: String, roi: NormalizedRect?, exclusions: List<NormalizedRect>, anchors: List<Anchor>, boardId: String?): ReferenceImage {
        var ref = original.copy(name = name, anchors = original.anchors.copy(anchors = anchors), markerBoardId = boardId)
        ref = if (roi != original.roi || exclusions != original.exclusions || original.featureSetId == null) {
            c.referenceService.updateRegions(ref, roi, exclusions)
        } else {
            c.referenceService.save(ref); ref
        }
        return ref
    }
}
