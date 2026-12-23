package com.example.domain.commands

import com.example.core.model.AgentCommand
import com.example.core.model.CommandType
import com.example.core.model.ExecutionMode
import com.example.core.model.ParsedLine
import com.example.core.model.RejectedCommand

/**
 * Streaming line-based command parser ported from upstream Freefall
 * `src/freefall/commands.py` & `clients/brain/lines/src/commands.rs` (MIT License).
 *
 * Uses a 0-1000 normalized coordinate grid so plans remain independent of display resolution.
 */
object CommandParser {
    const val GRID = 1000
    const val MAX_WAIT_MS = 10_000L
    const val MAX_TYPE_CHARS = 2_000
    const val MAX_TEXT_CHARS = 500
    const val MAX_ELEMENT_ID = 100_000

    private val verbAliases: Map<String, String> = mapOf(
        "tap" to "click",
        "press_at" to "click",
        "hold" to "long_press",
        "longpress" to "long_press",
        "doubleclick" to "click",
        "double_click" to "click",
        "dblclick" to "click",
        "write" to "type",
        "enter_text" to "type",
        "input" to "type",
        "key" to "press",
        "hotkey" to "press",
        "keypress" to "press",
        "sleep" to "wait",
        "finish" to "done",
        "complete" to "done",
        "speak" to "say",
        "observe" to "inspect",
        "screenshot" to "inspect",
        "open_app" to "open",
        "launch" to "open",
        "navigate_back" to "back",
        "go_home" to "home",
        "ask_confirm" to "confirm",
        "make_file" to "create_file",
        "create_note" to "create_file",
        "create_document" to "create_file",
        "save_note" to "create_file",
        "find" to "find_in_app",
        "search_in_app" to "find_in_app",
        "find_media" to "find_in_app",
        "browse" to "open_url",
        "visit" to "open_url",
        "website" to "open_url",
        "investigate" to "research",
        "study" to "research",
        "save_image" to "download_image",
        "fetch_image" to "download_image",
        "camera" to "take_photo",
        "capture_photo" to "take_photo",
        "click_photo" to "take_photo",
        "photo" to "take_photo",
        "record_video" to "record",
        "record_audio" to "record",
        "sketch" to "draw",
        "paint" to "draw",
        "dictate" to "voice_note",
    )

    private val unsupportedDesktopVerbs = setOf(
        "exec", "shell", "bash", "sh", "cmd", "powershell", "applescript", "osascript",
        "rightclick", "right_click", "drag", "move", "hover", "mouse_move", "copy", "ink",
    )

    private val prefixRegex = Regex("""^\s*(?:[-*]|\d+[.)])\s+""")
    private val verbLineRegex = Regex("""^([a-zA-Z_][a-zA-Z0-9_]*)\s*(.*)$""")
    private val quotedArgRegex = Regex("""^"((?:\\.|[^"\\])*)"(?:\s|$)|^'((?:\\.|[^'\\])*)'(?:\s|$)""")
    private val numRegex = Regex("""-?\d+(?:\.\d+)?""")

    fun parseLine(
        rawLine: String,
        index: Int = 0,
        mode: ExecutionMode = ExecutionMode.DRY_RUN,
    ): ParsedLine? {
        var line = rawLine.trim()
        if (line.isEmpty() || line.startsWith("#") || line.startsWith("//") || line.startsWith("```")) {
            return null
        }
        line = prefixRegex.replaceFirst(line, "").trim()
        if (line.isEmpty()) return null

        val match = verbLineRegex.matchEntire(line)
            ?: return ParsedLine.Rejected(RejectedCommand(rawLine, "Could not parse command verb.", index))

        val rawVerb = match.groupValues[1].lowercase()
        val tail = match.groupValues[2].trim()
        if (rawVerb in unsupportedDesktopVerbs) {
            return ParsedLine.Rejected(
                RejectedCommand(
                    rawLine = rawLine,
                    reason = "Command '$rawVerb' is desktop-only or unsafe on Android and was rejected.",
                    index = index,
                )
            )
        }

        val canonicalVerb = verbAliases[rawVerb] ?: rawVerb
        val normalizedLine = if (tail.isEmpty()) canonicalVerb else "$canonicalVerb $tail"

        return when (canonicalVerb) {
            "click" -> parsePointCommand(CommandType.TAP, tail, normalizedLine, index, mode)
            "long_press" -> parsePointCommand(CommandType.LONG_PRESS, tail, normalizedLine, index, mode)
            "swipe" -> parseSwipe(tail, normalizedLine, index, mode)
            "scroll" -> parseScroll(tail, normalizedLine, index, mode)
            "type" -> parseStringCommand(CommandType.TYPE_TEXT, tail, normalizedLine, index, mode, MAX_TYPE_CHARS, allowEmpty = false)
            "say" -> parseStringCommand(CommandType.SAY, tail, normalizedLine, index, mode, MAX_TEXT_CHARS, allowEmpty = false)
            "done" -> parseStringCommand(CommandType.DONE, tail, normalizedLine, index, mode, MAX_TEXT_CHARS, allowEmpty = true)
            "note" -> parseStringCommand(CommandType.NOTE, tail, normalizedLine, index, mode, MAX_TEXT_CHARS, allowEmpty = false)
            "point" -> parseStringCommand(CommandType.POINT, tail, normalizedLine, index, mode, 200, allowEmpty = false)
            "open" -> parseStringCommand(CommandType.OPEN_APPLICATION, tail, normalizedLine, index, mode, 120, allowEmpty = false)
            "open_url" -> parseUrlCommand(tail, normalizedLine, index, mode)
            "create_file" -> parseCreateFileCommand(tail, normalizedLine, index, mode)
            "research" -> parseStringCommand(CommandType.RESEARCH, tail, normalizedLine, index, mode, 200, allowEmpty = false)
            "download_image" -> parseTargetCommand(CommandType.DOWNLOAD_IMAGE, tail, normalizedLine, index, mode, 300)
            "take_photo" -> valid(CommandType.CAPTURE_PHOTO, normalizedLine, mapOf("mode" to "photo"), index, mode, targetLabel = "Camera photo")
            "record" -> parseRecordCommand(rawVerb, tail, normalizedLine, index, mode)
            "draw" -> parseStringCommand(CommandType.DRAW_SKETCH, tail, normalizedLine, index, mode, 160, allowEmpty = false)
            "voice_note" -> parseStringCommand(CommandType.VOICE_NOTE, tail, normalizedLine, index, mode, MAX_TYPE_CHARS, allowEmpty = true)
            "find_in_app" -> parseFindInAppCommand(tail, normalizedLine, index, mode)
            "press" -> parseKeyCommand(tail, normalizedLine, index, mode)
            "confirm" -> parseStringCommand(CommandType.REQUEST_CONFIRMATION, tail, normalizedLine, index, mode, 240, allowEmpty = false)
            "wait" -> parseWait(tail, normalizedLine, index, mode)
            "inspect" -> valid(CommandType.OBSERVE_SCREEN, normalizedLine, emptyMap(), index, mode)
            "back" -> valid(CommandType.BACK, normalizedLine, emptyMap(), index, mode)
            "home" -> valid(CommandType.HOME, normalizedLine, emptyMap(), index, mode)
            "pause" -> valid(CommandType.PAUSE, normalizedLine, emptyMap(), index, mode)
            "resume" -> valid(CommandType.RESUME, normalizedLine, emptyMap(), index, mode)
            "stop" -> valid(CommandType.STOP, normalizedLine, emptyMap(), index, mode)
            "el_press" -> parseElementCommand(CommandType.ELEMENT_PRESS, tail, normalizedLine, index, mode, needsText = false)
            "el_focus" -> parseElementCommand(CommandType.ELEMENT_FOCUS, tail, normalizedLine, index, mode, needsText = false)
            "el_type" -> parseElementCommand(CommandType.ELEMENT_TYPE, tail, normalizedLine, index, mode, needsText = true)
            else -> ParsedLine.Rejected(
                RejectedCommand(rawLine, "Unknown or unsupported command verb '$rawVerb'.", index)
            )
        }
    }

    private fun parsePointCommand(
        type: CommandType,
        tail: String,
        raw: String,
        index: Int,
        mode: ExecutionMode,
    ): ParsedLine {
        val nums = numRegex.findAll(tail).mapNotNull { it.value.toDoubleOrNull() }.toList()
        if (nums.size < 2) {
            return ParsedLine.Rejected(RejectedCommand(raw, "${type.verb} requires x and y coordinates (0-1000).", index))
        }
        val x = nums[0].toInt()
        val y = nums[1].toInt()
        if (x !in 0..GRID || y !in 0..GRID) {
            return ParsedLine.Rejected(RejectedCommand(raw, "Coordinates ($x, $y) are outside the 0-$GRID normalized grid.", index))
        }
        return valid(type, raw, mapOf("x" to x.toString(), "y" to y.toString()), index, mode)
    }

    private fun parseSwipe(tail: String, raw: String, index: Int, mode: ExecutionMode): ParsedLine {
        val nums = numRegex.findAll(tail).mapNotNull { it.value.toDoubleOrNull()?.toInt() }.toList()
        if (nums.size < 4) {
            return ParsedLine.Rejected(RejectedCommand(raw, "swipe requires x1 y1 x2 y2 (0-1000).", index))
        }
        val coords = nums.take(4)
        if (coords.any { it !in 0..GRID }) {
            return ParsedLine.Rejected(RejectedCommand(raw, "Swipe coordinates must be within 0-$GRID.", index))
        }
        val duration = nums.getOrNull(4)?.coerceIn(100, 2000) ?: 350
        return valid(
            CommandType.SWIPE,
            raw,
            mapOf(
                "x1" to coords[0].toString(),
                "y1" to coords[1].toString(),
                "x2" to coords[2].toString(),
                "y2" to coords[3].toString(),
                "duration_ms" to duration.toString(),
            ),
            index,
            mode,
        )
    }

    private fun parseScroll(tail: String, raw: String, index: Int, mode: ExecutionMode): ParsedLine {
        val lower = tail.lowercase()
        val direction = when {
            lower.contains("up") -> "up"
            lower.contains("left") -> "left"
            lower.contains("right") -> "right"
            else -> "down"
        }
        val amount = numRegex.find(lower)?.value?.toDoubleOrNull()?.toInt()?.coerceIn(1, 10) ?: 1
        return valid(
            CommandType.SCROLL,
            raw,
            mapOf("direction" to direction, "amount" to amount.toString()),
            index,
            mode,
        )
    }

    private fun parseWait(tail: String, raw: String, index: Int, mode: ExecutionMode): ParsedLine {
        val ms = numRegex.find(tail)?.value?.toDoubleOrNull()?.toLong()
            ?: return ParsedLine.Rejected(RejectedCommand(raw, "wait requires duration in milliseconds.", index))
        if (ms <= 0L) {
            return ParsedLine.Rejected(RejectedCommand(raw, "wait duration must be positive.", index))
        }
        val bounded = ms.coerceAtMost(MAX_WAIT_MS)
        return valid(CommandType.WAIT, raw, mapOf("ms" to bounded.toString()), index, mode)
    }

    private fun parseKeyCommand(tail: String, raw: String, index: Int, mode: ExecutionMode): ParsedLine {
        val key = unquote(tail).lowercase()
        val allowedKeys = setOf("enter", "back", "home", "recents", "notifications", "quick_settings", "delete", "backspace", "search", "tab", "escape")
        if (key !in allowedKeys) {
            return ParsedLine.Rejected(
                RejectedCommand(raw, "Unsupported key '$key'. Allowed keys: ${allowedKeys.joinToString()}", index)
            )
        }
        return valid(CommandType.PRESS_KEY, raw, mapOf("key" to key), index, mode)
    }

    private fun parseElementCommand(
        type: CommandType,
        tail: String,
        raw: String,
        index: Int,
        mode: ExecutionMode,
        needsText: Boolean,
    ): ParsedLine {
        val idMatch = Regex("""^#?(\d+)\s*(.*)$""").matchEntire(tail)
            ?: return ParsedLine.Rejected(RejectedCommand(raw, "${type.verb} requires an element ID.", index))
        val id = idMatch.groupValues[1].toIntOrNull()
        if (id == null || id < 0 || id > MAX_ELEMENT_ID) {
            return ParsedLine.Rejected(RejectedCommand(raw, "Element ID out of valid bounds.", index))
        }
        val rest = idMatch.groupValues[2].trim()
        if (needsText) {
            val text = unquote(rest)
            if (text.isEmpty() || text.length > MAX_TYPE_CHARS) {
                return ParsedLine.Rejected(RejectedCommand(raw, "el_type requires text between 1 and $MAX_TYPE_CHARS chars.", index))
            }
            return valid(type, raw, mapOf("element_id" to id.toString(), "text" to text), index, mode)
        }
        return valid(type, raw, mapOf("element_id" to id.toString()), index, mode)
    }

    private fun parseStringCommand(
        type: CommandType,
        tail: String,
        raw: String,
        index: Int,
        mode: ExecutionMode,
        maxChars: Int,
        allowEmpty: Boolean,
    ): ParsedLine {
        val text = unquote(tail)
        if (!allowEmpty && text.isBlank()) {
            return ParsedLine.Rejected(RejectedCommand(raw, "${type.verb} requires a non-empty argument.", index))
        }
        if (text.length > maxChars) {
            return ParsedLine.Rejected(RejectedCommand(raw, "${type.verb} exceeds max length ($maxChars chars).", index))
        }
        val key = if (type == CommandType.OPEN_APPLICATION) "app" else "text"
        return valid(type, raw, mapOf(key to text), index, mode, targetLabel = if (type == CommandType.OPEN_APPLICATION) text else null)
    }

    private fun parseCreateFileCommand(tail: String, raw: String, index: Int, mode: ExecutionMode): ParsedLine {
        val cleanTail = tail.trim()
        val (name, content) = when {
            cleanTail.contains('|') -> {
                val left = unquote(cleanTail.substringBefore('|'))
                val right = unquote(cleanTail.substringAfter('|'))
                left to right
            }
            else -> {
                val firstQuote = quotedArgRegex.find(cleanTail)
                if (firstQuote != null) {
                    val fileName = unescape(firstQuote.groupValues[1].ifEmpty { firstQuote.groupValues[2] })
                    val rest = cleanTail.substring(firstQuote.range.last + 1).trim()
                    fileName to unquote(rest)
                } else {
                    unquote(cleanTail) to ""
                }
            }
        }
        val finalName = name.take(80)
        val finalContent = content.take(MAX_TYPE_CHARS)
        return valid(
            CommandType.CREATE_FILE,
            raw,
            mapOf("name" to finalName, "content" to finalContent),
            index,
            mode,
            targetLabel = finalName.ifBlank { "New note" },
        )
    }

    private fun parseFindInAppCommand(tail: String, raw: String, index: Int, mode: ExecutionMode): ParsedLine {
        val query = unquote(tail)
        if (query.isBlank()) {
            return ParsedLine.Rejected(RejectedCommand(raw, "find_in_app requires a search query.", index))
        }
        return valid(
            CommandType.FIND_IN_APP,
            raw,
            mapOf("query" to query.take(160)),
            index,
            mode,
            targetLabel = query.take(40),
        )
    }

    private fun parseUrlCommand(tail: String, raw: String, index: Int, mode: ExecutionMode): ParsedLine {
        val url = unquote(tail)
        if (url.isBlank()) {
            return ParsedLine.Rejected(RejectedCommand(raw, "open_url requires a website URL or domain.", index))
        }
        return valid(
            CommandType.OPEN_URL,
            raw,
            mapOf("url" to url.take(300)),
            index,
            mode,
            targetLabel = url.take(40),
        )
    }

    private fun parseTargetCommand(
        type: CommandType,
        tail: String,
        raw: String,
        index: Int,
        mode: ExecutionMode,
        maxChars: Int,
    ): ParsedLine {
        val target = unquote(tail)
        if (target.isBlank()) {
            return ParsedLine.Rejected(RejectedCommand(raw, "${type.verb} requires a topic or URL.", index))
        }
        return valid(
            type,
            raw,
            mapOf("target" to target.take(maxChars)),
            index,
            mode,
            targetLabel = target.take(40),
        )
    }

    private fun parseRecordCommand(rawVerb: String, tail: String, raw: String, index: Int, mode: ExecutionMode): ParsedLine {
        val combined = "${rawVerb.lowercase()} ${unquote(tail).lowercase()}"
        val mediaKind = when {
            combined.contains("audio") || combined.contains("sound") || combined.contains("voice") || combined.contains("mic") -> "audio"
            else -> "video"
        }
        return valid(
            CommandType.RECORD_MEDIA,
            raw,
            mapOf("kind" to mediaKind),
            index,
            mode,
            targetLabel = if (mediaKind == "audio") "Record audio" else "Record video",
        )
    }

    private fun unquote(raw: String): String {
        val trimmed = raw.trim()
        val match = quotedArgRegex.find(trimmed)
        return when {
            match != null && match.groupValues[1].isNotEmpty() -> unescape(match.groupValues[1])
            match != null && match.groupValues[2].isNotEmpty() -> unescape(match.groupValues[2])
            trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"") ->
                unescape(trimmed.substring(1, trimmed.length - 1))
            trimmed.length >= 2 && trimmed.startsWith("'") && trimmed.endsWith("'") ->
                unescape(trimmed.substring(1, trimmed.length - 1))
            else -> trimmed
        }
    }

    private fun unescape(value: String): String =
        value.replace("\\\"", "\"").replace("\\'", "'").replace("\\n", "\n").replace("\\\\", "\\")

    private fun valid(
        type: CommandType,
        raw: String,
        args: Map<String, String>,
        index: Int,
        mode: ExecutionMode,
        targetLabel: String? = null,
    ): ParsedLine.Valid = ParsedLine.Valid(
        AgentCommand(
            type = type,
            rawLine = raw,
            args = args,
            index = index,
            executionMode = mode,
            targetLabel = targetLabel,
        )
    )

    /**
     * Stateful streaming line parser yielding complete commands immediately as newline tokens arrive.
     */
    class LineParser(private val mode: ExecutionMode = ExecutionMode.DRY_RUN) {
        private val buffer = StringBuilder()
        private var nextIndex = 0

        fun feed(delta: String): List<ParsedLine> {
            buffer.append(delta)
            val results = mutableListOf<ParsedLine>()
            while (true) {
                val nl = buffer.indexOf('\n')
                if (nl < 0) break
                val line = buffer.substring(0, nl)
                buffer.delete(0, nl + 1)
                parseLine(line, nextIndex, mode)?.let {
                    results.add(it)
                    nextIndex++
                }
            }
            return results
        }

        fun flush(): List<ParsedLine> {
            if (buffer.isEmpty()) return emptyList()
            val tail = buffer.toString()
            buffer.clear()
            val parsed = parseLine(tail, nextIndex, mode) ?: return emptyList()
            nextIndex++
            return listOf(parsed)
        }
    }
}
