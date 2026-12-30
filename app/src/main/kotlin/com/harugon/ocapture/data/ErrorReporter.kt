package com.harugon.ocapture.data

import io.sentry.Sentry
import io.sentry.SentryLevel
import kotlin.coroutines.cancellation.CancellationException

/**
 * アプリ内で捕捉したエラーを Sentry へ送る。
 * 未捕捉のクラッシュ・ANR・ネイティブクラッシュは Sentry SDK が自動で送る。
 * 画像やメタデータ（ファイル名・メモ等）はタグに含めない。
 */
object ErrorReporter {
    fun report(t: Throwable, where: String) {
        if (t is CancellationException) return
        Sentry.captureException(t) { scope -> scope.setTag("where", where) }
    }

    fun message(text: String, where: String, level: SentryLevel = SentryLevel.ERROR) {
        Sentry.captureMessage(text, level) { scope -> scope.setTag("where", where) }
    }
}
