package io.github.hackoilll000.trbflow.core.security

import kotlin.text.RegexOption

object SecretRedactor {
    private val runtimeSecrets = linkedSetOf<String>()

    private val patternList = listOf(
        Regex("""(Bearer\s+)[A-Za-z0-9._\-+/=]{8,}""", RegexOption.IGNORE_CASE) to "$1[REDACTED]",
        Regex("""(Basic\s+)[A-Za-z0-9+/=]{8,}""", RegexOption.IGNORE_CASE) to "$1[REDACTED]",
        Regex("""\bsk-(?:proj-|ant-)?[A-Za-z0-9_\-]{12,}""") to "[REDACTED_API_KEY]",
        Regex("""\bhf_[A-Za-z0-9]{12,}""") to "[REDACTED_HF_TOKEN]",
        Regex("""\bAIza[0-9A-Za-z_\-]{16,}""") to "[REDACTED_KEY]",
        Regex("""([?&](?:api_key|token|key|secret|password)=)[^&\s]+""", RegexOption.IGNORE_CASE) to "$1[REDACTED]",
        Regex("""(https?://)([^:/\s]+):([^@/\s]+)@""", RegexOption.IGNORE_CASE) to "$1[REDACTED]:[REDACTED]@",
        Regex("""("?(?:apiKey|api_key|authorization|x-api-key|password|token)"?\s*[:=]\s*"?)([^"\s,}]{6,})("?)""", RegexOption.IGNORE_CASE) to "$1[REDACTED]$3",
    )

    @Synchronized
    fun registerSecret(secret: String?) {
        val cleaned = secret?.trim().orEmpty()
        if (cleaned.length >= 6) {
            runtimeSecrets.add(cleaned)
        }
    }

    @Synchronized
    fun clearRuntimeSecrets() {
        runtimeSecrets.clear()
    }

    fun redact(input: String?): String {
        if (input.isNullOrEmpty()) return ""
        var result: String = input
        val secretsSnapshot = synchronized(this) { runtimeSecrets.toList() }
        for (secret in secretsSnapshot) {
            if (secret.isNotEmpty() && result.contains(secret)) {
                result = result.replace(secret, "[REDACTED_SECRET]")
            }
        }
        for ((regex, replacement) in patternList) {
            result = regex.replace(result, replacement)
        }
        return result
    }
}
