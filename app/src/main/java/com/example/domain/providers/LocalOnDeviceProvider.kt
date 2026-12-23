package com.example.domain.providers

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Real on-device AIProvider backed by LocalGgufRuntime (llama.cpp).
 * Requires zero API keys and zero internet connection once a GGUF model is installed.
 */
class LocalOnDeviceProvider(
    override val descriptor: ProviderDescriptor,
    private val runtime: LocalGgufRuntime,
    private val ensureModelLoaded: (suspend () -> Result<String>)? = null,
) : AIProvider {

    override suspend fun generatePlan(request: AgentRequest): Flow<AgentChunk> {
        // Auto-load the saved/installed offline model if nothing is loaded yet.
        if (runtime.state.value.loadedModelId == null && ensureModelLoaded != null) {
            val loadRes = ensureModelLoaded.invoke()
            if (loadRes.isFailure) {
                throw loadRes.exceptionOrNull()
                    ?: IllegalStateException("No offline model installed. Open Models to download one.")
            }
        }

        val actionRequest = isActionRequest(request.prompt) ||
            (request.observation != null && request.observation.nodes.isNotEmpty() && request.prompt.contains("screen", ignoreCase = true))
        val systemPrompt = if (actionRequest) {
            buildString {
                appendLine("You control an Android phone with a live cursor. Reply with ONLY valid command lines, NO chat explanation:")
                appendLine("open \"App\" | open_url \"url\" | find_in_app \"query\" | create_file \"name.txt\" \"text\" | research \"topic\" | download_image \"topic\" | take_photo | record video|audio | draw \"subject\" | voice_note \"text\" | el_press ID | el_type ID \"text\" | click X Y | scroll down|up|left|right 1 | press enter|search|back|home|recents|notifications|quick_settings | back | home | type \"text\" | done \"short status\"")
                appendLine("Rules: Use exact element #ID from the screen list whenever visible. X,Y are 0..1000. Never touch password fields or output shell commands.")
                appendLine("Examples:")
                appendLine("User: open youtube -> open \"YouTube\"")
                appendLine("User: create a note file ideas -> create_file \"ideas.txt\" \"ideas\"")
                appendLine("User: open gallery and find dog -> open \"Gallery\"\nfind_in_app \"dog\"")
                appendLine("User: research mars -> research \"mars\"")
                appendLine("User: download image of sunset -> download_image \"sunset\"")
                appendLine("User: draw a star -> draw \"star\"")
                appendLine("User: tap bluetooth -> el_press 4")
                appendLine("Keep done summary short in ${request.responseLanguage}.")
            }.trim()
        } else {
            "You are TRB Flow, a helpful, concise offline Android assistant. Answer the user's question directly and clearly in the same language they used (English, Hindi, or Bengali). Keep it brief and accurate."
        }

        val userPrompt = if (actionRequest) {
            FreefallPromptBuilder.buildUserPrompt(request)
        } else {
            request.prompt.trim()
        }

        val targetMaxTokens = if (actionRequest) {
            request.maxTokens.coerceIn(96, 192)
        } else {
            request.maxTokens.coerceIn(160, 384)
        }

        return runtime.streamCompletion(
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            maxTokens = targetMaxTokens,
            temperature = if (actionRequest) 0.1 else 0.45,
        ).map { token -> AgentChunk(textDelta = token) }
    }

    companion object {
        private val actionKeywords = listOf(
            "open ", "opne ", "opn ", "launch ", "lauch ", "start ", "scroll ", "scrol ", "swipe ",
            "tap ", "click ", "clik ", "press ", "type ", "write ", "enter ", "inspect",
            "screenshot", "search ", "serch ", "seach ", "find ", "fnd ", "play ", "turn on", "turn off",
            "toggle ", "enable ", "disable ", "notifications", "notification",
            "quick settings", "control center", "recent apps", "recents",
            "create a file", "create file", "make a file", "make file", "create a note",
            "make a note", "make a document", "create a document", "save a note", "save note",
            "research ", "download image", "download photo", "download picture", "click photo",
            "click image", "take photo", "take a photo", "take picture", "capture photo",
            "record video", "record audio", "start recording", "draw ", "sketch ", "paint ",
            "live voice", "voice note", "dictate", "on website", "website ",
            "note file", "gallery", "galery", "chrome", "chorme", "youtube", "yootube", "image", "photo",
            "wifi", "wi-fi", "bluetooth", "blutooth", "brightness", "display", "sound", "volume",
            "battery", "hotspot", "flight mode", "airplane mode", "settings", "setings",
            "summarize my screen", "read my screen", "on my screen", "what's on screen",
            "खोलो", "खोल ", "ओपन", "स्क्रॉल", "दबाओ", "टैप", "क्लिक", "पीछे", "होम",
            "सर्च", "खोजो", "चलाओ", "लिखो", "टाइप", "दिखाओ", "चालू", "बंद", "नोटिफिकेशन",
            "फाइल बनाओ", "नोट बनाओ", "नोट लिखो", "रिसर्च", "फोटो खींचो", "रिकॉर्ड", "ड्रॉ",
            "वाईफाई", "ब्लूटूथ", "रीसेंट", "कंट्रोल सेंटर", "बटन", "सेटिंग",
            "kholo", "khol ", "kolo", "scroll", "tap ", "dabao", "click karo", "search karo",
            "file banao", "note banao", "note likho", "photo khicho", "record karo", "draw karo",
            "likho", "chalao", "dikhao", "chalu karo", "band karo", "back jao", "home jao",
            "piche jao", "upar ", "neeche ", "niche ",
        )

        fun isActionRequest(prompt: String): Boolean {
            val lower = prompt.trim().lowercase()
            if (lower.contains("?") && !lower.contains("screen")) return false
            if (lower.startsWith("how ") || lower.startsWith("what is ") || lower.startsWith("explain ") ||
                lower.startsWith("why ") || lower.startsWith("kaise ") || lower.startsWith("कैसे ")
            ) {
                return false
            }
            return actionKeywords.any { lower.contains(it) } ||
                lower in setOf("back", "home", "inspect", "recents", "notifications", "scroll down", "scroll up")
        }
    }

    override suspend fun validateConnection(modelId: String, timeoutSec: Int): ProviderStatus {
        val state = runtime.state.value
        return when {
            state.loadedModelId != null -> ProviderStatus.Connected(
                latencyMs = 0L,
                detail = "${state.loadedModelName} ready on-device (${state.activeThreads} threads, ctx ${state.activeContextSize})",
            )
            state.lastError != null -> ProviderStatus.Unavailable(state.lastError)
            else -> ProviderStatus.MissingConfig("Download & select an offline GGUF model in the Models tab.")
        }
    }
}
