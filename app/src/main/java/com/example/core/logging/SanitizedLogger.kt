package com.example.core.logging

import android.util.Log
import com.example.core.security.SecretRedactor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LogEntry(
    val timestampMs: Long,
    val level: String,
    val tag: String,
    val message: String,
)

/**
 * Bounded, secret-redacted diagnostic logger. Never stores raw API keys or sensitive text.
 */
object SanitizedLogger {
    private const val MAX_ENTRIES = 200
    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    @Synchronized
    private fun record(level: String, tag: String, message: String, throwable: Throwable? = null) {
        val safeMessage = SecretRedactor.redact(
            if (throwable != null) "$message (${throwable.javaClass.simpleName}: ${throwable.message})" else message
        )
        val entry = LogEntry(
            timestampMs = System.currentTimeMillis(),
            level = level,
            tag = tag,
            message = safeMessage,
        )
        val updated = (_entries.value + entry).takeLast(MAX_ENTRIES)
        _entries.value = updated
        when (level) {
            "E" -> Log.e("FF/$tag", safeMessage)
            "W" -> Log.w("FF/$tag", safeMessage)
            "I" -> Log.i("FF/$tag", safeMessage)
            else -> Log.d("FF/$tag", safeMessage)
        }
    }

    fun d(tag: String, message: String) = record("D", tag, message)
    fun i(tag: String, message: String) = record("I", tag, message)
    fun w(tag: String, message: String, t: Throwable? = null) = record("W", tag, message, t)
    fun e(tag: String, message: String, t: Throwable? = null) = record("E", tag, message, t)

    fun clear() {
        _entries.value = emptyList()
    }

    fun exportSanitizedText(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        return _entries.value.joinToString("\n") { entry ->
            "${sdf.format(Date(entry.timestampMs))} [${entry.level}/${entry.tag}] ${SecretRedactor.redact(entry.message)}"
        }
    }
}
