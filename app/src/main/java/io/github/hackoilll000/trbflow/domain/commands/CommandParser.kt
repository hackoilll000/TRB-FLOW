package io.github.hackoilll000.trbflow.domain.commands

import io.github.hackoilll000.trbflow.core.model.AgentCommand
import io.github.hackoilll000.trbflow.core.model.CommandType

object CommandParser {

    private val blockedDesktopVerbs = setOf("drag", "hover", "exec", "shell", "bash", "powershell", "cmd")
    private val blockedKeyCombos = setOf("ctrl+c", "ctrl+v", "cmd+c", "cmd+v", "alt+tab", "cmd+space")

    fun parseLine(rawLine: String, index: Int): Result<AgentCommand?> {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("```")) {
            return Result.success(null)
        }
        val tokens = tokenize(trimmed)
        if (tokens.isEmpty()) return Result.success(null)

        val verb = tokens.first().lowercase()
        if (verb in blockedDesktopVerbs || tokens.any { it.lowercase() in blockedKeyCombos }) {
            return Result.failure(IllegalArgumentException("Desktop-only verb '$verb' is unsupported on Android."))
        }

        val rest = tokens.drop(1)
        return when (verb) {
            "observe", "observe_screen", "screenshot", "scan" ->
                Result.success(AgentCommand(index, CommandType.OBSERVE_SCREEN, trimmed))

            "tap", "click", "press" -> parseTwoNumbers(rest)?.let { (x, y) ->
                val label = rest.drop(2).joinToString(" ").trim()
                Result.success(AgentCommand(index, CommandType.TAP, trimmed, mapOf("x" to x.toString(), "y" to y.toString(), "label" to label)))
            } ?: rest.firstOrNull()?.toIntOrNull()?.let { nodeId ->
                Result.success(AgentCommand(index, CommandType.TAP, trimmed, mapOf("node_id" to nodeId.toString())))
            } ?: Result.failure(IllegalArgumentException("tap requires x y (0..1000) or node_id"))

            "long_press", "hold" -> parseTwoNumbers(rest)?.let { (x, y) ->
                Result.success(AgentCommand(index, CommandType.LONG_PRESS, trimmed, mapOf("x" to x.toString(), "y" to y.toString())))
            } ?: Result.failure(IllegalArgumentException("long_press requires x y (0..1000)"))

            "swipe" -> parseFourNumbers(rest)?.let { (x1, y1, x2, y2) ->
                val dur = rest.getOrNull(4)?.toIntOrNull()?.coerceIn(100, 3000) ?: 420
                Result.success(
                    AgentCommand(
                        index, CommandType.SWIPE, trimmed,
                        mapOf("x1" to x1.toString(), "y1" to y1.toString(), "x2" to x2.toString(), "y2" to y2.toString(), "duration_ms" to dur.toString())
                    )
                )
            } ?: Result.failure(IllegalArgumentException("swipe requires x1 y1 x2 y2"))

            "scroll" -> {
                val dir = rest.firstOrNull()?.lowercase()?.takeIf { it in setOf("up", "down", "left", "right") } ?: "down"
                Result.success(AgentCommand(index, CommandType.SCROLL, trimmed, mapOf("direction" to dir)))
            }

            "type", "type_text", "input", "write" -> {
                val text = rest.joinToString(" ").trim()
                if (text.isEmpty()) Result.failure(IllegalArgumentException("type_text requires text"))
                else Result.success(AgentCommand(index, CommandType.TYPE_TEXT, trimmed, mapOf("text" to text)))
            }

            "open", "open_app", "launch" -> {
                val app = rest.joinToString(" ").trim()
                if (app.isEmpty()) Result.failure(IllegalArgumentException("open_app requires app name"))
                else Result.success(AgentCommand(index, CommandType.OPEN_APPLICATION, trimmed, mapOf("app" to app)))
            }

            "open_url", "browse", "website" -> {
                val url = rest.joinToString(" ").trim()
                if (url.isEmpty()) Result.failure(IllegalArgumentException("open_url requires url"))
                else Result.success(AgentCommand(index, CommandType.OPEN_URL, trimmed, mapOf("url" to url)))
            }

            "research", "lookup", "wiki" -> {
                val topic = rest.joinToString(" ").trim()
                if (topic.isEmpty()) Result.failure(IllegalArgumentException("research requires topic"))
                else Result.success(AgentCommand(index, CommandType.RESEARCH, trimmed, mapOf("text" to topic)))
            }

            "download_image", "save_image" -> {
                val target = rest.joinToString(" ").trim()
                Result.success(AgentCommand(index, CommandType.DOWNLOAD_IMAGE, trimmed, mapOf("target" to target)))
            }

            "capture_photo", "take_photo", "camera" ->
                Result.success(AgentCommand(index, CommandType.CAPTURE_PHOTO, trimmed))

            "record_media", "record" -> {
                val kind = rest.firstOrNull()?.lowercase() ?: "video"
                Result.success(AgentCommand(index, CommandType.RECORD_MEDIA, trimmed, mapOf("kind" to kind)))
            }

            "draw_sketch", "draw", "sketch" -> {
                val subject = rest.joinToString(" ").trim().ifBlank { "TRB Flow Sketch" }
                Result.success(AgentCommand(index, CommandType.DRAW_SKETCH, trimmed, mapOf("text" to subject)))
            }

            "voice_note", "dictate" -> {
                val text = rest.joinToString(" ").trim()
                Result.success(AgentCommand(index, CommandType.VOICE_NOTE, trimmed, mapOf("text" to text)))
            }

            "write_code", "code" -> {
                val fileName = rest.firstOrNull().orEmpty()
                val body = rest.drop(1).joinToString(" ").trim()
                val targetApp = rest.lastOrNull()?.takeIf { it.startsWith("app:") }?.removePrefix("app:").orEmpty()
                val cleanBody = if (targetApp.isNotEmpty()) rest.drop(1).dropLast(1).joinToString(" ").trim() else body
                Result.success(
                    AgentCommand(
                        index, CommandType.WRITE_CODE, trimmed,
                        mapOf("name" to fileName, "code" to cleanBody, "app" to targetApp)
                    )
                )
            }

            "create_file", "new_file", "touch" -> {
                val fileName = rest.firstOrNull().orEmpty()
                val content = rest.drop(1).joinToString(" ").trim()
                Result.success(AgentCommand(index, CommandType.CREATE_FILE, trimmed, mapOf("name" to fileName, "content" to content)))
            }

            "find_in_app", "search_in_app", "find" -> {
                val query = rest.joinToString(" ").trim()
                if (query.isEmpty()) Result.failure(IllegalArgumentException("find_in_app requires query"))
                else Result.success(AgentCommand(index, CommandType.FIND_IN_APP, trimmed, mapOf("query" to query)))
            }

            "point" -> {
                val nums = parseTwoNumbers(rest)
                val args = if (nums != null) {
                    mapOf("x" to nums.first.toString(), "y" to nums.second.toString(), "text" to rest.drop(2).joinToString(" "))
                } else {
                    mapOf("text" to rest.joinToString(" "))
                }
                Result.success(AgentCommand(index, CommandType.POINT, trimmed, args))
            }

            "back" -> Result.success(AgentCommand(index, CommandType.BACK, trimmed))
            "home" -> Result.success(AgentCommand(index, CommandType.HOME, trimmed))
            "recents" -> Result.success(AgentCommand(index, CommandType.RECENTS, trimmed))
            "notifications" -> Result.success(AgentCommand(index, CommandType.NOTIFICATIONS, trimmed))
            "quick_settings" -> Result.success(AgentCommand(index, CommandType.QUICK_SETTINGS, trimmed))
            "wait", "sleep" -> {
                val ms = rest.firstOrNull()?.toLongOrNull()?.coerceIn(50L, 10_000L) ?: 600L
                Result.success(AgentCommand(index, CommandType.WAIT, trimmed, mapOf("ms" to ms.toString())))
            }
            "say", "speak" -> Result.success(AgentCommand(index, CommandType.SAY, trimmed, mapOf("text" to rest.joinToString(" "))))
            "note" -> Result.success(AgentCommand(index, CommandType.NOTE, trimmed, mapOf("text" to rest.joinToString(" "))))
            "done", "finish" -> Result.success(AgentCommand(index, CommandType.DONE, trimmed, mapOf("text" to rest.joinToString(" "))))
            "pause" -> Result.success(AgentCommand(index, CommandType.PAUSE, trimmed))
            "resume" -> Result.success(AgentCommand(index, CommandType.RESUME, trimmed))
            "stop" -> Result.success(AgentCommand(index, CommandType.STOP, trimmed))
            else -> Result.failure(IllegalArgumentException("Unknown command verb '$verb'"))
        }
    }

    fun parseScript(text: String): List<Result<AgentCommand>> {
        val out = mutableListOf<Result<AgentCommand>>()
        var idx = 0
        for (line in text.lines()) {
            val res = parseLine(line, idx)
            res.fold(
                onSuccess = { cmd ->
                    if (cmd != null) {
                        out.add(Result.success(cmd))
                        idx++
                    }
                },
                onFailure = { err -> out.add(Result.failure(err)) }
            )
        }
        return out
    }

    private fun parseTwoNumbers(rest: List<String>): Pair<Int, Int>? {
        val x = rest.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 1000) ?: return null
        val y = rest.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 1000) ?: return null
        return x to y
    }

    private fun parseFourNumbers(rest: List<String>): List<Int>? {
        val nums = (0..3).map { rest.getOrNull(it)?.toIntOrNull()?.coerceIn(0, 1000) ?: return null }
        return nums
    }

    private fun tokenize(line: String): List<String> {
        val tokens = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuote = false
        var quoteChar = '"'
        var escaped = false
        for (ch in line) {
            when {
                escaped -> {
                    cur.append(
                        when (ch) {
                            'n' -> '\n'
                            't' -> '\t'
                            else -> ch
                        }
                    )
                    escaped = false
                }
                ch == '\\' -> escaped = true
                inQuote -> {
                    if (ch == quoteChar) inQuote = false else cur.append(ch)
                }
                ch == '"' || ch == '\'' -> {
                    inQuote = true
                    quoteChar = ch
                }
                ch.isWhitespace() -> {
                    if (cur.isNotEmpty()) {
                        tokens.add(cur.toString())
                        cur.clear()
                    }
                }
                else -> cur.append(ch)
            }
        }
        if (cur.isNotEmpty()) tokens.add(cur.toString())
        return tokens
    }
}
