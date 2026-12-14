package com.bud.ai.tools

/** A launchable app as listed in the app drawer. */
data class AppEntry(val label: String, val packageName: String, val activityName: String)

sealed interface AppMatch {
    data class One(val app: AppEntry) : AppMatch
    data class Several(val apps: List<AppEntry>) : AppMatch
    data object None : AppMatch
}

/** Finds the app the user named. Tolerates spacing/punctuation from speech ("what's app", "you tube"). */
object AppMatcher {

    fun normalize(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }

    fun match(query: String, apps: List<AppEntry>): AppMatch {
        val q = normalize(query)
        if (q.isEmpty()) return AppMatch.None
        val scored = apps.mapNotNull { app -> score(q, app.label).takeIf { it > 0 }?.let { app to it } }
        val best = scored.maxOfOrNull { it.second } ?: return AppMatch.None
        val top = scored.filter { it.second == best }.map { it.first }.distinctBy { it.packageName to it.activityName }
        return when {
            top.size == 1 -> AppMatch.One(top[0])
            else -> AppMatch.Several(top.sortedBy { it.label.length }.take(MAX_OPTIONS))
        }
    }

    private fun score(q: String, label: String): Int {
        val n = normalize(label)
        if (n.isEmpty()) return 0
        if (n == q) return 100
        if (q.length >= 3 && n.startsWith(q)) return 80
        if (n.length >= 3 && q.startsWith(n)) return 75
        val words = label.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        if (q.length >= 3 && words.any { it.startsWith(q) }) return 60
        if (q.length >= 4 && n.contains(q)) return 50
        if (q.length >= 4) {
            val allowed = if (q.length >= 8) 2 else 1
            if (editDistance(n, q) <= allowed) return 40
        }
        return 0
    }

    internal fun editDistance(a: String, b: String): Int {
        if (kotlin.math.abs(a.length - b.length) > 2) return 99
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
            }
            prev = cur
        }
        return prev[b.length]
    }

    const val MAX_OPTIONS = 5
}
