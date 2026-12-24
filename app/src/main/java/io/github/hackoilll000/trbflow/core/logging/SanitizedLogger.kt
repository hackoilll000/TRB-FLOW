package io.github.hackoilll000.trbflow.core.logging

import android.util.Log
import io.github.hackoilll000.trbflow.core.security.SecretRedactor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LogEntry(
    val id: Long,
    val timestampMs: Long,
    val level: String,
    val tag: String,
    val message: String,
)

object SanitizedLogger {
    private const val MAX_ENTRIES = 250
    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()
    private var nextId = 1L

    fun i(tag: String, message: String) {
        val clean = SecretRedactor.redact(message)
        runCatching { Log.i(tag, clean) }
        append("INFO", tag, clean)
    }

    fun w(tag: String, message: String) {
        val clean = SecretRedactor.redact(message)
        runCatching { Log.w(tag, clean) }
        append("WARN", tag, clean)
    }

    fun e(tag: String, message: String, error: Throwable? = null) {
        val suffix = if (error != null) " (${SecretRedactor.redact(error.message ?: error.javaClass.simpleName)})" else ""
        val clean = SecretRedactor.redact(message) + suffix
        runCatching { Log.e(tag, clean) }
        append("ERROR", tag, clean)
    }

    fun clear() {
        _entries.value = emptyList()
    }

    @Synchronized
    private fun append(level: String, tag: String, message: String) {
        val list = (_entries.value + LogEntry(nextId++, System.currentTimeMillis(), level, tag, message))
        _entries.value = if (list.size > MAX_ENTRIES) list.takeLast(MAX_ENTRIES) else list
    }
}
