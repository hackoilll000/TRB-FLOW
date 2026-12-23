package com.example.core.security

import java.util.concurrent.CopyOnWriteArraySet

/**
 * Scrubs credentials, API keys, bearer tokens, and URL secrets from logs and error text.
 * Ported from upstream Freefall `src/freefall/redact.py` (MIT License).
 */
object SecretRedactor {
    private const val MARK = "[redacted]"
    private const val MAX_SCAN_CHARS = 64 * 1024
    private const val MIN_SECRET_LEN = 8

    private val registeredSecrets = CopyOnWriteArraySet<String>()

    private val patterns: List<Pair<Regex, String>> = listOf(
        Regex("""\b(Bearer|Basic)\s+[A-Za-z0-9._~+/=\-]{6,}""", RegexOption.IGNORE_CASE) to "$1 $MARK",
        Regex("""(authorization["']?\s*[:=]\s*["']?(?:Token|ApiKey|API-Key|OAuth)\s+)[^\s"',;&}]{6,}""", RegexOption.IGNORE_CASE) to "$1$MARK",
        Regex("""([?&](?:api_?key|key|token|access_token|secret)=)[^&\s"']+""", RegexOption.IGNORE_CASE) to "$1$MARK",
        Regex("""\bsk-[A-Za-z0-9_\-]{12,}""") to MARK,
        Regex("""\bhf_[A-Za-z0-9]{16,}""") to MARK,
        Regex("""\bAIza[0-9A-Za-z_\-]{20,}""") to MARK,
        Regex("""\bx-api-key["']?\s*[:=]\s*["']?[^\s"',;}]{8,}""", RegexOption.IGNORE_CASE) to "x-api-key: $MARK",
    )

    fun registerSecret(secret: String?) {
        val clean = secret?.trim().orEmpty()
        if (clean.length >= MIN_SECRET_LEN) {
            registeredSecrets.add(clean)
        }
    }

    fun unregisterSecret(secret: String?) {
        if (secret != null) registeredSecrets.remove(secret.trim())
    }

    fun clearRegistered() {
        registeredSecrets.clear()
    }

    fun redact(input: String?): String {
        if (input.isNullOrEmpty()) return ""
        var text = if (input.length > MAX_SCAN_CHARS) input.substring(0, MAX_SCAN_CHARS) else input
        for (secret in registeredSecrets) {
            if (secret.isNotEmpty() && text.contains(secret)) {
                text = text.replace(secret, MARK)
            }
        }
        text = scrubUrlCredentials(text)
        for ((regex, replacement) in patterns) {
            text = regex.replace(text, replacement)
        }
        return text
    }

    fun maskForDisplay(secret: String?): String {
        val s = secret?.trim().orEmpty()
        if (s.isEmpty()) return "Not set"
        if (s.length <= 8) return "••••••••"
        return "${s.take(4)}••••••${s.takeLast(4)}"
    }

    private fun scrubUrlCredentials(text: String): String {
        if (!text.contains("://") || !text.contains("@")) return text
        val tokenRegex = Regex("""[a-zA-Z][a-zA-Z0-9+.\-]*://\S+""")
        return tokenRegex.replace(text) { match ->
            val token = match.value
            val start = token.indexOf("://")
            val at = token.lastIndexOf('@')
            if (start >= 0 && at > start + 3) {
                token.substring(0, start + 3) + MARK + token.substring(at)
            } else {
                token
            }
        }
    }
}
