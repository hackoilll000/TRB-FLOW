package com.example.core.text

import kotlin.math.min

/**
 * Lightweight, zero-dependency fuzzy matcher supporting adjacent transpositions
 * (e.g. "chorme" -> "chrome" = edit distance 1), omissions, insertions, and substitutions.
 * Tuned for short app names, voice transcripts, UI labels, and command verbs across Android devices.
 */
object FuzzyMatcher {

    /**
     * Optimal String Alignment / Damerau-Levenshtein distance:
     * adjacent transpositions (like 'o'/'r' in "chorme" vs "chrome") cost 1 edit instead of 2.
     */
    fun damerauLevenshtein(rawA: String, rawB: String): Int {
        val a = rawA.trim().lowercase()
        val b = rawB.trim().lowercase()
        val m = a.length
        val n = b.length
        if (m == 0) return n
        if (n == 0) return m
        if (a == b) return 0

        val d = Array(m + 1) { IntArray(n + 1) }
        for (i in 0..m) d[i][0] = i
        for (j in 0..n) d[0][j] = j

        for (i in 1..m) {
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var best = min(
                    min(d[i - 1][j] + 1, d[i][j - 1] + 1),
                    d[i - 1][j - 1] + cost,
                )
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    best = min(best, d[i - 2][j - 2] + 1)
                }
                d[i][j] = best
            }
        }
        return d[m][n]
    }

    /** Allowed edit distance scaled conservatively by target token length to avoid false matches. */
    fun maxAllowedEdits(len: Int): Int = when {
        len <= 2 -> 0
        len <= 4 -> 1
        len <= 7 -> 2
        else -> 3
    }

    fun normalizeCompact(value: String): String =
        value.lowercase().replace(Regex("""[^a-z0-9\p{IsDevanagari}\p{IsBengali}]"""), "")

    /**
     * Scores how well [query] matches [candidate] on a 0..100 scale.
     * Preserves deterministic ranking:
     * Exact = 100, Compact exact = 95, Fuzzy whole word = 62..94, Prefix = 80, Whole word = 70, Substring = 50.
     */
    fun similarityScore(query: String, candidate: String): Int {
        val q = query.trim().lowercase()
        val c = candidate.trim().lowercase()
        if (q.isEmpty() || c.isEmpty()) return 0
        if (q == c) return 100

        val qCompact = normalizeCompact(q)
        val cCompact = normalizeCompact(c)
        if (qCompact.isNotEmpty() && qCompact == cCompact) return 95

        // Exact prefix / whole-word / substring tiers first when clean match exists
        if (c.startsWith(q) && q.length >= 2) return 80
        val candidateTokens = c.split(' ', '-', '_', '·', ',', '.').filter { it.isNotBlank() }
        if (candidateTokens.any { it == q }) return 70
        if (q.length >= 2 && c.contains(q)) return 50
        if (qCompact.length >= 3 && cCompact.startsWith(qCompact)) return 79

        // Full-word fuzzy typo tolerance (require >=4 chars to avoid 3-letter collisions like cat/bat)
        val minLen = min(qCompact.length, cCompact.length)
        val maxLen = maxOf(qCompact.length, cCompact.length)
        if (minLen >= 4) {
            val dist = damerauLevenshtein(qCompact, cCompact)
            val limit = maxAllowedEdits(minLen)
            if (dist <= limit) {
                val fuzzy = (94 - dist * 11 - (maxLen - minLen) * 2).coerceIn(60, 93)
                return if (qCompact.first() == cCompact.first()) (fuzzy + 2).coerceAtMost(94) else fuzzy
            }
        }

        // Token-level fuzzy match for multi-word app names (e.g. "chorme" vs "Google Chrome")
        if (qCompact.length >= 4) {
            var bestTokenScore = 0
            for (token in candidateTokens) {
                val tCompact = normalizeCompact(token)
                val tMin = min(qCompact.length, tCompact.length)
                if (tMin < 4) continue
                if (tCompact == qCompact) return 86
                val dist = damerauLevenshtein(qCompact, tCompact)
                val limit = maxAllowedEdits(tMin)
                if (dist <= limit) {
                    val score = (83 - dist * 10 - (maxOf(qCompact.length, tCompact.length) - tMin) * 2).coerceIn(60, 82)
                    if (score > bestTokenScore) bestTokenScore = score
                }
            }
            if (bestTokenScore > 0) return bestTokenScore
        }

        return 0
    }

    /**
     * Picks the closest match from [candidates] when edit distance is small enough to be a clear typo.
     * Useful for tolerating minor typos in known command verb dictionaries ("opne" -> "open", "serch" -> "search").
     */
    fun bestFuzzyWordMatch(token: String, candidates: Collection<String>, minScore: Int = 72): String? {
        val clean = token.trim().lowercase()
        if (clean.length < 3) return null
        var bestCandidate: String? = null
        var bestScore = minScore - 1
        for (cand in candidates) {
            val score = similarityScore(clean, cand)
            if (score > bestScore) {
                bestScore = score
                bestCandidate = cand
            }
        }
        return bestCandidate
    }
}
