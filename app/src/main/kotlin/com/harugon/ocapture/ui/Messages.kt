package com.harugon.ocapture.ui

import androidx.annotation.StringRes
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalResources
import com.harugon.ocapture.R
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** スナックバーに出すメッセージ。文字列は画面側でリソースから組み立てる（ViewModel は Context を持たない）。 */
data class UiMessage(@StringRes val resId: Int, val args: List<Any> = emptyList(), val action: UiAction? = null)

/** メッセージに付ける操作。 */
sealed interface UiAction {
    data class OpenComposite(val captureIds: List<String>) : UiAction
    data class OpenCapture(val captureId: String) : UiAction
}

/** ViewModel から画面へ一度だけ届けるメッセージの通り道。 */
class MessageChannel(capacity: Int = 8) {
    private val flow = MutableSharedFlow<UiMessage>(extraBufferCapacity = capacity)
    val messages: SharedFlow<UiMessage> = flow.asSharedFlow()

    fun send(message: UiMessage) {
        flow.tryEmit(message)
    }

    fun send(@StringRes resId: Int, vararg args: Any) = send(UiMessage(resId, args.toList()))
}

/**
 * [messages] を購読してスナックバーに表示する。操作付きのメッセージで操作が押されたら [onAction] を呼ぶ。
 */
@Composable
fun CollectMessages(messages: Flow<UiMessage>, snackbar: SnackbarHostState, onAction: (UiAction) -> Unit = {}) {
    val res = LocalResources.current
    val currentOnAction by rememberUpdatedState(onAction)
    LaunchedEffect(messages) {
        messages.collect { m ->
            val text = res.getString(m.resId, *m.args.toTypedArray())
            val actionLabel = when (m.action) {
                is UiAction.OpenComposite -> res.getString(R.string.action_composite)
                is UiAction.OpenCapture -> res.getString(R.string.action_view)
                null -> null
            }
            val result = snackbar.showSnackbar(text, actionLabel, duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) m.action?.let(currentOnAction)
        }
    }
}
