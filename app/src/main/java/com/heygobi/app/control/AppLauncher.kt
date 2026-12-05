package com.heygobi.app.control

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * "Open <app>" by voice.
 *
 * The spoken name is scored against every launchable app on the phone:
 * exact match beats a prefix, a prefix beats a substring, a substring
 * beats full word overlap, and a one-or-two-letter spelling slip still
 * counts when the name is long enough. Nothing fires below a score of
 * 50, so a stray word never opens a random app.
 *
 * No QUERY_ALL_PACKAGES permission is used: the list comes from the
 * launcher intent query declared in the manifest (<queries> block).
 */
class AppLauncher(private val context: Context) {

    data class AppInfo(val label: String, val packageName: String)

    companion object {
        /** Minimum score for a match to count. Kept in sync with CommandEngine. */
        const val MIN_MATCH_SCORE = 50
    }

    /** Every app the launcher can start, sorted by display label. */
    fun listLaunchableApps(): List<AppInfo> {
        val pm: PackageManager = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        return pm.queryIntentActivities(launcherIntent, 0).mapNotNull { resolved ->
            val label = resolved.loadLabel(pm)?.toString() ?: return@mapNotNull null
            val pkg = resolved.activityInfo?.packageName ?: return@mapNotNull null
            AppInfo(label, pkg)
        }.sortedBy { it.label.lowercase() }
    }

    /** Best match for a spoken name, or null when nothing is close enough. */
    fun findApp(spoken: String): AppInfo? {
        val wanted = clean(spoken)
        if (wanted.isEmpty()) return null
        var best: AppInfo? = null
        var bestScore = 0
        for (candidate in listLaunchableApps()) {
            val score = score(wanted, candidate.label.lowercase())
            if (score > bestScore) {
                bestScore = score
                best = candidate
            }
        }
        return if (bestScore >= MIN_MATCH_SCORE) best else null
    }

    /** Starts the app's launcher activity. False when it has none or fails. */
    fun launch(app: AppInfo): Boolean {
        return try {
            val intent = context.packageManager
                .getLaunchIntentForPackage(app.packageName)
                ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                ?: return false
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun clean(text: String): String =
        text.lowercase()
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    /**
     * 100 exact, 85 prefix, 70 substring, 60 every spoken word matches a
     * label word (prefix either way), 55 near-spelling (edit distance
     * at most 2 on a name of at least 4 letters), else 0.
     */
    private fun score(spoken: String, label: String): Int {
        if (spoken == label) return 100
        if (label.startsWith(spoken)) return 85
        if (label.contains(spoken)) return 70
        val spokenWords = spoken.split(" ").filter { it.length > 1 }
        if (spokenWords.isNotEmpty()) {
            val labelWords = label.split(" ")
            val matched = spokenWords.count { word ->
                labelWords.any { labelWord ->
                    labelWord.startsWith(word) || word.startsWith(labelWord)
                }
            }
            if (matched == spokenWords.size) return 60
        }
        if (spoken.length >= 4 && editDistance(spoken, label) <= 2) return 55
        return 0
    }

    /** Classic dynamic-programming Levenshtein distance. */
    private fun editDistance(a: String, b: String): Int {
        val rows = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) rows[i][0] = i
        for (j in 0..b.length) rows[0][j] = j
        for (i in 1..a.length) {
            for (j in 1..b.length) {
                val substitutionCost = if (a[i - 1] == b[j - 1]) 0 else 1
                rows[i][j] = minOf(
                    rows[i - 1][j] + 1,
                    rows[i][j - 1] + 1,
                    rows[i - 1][j - 1] + substitutionCost
                )
            }
        }
        return rows[a.length][b.length]
    }
}
