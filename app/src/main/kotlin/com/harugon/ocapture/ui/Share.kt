package com.harugon.ocapture.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.harugon.ocapture.core.model.CaptureRecord

/** 一度にほかのアプリへ渡す写真の上限。多すぎると受け取る側のアプリが開けないことがある。 */
const val MAX_SHARE_PHOTOS = 100

/**
 * 撮った写真をほかのアプリへ渡す（端末の共有メニューを開く）。JPEG があれば JPEG、なければ RAW を渡す。
 * 渡せる写真が1枚もなければ false。
 */
fun shareCaptures(context: Context, records: List<CaptureRecord>, title: String): Boolean {
    val files = records.mapNotNull { r -> r.metadata.files.firstOrNull { it.mimeType == "image/jpeg" } ?: r.primaryFile }
        .filter { it.uri.startsWith("content://") }
        .take(MAX_SHARE_PHOTOS)
    if (files.isEmpty()) return false
    val uris = files.map { Uri.parse(it.uri) }
    val type = if (files.all { it.mimeType == "image/jpeg" }) "image/jpeg" else "image/*"
    val send = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.single())
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    }
    send.type = type
    send.clipData = ClipData.newRawUri(null, uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return runCatching { context.startActivity(Intent.createChooser(send, title)) }.isSuccess
}
