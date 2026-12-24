package io.github.hackoilll000.trbflow.core.text

import kotlin.math.min

object FuzzyMatcher {

    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        val s1 = a.lowercase()
        val s2 = b.lowercase()
        var prev = IntArray(s2.length + 1) { it }
        var curr = IntArray(s2.length + 1)

        for (i in 1..s1.length) {
            curr[0] = i
            val c1 = s1[i - 1]
            for (j in 1..s2.length) {
                val c2 = s2[j - 1]
                val cost = if (c1 == c2) 0 else 1
                var best = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
                if (i > 1 && j > 1 && c1 == s2[j - 2] && s1[i - 2] == c2) {
                    best = min(best, prev[j - 2] + 1)
                }
                curr[j] = best
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[s2.length]
    }

    fun normalizeWord(raw: String): String =
        raw.lowercase().replace(Regex("""[^a-z0-9]"""), "")

    fun soundex(raw: String): String {
        val clean = raw.uppercase().filter { it in 'A'..'Z' }
        if (clean.isEmpty()) return ""
        val first = clean[0]
        val mapped = StringBuilder().append(first)
        var prevCode = soundexCode(first)
        for (i in 1 until clean.length) {
            val code = soundexCode(clean[i])
            if (code != '0' && code != prevCode) {
                mapped.append(code)
            }
            if (code != '-') prevCode = code
            if (mapped.length == 4) break
        }
        while (mapped.length < 4) mapped.append('0')
        return mapped.toString()
    }

    private fun soundexCode(c: Char): Char = when (c) {
        'B', 'F', 'P', 'V' -> '1'
        'C', 'G', 'J', 'K', 'Q', 'S', 'X', 'Z' -> '2'
        'D', 'T' -> '3'
        'L' -> '4'
        'M', 'N' -> '5'
        'R' -> '6'
        'H', 'W' -> '-'
        else -> '0'
    }

    fun similarityScore(query: String, candidate: String): Int {
        val q = query.trim().lowercase()
        val c = candidate.trim().lowercase()
        if (q.isEmpty() || c.isEmpty()) return 0
        if (q == c) return 100

        val qAlnum = normalizeWord(q)
        val cAlnum = normalizeWord(c)
        if (qAlnum.isNotEmpty() && qAlnum == cAlnum) return 96
        if (c.startsWith(q) || cAlnum.startsWith(qAlnum)) return 88
        if (c.contains(q) || (qAlnum.length >= 3 && cAlnum.contains(qAlnum))) return 80

        val qTokens = q.split(Regex("""\s+""")).map(::normalizeWord).filter { it.length >= 2 }
        val cTokens = c.split(Regex("""\s+""")).map(::normalizeWord).filter { it.length >= 2 }
        if (qTokens.isEmpty() || cTokens.isEmpty()) return 0

        var totalTokenScore = 0
        for (qt in qTokens) {
            var bestToken = 0
            for (ct in cTokens) {
                val score = tokenScore(qt, ct)
                if (score > bestToken) bestToken = score
            }
            totalTokenScore += bestToken
        }
        val avg = totalTokenScore / qTokens.size
        val wholeDist = levenshtein(qAlnum, cAlnum)
        val maxLen = maxOf(qAlnum.length, cAlnum.length).coerceAtLeast(1)
        val wholePct = ((maxLen - wholeDist).coerceAtLeast(0) * 100) / maxLen
        return maxOf(avg, if (wholePct >= 62) wholePct else 0)
    }

    private fun tokenScore(qt: String, ct: String): Int {
        if (qt == ct) return 100
        if (ct.startsWith(qt) && qt.length >= 2) return 86
        if (qt.startsWith(ct) && ct.length >= 3) return 80
        if (ct.contains(qt) && qt.length >= 3) return 75
        if (qt.length < 3 || ct.length < 3) return 0

        val dist = levenshtein(qt, ct)
        val maxLen = maxOf(qt.length, ct.length)
        val maxAllowed = when {
            maxLen <= 4 -> 1
            maxLen <= 8 -> 2
            else -> 3
        }
        var score = if (dist <= maxAllowed) {
            92 - (dist * 14)
        } else 0

        if (soundex(qt) == soundex(ct)) {
            score = maxOf(score, 76 - (dist * 4).coerceAtMost(18))
        }
        if (qt.sortedChars() == ct.sortedChars() && dist <= 3) {
            score = maxOf(score, 85)
        }
        return score.coerceIn(0, 99)
    }

    private fun String.sortedChars(): String = toCharArray().sorted().joinToString("")
}
