package com.harugon.ocapture.ui

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.IntSize
import com.harugon.ocapture.core.model.CaptureRecord
import com.harugon.ocapture.core.storage.CaptureStorage
import com.harugon.ocapture.core.storage.ImageOps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 表示用の縮小画像キャッシュ（原本は変更しない）。 */
object ImageCache {
    private val cache = object : LruCache<String, Bitmap>(64 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    suspend fun load(storage: CaptureStorage, record: CaptureRecord, longEdge: Int): Bitmap? {
        val f = record.metadata.files.firstOrNull { it.mimeType == "image/jpeg" } ?: return null
        val key = "${f.uri}@$longEdge"
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            ImageOps.decodeUpright({ storage.openInput(f.uri) }, longEdge)
        }?.also { cache.put(key, it) }
    }

    fun clear() = cache.evictAll()
}

/** 表示用画像の読み込み状態。[done] が true で [bitmap] が null なら読み込み失敗（またはJPEGなし）。 */
data class CaptureImage(val bitmap: Bitmap?, val done: Boolean)

@Composable
fun rememberCaptureImage(storage: CaptureStorage, record: CaptureRecord?, longEdge: Int): CaptureImage {
    val state by produceState(CaptureImage(null, false), record?.captureId, longEdge) {
        val bmp = record?.let { r -> runCatching { ImageCache.load(storage, r, longEdge) }.getOrNull() }
        value = CaptureImage(bmp, true)
    }
    return state
}

@Composable
fun rememberCaptureBitmap(storage: CaptureStorage, record: CaptureRecord?, longEdge: Int): Bitmap? =
    rememberCaptureImage(storage, record, longEdge).bitmap

/** ピンチズーム・パンの状態（比較画面では2画像で共有して同期する）。 */
@Stable
class ZoomState {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }

    /** 拡大・移動する。画像が枠の外へ出ていってしまわないよう、動かせる範囲を枠の中に収める。 */
    fun transform(zoom: Float, pan: Offset, size: IntSize) {
        scale = (scale * zoom).coerceIn(1f, MAX_ZOOM)
        val maxX = size.width * (scale - 1f) / 2f
        val maxY = size.height * (scale - 1f) / 2f
        offset = Offset((offset.x + pan.x).coerceIn(-maxX, maxX), (offset.y + pan.y).coerceIn(-maxY, maxY))
    }

    /** 2回押しで拡大・元に戻す。 */
    fun toggle(at: Offset, size: IntSize) {
        if (scale > 1f) return reset()
        val center = Offset(size.width / 2f, size.height / 2f)
        transform(DOUBLE_TAP_ZOOM, (center - at) * (DOUBLE_TAP_ZOOM - 1f), size)
    }
}

private const val MAX_ZOOM = 12f
private const val DOUBLE_TAP_ZOOM = 2.5f

@Composable
fun rememberZoomState() = remember { ZoomState() }

/**
 * ピンチで拡大、2回押しで拡大と元に戻す。拡大していないときの1本指の動きは受け取らず、
 * 写真の上からでも画面をスクロールできるようにする。
 */
fun Modifier.zoomable(state: ZoomState): Modifier = this
    .pointerInput(state) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            do {
                val event = awaitPointerEvent()
                val pinching = event.changes.count { it.pressed } > 1
                if (pinching || state.scale > 1f) {
                    val zoom = if (pinching) event.calculateZoom() else 1f
                    val pan = event.calculatePan()
                    if (zoom != 1f || pan != Offset.Zero) {
                        state.transform(zoom, pan, size)
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                }
            } while (event.changes.any { it.pressed })
        }
    }
    .pointerInput(state) { detectTapGestures(onDoubleTap = { state.toggle(it, size) }) }
    .graphicsLayer {
        scaleX = state.scale
        scaleY = state.scale
        translationX = state.offset.x
        translationY = state.offset.y
    }
