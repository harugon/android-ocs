package com.harugon.ocapture.feature.capture

import android.view.Surface
import android.view.SurfaceHolder
import com.harugon.ocapture.core.model.Size2
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * SurfaceView のサーフェスを、カメラが要求するプレビューサイズに合わせて提供する。
 * SurfaceView はカメラ出力の回転を表示の向きに合わせて自動で適用する。
 */
class PreviewSurfaceController(
    private val onAvailable: (PreviewSurfaceController) -> Unit,
    private val onDestroyed: () -> Unit,
) : SurfaceHolder.Callback {
    private var holder: SurfaceHolder? = null
    private var currentSize: Size2? = null
    private var pending: Pair<Size2, CompletableDeferred<Surface>>? = null

    suspend fun provide(size: Size2): Surface = withContext(Dispatchers.Main) {
        val h = holder ?: throw IllegalStateException("preview surface is not available")
        if (currentSize == size) return@withContext h.surface
        val d = CompletableDeferred<Surface>()
        pending = size to d
        h.setFixedSize(size.width, size.height)
        withTimeoutOrNull(1500) { d.await() } ?: h.surface
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        this.holder = holder
        currentSize = null
        onAvailable(this)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        currentSize = Size2(width, height)
        val p = pending
        if (p != null && p.first == currentSize) {
            pending = null
            p.second.complete(holder.surface)
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        this.holder = null
        currentSize = null
        pending?.second?.cancel()
        pending = null
        onDestroyed()
    }
}
