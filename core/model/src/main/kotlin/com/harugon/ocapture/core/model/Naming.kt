package com.harugon.ocapture.core.model

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 撮影ID `CAP_yyyyMMdd_HHmmss_NNN`（仕様書13.3節）。 */
object CaptureIds {
    const val PREFIX = "CAP_"
    private val formatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.US)
    private val pattern = Regex("^CAP_(\\d{8})_(\\d{6})_(\\d{3,})$")

    fun create(epochMs: Long, sequence: Int, zone: ZoneId = ZoneId.systemDefault()): String {
        require(sequence >= 0)
        val stamp = formatter.format(Instant.ofEpochMilli(epochMs).atZone(zone))
        return "$PREFIX${stamp}_${sequence.toString().padStart(3, '0')}"
    }

    fun isValid(id: String): Boolean = pattern.matches(id)

    /** 同一秒内の連番。秒が変わったら1から振り直す。 */
    class Sequencer(private val zone: ZoneId = ZoneId.systemDefault()) {
        private var lastSecond: Long = -1
        private var seq = 0

        @Synchronized
        fun next(epochMs: Long): String {
            val sec = epochMs / 1000
            seq = if (sec == lastSecond) seq + 1 else 1
            lastSecond = sec
            return create(epochMs, seq, zone)
        }
    }

    fun fileName(captureId: String, extension: String, suffix: String? = null): String =
        if (suffix.isNullOrEmpty()) "$captureId.$extension" else "${captureId}_$suffix.$extension"
}

/**
 * 書き出しファイル名テンプレート（仕様書14.4節）。
 * 例：`{project}_{task}_{preset}_{date}_{sequence}`
 */
object FileNameTemplate {
    val VARIABLES = listOf("project", "session", "task", "preset", "date", "time", "sequence", "lens", "captureId")
    const val DEFAULT = "{captureId}"
    // Android（ICU）の正規表現は閉じ波括弧のエスケープも必須（JVM では不要なためユニットテストでは検出できない）
    private val token = Regex("\\{([a-zA-Z]+)(?::(\\d+))?\\}")
    private val illegal = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

    data class Values(
        val project: String? = null,
        val session: String? = null,
        val task: String? = null,
        val preset: String? = null,
        val epochMs: Long,
        val sequence: Int,
        val lens: String? = null,
        val captureId: String,
        val zone: ZoneId = ZoneId.systemDefault(),
    )

    fun validate(template: String): List<String> = buildList {
        if (template.isBlank()) add("template is empty")
        token.findAll(template).forEach { m ->
            if (m.groupValues[1] !in VARIABLES) add("unknown variable {${m.groupValues[1]}}")
        }
        val withoutTokens = token.replace(template, "")
        if (withoutTokens.contains('{') || withoutTokens.contains('}')) add("unbalanced braces")
    }

    /** `{sequence:4}` のように桁数を指定できる。 */
    fun render(template: String, v: Values): String {
        val dt = Instant.ofEpochMilli(v.epochMs).atZone(v.zone)
        val raw = token.replace(template) { m ->
            val width = m.groupValues[2].toIntOrNull()
            when (m.groupValues[1]) {
                "project" -> v.project.orEmpty()
                "session" -> v.session.orEmpty()
                "task" -> v.task.orEmpty()
                "preset" -> v.preset.orEmpty()
                "date" -> DateTimeFormatter.ofPattern("yyyyMMdd", Locale.US).format(dt)
                "time" -> DateTimeFormatter.ofPattern("HHmmss", Locale.US).format(dt)
                "sequence" -> v.sequence.toString().padStart(width ?: 3, '0')
                "lens" -> v.lens.orEmpty()
                "captureId" -> v.captureId
                else -> m.value
            }
        }
        val cleaned = sanitize(raw)
        return cleaned.ifEmpty { v.captureId }
    }

    fun sanitize(name: String): String = name
        .replace(illegal, "_")
        .replace(Regex("\\s+"), "_")
        .replace(Regex("_+"), "_")
        .trim('_', '.', ' ')
        .take(120)
}
