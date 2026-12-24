package io.github.hackoilll000.trbflow.domain.decision

import io.github.hackoilll000.trbflow.core.model.AgentCommand
import io.github.hackoilll000.trbflow.core.model.CommandType
import io.github.hackoilll000.trbflow.core.model.ScreenObservation
import io.github.hackoilll000.trbflow.domain.commands.CommandParser
import io.github.hackoilll000.trbflow.domain.commands.OfflineCodeGenerator

data class DecisionPlan(
    val commands: List<AgentCommand>,
    val isOfflineHeuristic: Boolean,
    val note: String,
)

object DecisionEngine {

    fun buildOfflineFallbackPlan(goal: String, observation: ScreenObservation): DecisionPlan {
        val raw = goal.trim()
        if (raw.isEmpty()) return DecisionPlan(emptyList(), true, "Empty command")

        // Support true multi-step / multitasking prompts ("open settings and open chrome then research kotlin")
        val segments = splitMultitaskingClauses(raw)
        if (segments.size > 1) {
            val combined = mutableListOf<AgentCommand>()
            var nextIdx = 0
            segments.forEachIndexed { segPos, clause ->
                val subPlan = buildSingleClausePlan(clause, observation)
                val nonDone = subPlan.commands.filter { it.type != CommandType.DONE }
                nonDone.forEach { cmd ->
                    combined.add(cmd.copy(index = nextIdx++))
                }
                if (segPos < segments.lastIndex && nonDone.isNotEmpty()) {
                    combined.add(AgentCommand(nextIdx++, CommandType.WAIT, "wait 900", mapOf("ms" to "900")))
                }
            }
            combined.add(
                AgentCommand(
                    index = nextIdx,
                    type = CommandType.DONE,
                    rawLine = "done \"Completed ${segments.size} multitasking actions\"",
                    args = mapOf("text" to "Completed ${segments.size} queued tasks"),
                )
            )
            return DecisionPlan(combined, true, "Multitasking plan (${segments.size} tasks)")
        }

        return buildSingleClausePlan(raw, observation)
    }

    private fun splitMultitaskingClauses(raw: String): List<String> {
        val explicitParts = raw.split(Regex("""\s*(?:;|->|\bthen\b|\bphir\b|\band\s+then\b|,\s*and\s+|,\s*|\bउसके\s+बाद\b|\bऔर\b)\s*""", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val andVerbRegex = Regex(
            """^(.+?)\s+\band\b\s+((?:open|launch|khol|kholo|start|create|make|write|likh|research|draw|move\s+cursor|test\s+cursor|go\s+home|go\s+back|scroll|download)\b.+)$""",
            RegexOption.IGNORE_CASE,
        )
        val expanded = mutableListOf<String>()
        for (part in explicitParts) {
            var remaining = part
            while (true) {
                val match = andVerbRegex.find(remaining) ?: break
                expanded.add(match.groupValues[1].trim())
                remaining = match.groupValues[2].trim()
            }
            if (remaining.isNotEmpty()) {
                expanded.add(remaining)
            }
        }
        return expanded
    }

    private fun buildSingleClausePlan(raw: String, observation: ScreenObservation): DecisionPlan {
        val g = raw.lowercase()
        val cmds = mutableListOf<AgentCommand>()
        var idx = 0

        fun add(type: CommandType, rawLine: String, args: Map<String, String> = emptyMap()) {
            cmds.add(AgentCommand(idx++, type, rawLine, args))
        }

        // 0. Live screen cursor movement / sweep command
        if ((g.contains("cursor") && (g.contains("move") || g.contains("test") || g.contains("ghuma") || g.contains("chala") || g.contains("show") || g.contains("sweep"))) ||
            g == "move cursor" || g == "cursor test"
        ) {
            add(CommandType.POINT, "point 200 280 \"Cursor Top-Left\"", mapOf("x" to "200", "y" to "280", "label" to "Top-Left"))
            add(CommandType.WAIT, "wait 380", mapOf("ms" to "380"))
            add(CommandType.POINT, "point 800 280 \"Cursor Top-Right\"", mapOf("x" to "800", "y" to "280", "label" to "Top-Right"))
            add(CommandType.WAIT, "wait 380", mapOf("ms" to "380"))
            add(CommandType.POINT, "point 500 520 \"Cursor Center\"", mapOf("x" to "500", "y" to "520", "label" to "Center"))
            add(CommandType.WAIT, "wait 380", mapOf("ms" to "380"))
            add(CommandType.POINT, "point 780 780 \"Cursor Bottom-Right\"", mapOf("x" to "780", "y" to "780", "label" to "Bottom-Right"))
            add(CommandType.DONE, "done \"3D Cursor moved across screen\"", mapOf("text" to "3D Cursor sweep completed"))
            return DecisionPlan(cmds, true, "3D Screen Cursor sweep plan")
        }

        val isExplicitResearchOrSearch = g.startsWith("research") ||
            g.contains("research about ") ||
            g.contains("research on ") ||
            g.startsWith("deep search") ||
            g.startsWith("search ") ||
            g.startsWith("find ") ||
            g.startsWith("dhund") ||
            Regex("""(?:open|launch|khol|kholo|start)\s+.+\s+(?:search|find|dhund|dhoond|khoj)\b""").containsMatchIn(g)

        val wantsCode = !isExplicitResearchOrSearch && (
            g.contains("code") || g.contains("coding") || g.contains("kod") ||
                g.contains("python") || g.contains("kotlin") || g.contains("html") ||
                g.contains("webpage") || g.contains("web page") || g.contains("javascript") ||
                g.contains("script") || g.contains("program") || g.contains("calculator") ||
                (g.contains("likh") && (g.contains("file") || g.contains("zarchiver") || g.contains("explorer")))
            )

        val wantsZArchiverOrExplorer = g.contains("zarchiver") || g.contains("z archiver") ||
            g.contains("archiver") || g.contains("file explorer") || g.contains("file manager") ||
            g.contains("files app") || g.contains("my files") || g.contains("explorer")

        // 1. Code writing + ZArchiver / File Explorer flow
        if (wantsCode || (wantsZArchiverOrExplorer && (g.contains("create") || g.contains("bana") || g.contains("likh") || g.contains("write") || g.contains("file")))) {
            val spec = OfflineCodeGenerator.generateForGoal(raw)
            val explorerHint = when {
                g.contains("zarchiver") || g.contains("z archiver") || g.contains("archiver") -> "ZArchiver"
                g.contains("file explorer") || g.contains("file manager") || g.contains("files") || g.contains("explorer") -> "Files"
                else -> "ZArchiver"
            }
            add(
                CommandType.WRITE_CODE,
                "write_code \"${spec.fileName}\" app:$explorerHint",
                mapOf(
                    "name" to spec.fileName,
                    "code" to spec.code,
                    "language" to spec.language,
                    "app" to explorerHint,
                    "goal" to raw,
                ),
            )
            add(CommandType.DONE, "done \"Created ${spec.fileName} (${spec.language}) and opened $explorerHint.\"", mapOf("text" to "Created ${spec.fileName} and automated $explorerHint."))
            return DecisionPlan(cmds, true, "Offline code + file explorer plan")
        }

        // 2. App + search pattern: "open youtube and search lofi", "open chrome and search weather", "open gallery and find dog"
        val openAndFindMatch = Regex(
            """(?:open|launch|khol|kholo|start)\s+([a-zA-Z0-9 ._-]{2,28}?)\s+(?:and|aur|then|phir|ke|pe|me|to)\s+(?:find|search|dhund|dhoond|look\s+for|khoj|play)\s+(?:an?\s+image\s+(?:of|about)\s+|images?\s+(?:of|about)\s+|for\s+|about\s+)?(.+)""",
            RegexOption.IGNORE_CASE,
        ).find(raw)
        if (openAndFindMatch != null) {
            val appName = openAndFindMatch.groupValues[1].trim()
            val query = cleanSearchQuery(openAndFindMatch.groupValues[2].trim())
            val encodedQuery = java.net.URLEncoder.encode(query, "UTF-8")
            when {
                appName.contains("youtube", ignoreCase = true) || appName.equals("yt", ignoreCase = true) -> {
                    val ytUrl = "https://www.youtube.com/results?search_query=$encodedQuery"
                    add(CommandType.OPEN_URL, "open_url \"$ytUrl\"", mapOf("url" to ytUrl))
                    add(CommandType.DONE, "done \"Searched '$query' on YouTube\"", mapOf("text" to "Opened YouTube search for \"$query\""))
                    return DecisionPlan(cmds, true, "YouTube direct search plan")
                }
                appName.contains("chrome", ignoreCase = true) || appName.contains("google", ignoreCase = true) || appName.contains("browser", ignoreCase = true) -> {
                    val googleUrl = "https://www.google.com/search?q=$encodedQuery"
                    add(CommandType.OPEN_URL, "open_url \"$googleUrl\"", mapOf("url" to googleUrl))
                    add(CommandType.DONE, "done \"Searched '$query' in Chrome/Browser\"", mapOf("text" to "Opened Google search for \"$query\""))
                    return DecisionPlan(cmds, true, "Chrome/Web search plan")
                }
                else -> {
                    add(CommandType.OPEN_APPLICATION, "open_app \"$appName\"", mapOf("app" to appName))
                    add(CommandType.WAIT, "wait 1200", mapOf("ms" to "1200"))
                    add(CommandType.FIND_IN_APP, "find_in_app \"$query\"", mapOf("query" to query, "app" to appName))
                    add(CommandType.DONE, "done \"Searched $query in $appName\"", mapOf("text" to "Opened $appName and searched \"$query\"."))
                    return DecisionPlan(cmds, true, "Offline multi-step app + search plan")
                }
            }
        }

        // 3. Create file / document / note (works with OR without "named")
        if ((g.contains("create") || g.contains("make") || g.contains("new") || g.contains("banao") || g.contains("likh")) &&
            (g.contains("file") || g.contains("document") || g.contains("note") || g.contains("txt"))
        ) {
            val explicitExtMatch = Regex("""\b([a-zA-Z0-9_.-]+\.(?:txt|md|json|csv|log|py|kt|html|js))\b""", RegexOption.IGNORE_CASE).find(raw)
            val nameMatch = Regex("""(?:named|called|name|naam)\s+([a-zA-Z0-9_.-]+)""", RegexOption.IGNORE_CASE).find(raw)
            val contentMatch = Regex("""(?:with\s+content|content|with|about|saying|likho|likh)\s+(.+)""", RegexOption.IGNORE_CASE).find(raw)
            val fileName = explicitExtMatch?.groupValues?.getOrNull(1)?.trim()
                ?: nameMatch?.groupValues?.getOrNull(1)?.trim()
                ?: ""
            val content = contentMatch?.groupValues?.getOrNull(1)?.trim().orEmpty().ifBlank { raw }
            add(CommandType.CREATE_FILE, "create_file \"$fileName\" \"$content\"", mapOf("name" to fileName, "content" to content))
            add(CommandType.DONE, "done \"Created file\"", mapOf("text" to "Created ${fileName.ifBlank { "document" }} in Documents/TRB Flow/"))
            return DecisionPlan(cmds, true, "Offline file creation plan")
        }

        // 4. Online research
        if (g.startsWith("research") || g.contains("research about ") || g.contains("research on ") || g.contains("deep search")) {
            val topic = raw.replace(Regex("""^(?:research(?:\s+about|\s+on)?|deep\s+search)\s*""", RegexOption.IGNORE_CASE), "").trim()
                .ifBlank { "TRB Flow" }
            add(CommandType.RESEARCH, "research \"$topic\"", mapOf("text" to topic))
            add(CommandType.DONE, "done \"Research complete\"", mapOf("text" to "Saved research for $topic"))
            return DecisionPlan(cmds, true, "Research plan")
        }

        // 5. Image download
        if (g.contains("download image") || g.contains("download photo") || g.contains("save image") || g.contains("photo download")) {
            val target = raw.replace(Regex(""".*(?:image|photo)\s*(?:of|about)?\s*""", RegexOption.IGNORE_CASE), "").trim()
            add(CommandType.DOWNLOAD_IMAGE, "download_image \"$target\"", mapOf("target" to target))
            add(CommandType.DONE, "done \"Downloaded image\"", mapOf("text" to "Saved image to Pictures/TRB Flow/"))
            return DecisionPlan(cmds, true, "Offline image download plan")
        }

        // 6. Camera / Record / Draw / Voice note
        if (g.contains("click photo") || g.contains("take photo") || g.contains("take a picture") || g.contains("camera") || g.contains("photo khich")) {
            add(CommandType.CAPTURE_PHOTO, "capture_photo")
            add(CommandType.DONE, "done \"Camera triggered\"", mapOf("text" to "Camera ready"))
            return DecisionPlan(cmds, true, "Camera capture plan")
        }
        if (g.contains("record audio") || g.contains("voice record") || g.contains("record video") || g.contains("recording")) {
            val kind = if (g.contains("audio") || g.contains("voice")) "audio" else "video"
            add(CommandType.RECORD_MEDIA, "record_media $kind", mapOf("kind" to kind))
            add(CommandType.DONE, "done \"Recording started\"", mapOf("text" to "Started $kind recorder"))
            return DecisionPlan(cmds, true, "Media record plan")
        }
        if (g.startsWith("draw ") || g.contains("sketch ") || g.contains("paint ")) {
            val subj = raw.replace(Regex("""^(?:draw|sketch|paint)\s+(?:a\s+|an\s+)?""", RegexOption.IGNORE_CASE), "").trim()
            add(CommandType.DRAW_SKETCH, "draw_sketch \"$subj\"", mapOf("text" to subj))
            add(CommandType.DONE, "done \"Sketch saved\"", mapOf("text" to "Drew $subj"))
            return DecisionPlan(cmds, true, "Canvas drawing plan")
        }

        // 7. Type text on screen / website
        if (g.startsWith("type ") || g.startsWith("write ") || g.startsWith("likho ") || g.startsWith("likh ")) {
            val txt = raw.replace(Regex("""^(?:type|write|likho|likh)\s+""", RegexOption.IGNORE_CASE), "").trim()
            add(CommandType.TYPE_TEXT, "type_text \"$txt\"", mapOf("text" to txt))
            add(CommandType.DONE, "done \"Typed text\"", mapOf("text" to "Typed \"$txt\""))
            return DecisionPlan(cmds, true, "Live typing plan")
        }

        // 8. Open URL / Website
        val urlMatch = Regex("""(https?://\S+|\b[a-z0-9-]+\.(?:com|org|net|io|dev|in|ai|co)\b\S*)""", RegexOption.IGNORE_CASE).find(raw)
        if (urlMatch != null || g.startsWith("open website ") || g.startsWith("browse ")) {
            val url = urlMatch?.groupValues?.getOrNull(1) ?: raw.substringAfter(" ").trim()
            add(CommandType.OPEN_URL, "open_url \"$url\"", mapOf("url" to url))
            add(CommandType.DONE, "done \"Opened website\"", mapOf("text" to "Opened $url"))
            return DecisionPlan(cmds, true, "Website open plan")
        }

        // 9. Search directly on Google/YouTube or inside active app
        if (g.startsWith("search ") || g.startsWith("find ") || g.startsWith("dhund") || g.contains("search on google") || g.contains("search on youtube")) {
            val onYouTube = g.contains("youtube")
            val query = cleanSearchQuery(
                raw.replace(Regex("""^(?:search|find|dhundho|dhund)\s+(?:for\s+)?""", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("""\s+on\s+(?:google|youtube|chrome)$""", RegexOption.IGNORE_CASE), "")
            )
            val encoded = java.net.URLEncoder.encode(query, "UTF-8")
            when {
                onYouTube -> {
                    val ytUrl = "https://www.youtube.com/results?search_query=$encoded"
                    add(CommandType.OPEN_URL, "open_url \"$ytUrl\"", mapOf("url" to ytUrl))
                }
                observation.activePackage.isNotBlank() && !observation.activePackage.contains("trbflow") -> {
                    add(CommandType.FIND_IN_APP, "find_in_app \"$query\"", mapOf("query" to query))
                }
                else -> {
                    add(CommandType.OPEN_URL, "open_url \"https://www.google.com/search?q=$encoded\"", mapOf("url" to "https://www.google.com/search?q=$encoded"))
                }
            }
            add(CommandType.DONE, "done \"Searched $query\"", mapOf("text" to "Searched \"$query\""))
            return DecisionPlan(cmds, true, "Search plan")
        }

        // 10. Open app (single or fuzzy e.g. "open chorme", "zarchiver kholo", "open settings", "youtube kholo")
        val openSingle = Regex("""(?:open|launch|start|kholo|khol)\s+(.+)""", RegexOption.IGNORE_CASE).find(raw)
        val hindiSuffixOpen = Regex("""^(.+?)\s+(?:kholo|khol|open\s+karo|chalu\s+karo)$""", RegexOption.IGNORE_CASE).find(raw)
        val appTarget = (openSingle?.groupValues?.getOrNull(1) ?: hindiSuffixOpen?.groupValues?.getOrNull(1))?.trim()
        if (!appTarget.isNullOrBlank()) {
            add(CommandType.OPEN_APPLICATION, "open_app \"$appTarget\"", mapOf("app" to appTarget))
            add(CommandType.DONE, "done \"Opened $appTarget\"", mapOf("text" to "Opened $appTarget"))
            return DecisionPlan(cmds, true, "Open app plan")
        }

        // 11. System navigation verbs
        when {
            g == "back" || g == "go back" || g == "piche" -> add(CommandType.BACK, "back")
            g == "home" || g == "go home" -> add(CommandType.HOME, "home")
            g == "settings" -> {
                add(CommandType.OPEN_APPLICATION, "open_app \"settings\"", mapOf("app" to "settings"))
            }
            g.contains("scroll up") || g.contains("upar") -> add(CommandType.SCROLL, "scroll up", mapOf("direction" to "up"))
            g.contains("scroll") || g.contains("niche") -> add(CommandType.SCROLL, "scroll down", mapOf("direction" to "down"))
            g.contains("recent") -> add(CommandType.RECENTS, "recents")
            g.contains("notification") -> add(CommandType.NOTIFICATIONS, "notifications")
            g.contains("quick setting") -> add(CommandType.QUICK_SETTINGS, "quick_settings")
            else -> {
                if (raw.split(Regex("""\s+""")).size <= 3 && observation.nodes.any { it.label.contains(raw, ignoreCase = true) }) {
                    val match = observation.nodes.first { it.label.contains(raw, ignoreCase = true) }
                    add(CommandType.TAP, "tap ${match.normCenterX} ${match.normCenterY} \"${match.label}\"", mapOf("x" to match.normCenterX.toString(), "y" to match.normCenterY.toString(), "label" to match.label))
                } else {
                    add(CommandType.VOICE_NOTE, "voice_note \"$raw\"", mapOf("text" to raw))
                }
            }
        }
        add(CommandType.DONE, "done \"Executed\"", mapOf("text" to "Completed: $raw"))
        return DecisionPlan(cmds, true, "Offline heuristic fallback plan")
    }

    fun buildAgentSystemPrompt(observation: ScreenObservation): String = buildString {
        appendLine("You are TRB Flow, an on-device Android mobile automation assistant.")
        appendLine("Reply ONLY with one line-command per line. Never output explanations or markdown.")
        appendLine("Available verbs:")
        appendLine("- open_app \"<app name>\"")
        appendLine("- open_url \"<https url>\"")
        appendLine("- write_code \"<filename>\" \"<code or app:ZArchiver>\"")
        appendLine("- create_file \"<filename>\" \"<content>\"")
        appendLine("- find_in_app \"<query>\"")
        appendLine("- type_text \"<text>\"")
        appendLine("- tap <x 0..1000> <y 0..1000>")
        appendLine("- scroll <up|down|left|right>")
        appendLine("- draw_sketch \"<subject>\"")
        appendLine("- research \"<topic>\"")
        appendLine("- download_image \"<query or url>\"")
        appendLine("- capture_photo / record_media <audio|video> / back / home / done \"<summary>\"")
        appendLine("Current screen package: ${observation.activePackage.ifBlank { "unknown" }}")
        if (observation.nodes.isNotEmpty()) {
            appendLine("Visible UI nodes:")
            observation.nodes.take(18).forEach { n ->
                appendLine("  [${n.id}] (${n.normCenterX},${n.normCenterY}) clickable=${n.isClickable} editable=${n.isEditable} \"${n.label.take(40)}\"")
            }
        }
    }

    fun parseOrFallback(modelOutput: String, goal: String, observation: ScreenObservation): DecisionPlan {
        val parsed = CommandParser.parseScript(modelOutput)
            .mapNotNull { it.getOrNull() }
            .filterNot { it.type == CommandType.SAY || it.type == CommandType.NOTE }

        if (parsed.isNotEmpty()) {
            return DecisionPlan(parsed, isOfflineHeuristic = false, note = "AI planned ${parsed.size} step(s)")
        }

        // If the local/cloud LLM wrote a code block instead of command lines, convert it into write_code!
        val extractedCode = OfflineCodeGenerator.extractCodeBlock(modelOutput)
        if (!extractedCode.isNullOrBlank()) {
            val spec = OfflineCodeGenerator.generateForGoal(goal, modelOutput)
            val appHint = if (goal.contains("file explorer", ignoreCase = true)) "Files" else "ZArchiver"
            return DecisionPlan(
                commands = listOf(
                    AgentCommand(0, CommandType.WRITE_CODE, "write_code \"${spec.fileName}\"", mapOf("name" to spec.fileName, "code" to extractedCode, "language" to spec.language, "app" to appHint, "goal" to goal)),
                    AgentCommand(1, CommandType.DONE, "done \"Generated & typed ${spec.fileName}\"", mapOf("text" to "Created ${spec.fileName}")),
                ),
                isOfflineHeuristic = false,
                note = "Extracted AI-generated code and scheduled file + editor automation",
            )
        }

        return buildOfflineFallbackPlan(goal, observation)
    }

    private fun cleanSearchQuery(raw: String): String {
        return raw.trim()
            .replace(Regex("""^(?:an?\s+image\s+(?:of|about)\s+|images?\s+(?:of|about)\s+|photos?\s+(?:of|about)\s+|pictures?\s+(?:of|about)\s+|for\s+|about\s+)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""^(?:a|an|the)\s+""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+(?:image|photo|picture)$""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { raw.trim() }
    }
}
