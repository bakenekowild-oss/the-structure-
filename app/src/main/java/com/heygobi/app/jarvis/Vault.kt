package com.heygobi.app.jarvis

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * JARVIS OS memory vault (v2.0.0 rebuild) — the phone port of the launch
 * plan's Step 2 ("Build Memory": an Obsidian vault with raw/, wiki/,
 * outputs/ and a CLAUDE.md map; every report lands as markdown, with
 * no database).
 *
 * This is a plain folder of markdown files under filesDir/jarvis-vault —
 * no Room table, no database, nothing uploaded. It sits next to the
 * existing Room chat history; it does not replace it.
 *
 *   jarvis-vault/
 *     raw/       one voice-log file per day, one line per voice result
 *     wiki/      notes the plan skill reads ("tomorrow" notes live here)
 *     outputs/   one markdown file per completed skill/brain task
 *     CLAUDE.md  map: folders, skills, recent outputs (rebuilt on save)
 *
 * Honest limits: there is no in-app editor for wiki/ notes — a note is
 * a .md file in the vault folder, and the plan skill reads whatever is
 * there. The vault is on-device only; nothing syncs it to a laptop
 * Obsidian vault.
 */
data class VaultEntry(
    val fileName: String,
    val title: String,
    val preview: String,
    val modifiedMillis: Long
)

class MemoryVault(context: Context) {

    private val root = File(context.filesDir, "jarvis-vault")
    private val rawDir = File(root, "raw")
    private val wikiDir = File(root, "wiki")
    private val outputsDir = File(root, "outputs")
    private val claudeMd = File(root, "CLAUDE.md")
    private val lock = Any()

    private val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val stampFormat = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    /** Creates the folders and the map file. Safe to call on every start. */
    suspend fun init() = withContext(Dispatchers.IO) {
        synchronized(lock) {
            rawDir.mkdirs()
            wikiDir.mkdirs()
            outputsDir.mkdirs()
            if (!claudeMd.exists()) {
                claudeMd.writeText(
                    "# The Structure — JARVIS OS vault\n\n" +
                        "Memory lives here as markdown, no database.\n\n" +
                        "- `raw/` — daily voice logs, one line per voice result.\n" +
                        "- `wiki/` — notes. The Plan Tomorrow skill reads notes " +
                        "that mention tomorrow.\n" +
                        "- `outputs/` — one file per completed skill or brain task.\n"
                )
            }
        }
    }

    /**
     * Saves a completed task as outputs/<slug>-<timestamp>.md and rebuilds
     * the CLAUDE.md map. Returns the file name, or null if the write failed
     * (a failed save never crashes the command that produced the result).
     */
    suspend fun saveOutput(title: String, body: String, skills: List<Skill> = emptyList()): String? =
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                try {
                    outputsDir.mkdirs()
                    val name = "${slugify(title)}-${stampFormat.format(Date())}.md"
                    val file = File(outputsDir, name)
                    val text = "# $title\n\n" +
                        "Saved: ${dayFormat.format(Date())} ${timeFormat.format(Date())}\n\n$body\n"
                    file.writeText(text)
                    rebuildMapLocked(skills)
                    name
                } catch (_: Exception) {
                    null
                }
            }
        }

    /** Appends one line to raw/voice-log-<today>.md. Never throws. */
    suspend fun appendRawLog(line: String) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            try {
                rawDir.mkdirs()
                val file = File(rawDir, "voice-log-${dayFormat.format(Date())}.md")
                if (!file.exists()) {
                    file.writeText("# Voice log — ${dayFormat.format(Date())}\n\n")
                }
                file.appendText("- [${timeFormat.format(Date())}] $line\n")
            } catch (_: Exception) {
            }
        }
    }

    /** Newest-first outputs, with a short preview of each. Never throws. */
    suspend fun recentOutputs(limit: Int = 8): List<VaultEntry> = withContext(Dispatchers.IO) {
        synchronized(lock) {
            try {
                val files = outputsDir.listFiles()
                    ?.filter { it.isFile && it.name.endsWith(".md") }
                    ?.sortedByDescending { it.lastModified() }
                    ?.take(limit)
                    .orEmpty()
                files.map { file ->
                    val lines = try {
                        file.readLines()
                    } catch (_: Exception) {
                        emptyList()
                    }
                    val title = lines.firstOrNull { it.startsWith("# ") }
                        ?.removePrefix("# ")?.trim().orEmpty()
                        .ifBlank { file.nameWithoutExtension }
                    val preview = lines.drop(1)
                        .filter { it.isNotBlank() && !it.startsWith("Saved:") }
                        .take(3)
                        .joinToString(" ")
                        .take(220)
                    VaultEntry(file.name, title, preview, file.lastModified())
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    /** All wiki notes as (file name, full text). Never throws. */
    suspend fun listWikiNotes(): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        synchronized(lock) {
            try {
                wikiDir.listFiles()
                    ?.filter { it.isFile && it.name.endsWith(".md") }
                    ?.sortedBy { it.name }
                    ?.mapNotNull { file ->
                        try {
                            file.name to file.readText()
                        } catch (_: Exception) {
                            null
                        }
                    }
                    .orEmpty()
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    /** Reads one output file by name. Rejects any path traversal. */
    suspend fun readOutput(fileName: String): String? = withContext(Dispatchers.IO) {
        if (fileName.contains("/") || fileName.contains("..")) return@withContext null
        synchronized(lock) {
            try {
                val file = File(outputsDir, fileName)
                if (file.exists()) file.readText() else null
            } catch (_: Exception) {
                null
            }
        }
    }

    /** Rebuilds CLAUDE.md from the folders, the skills and recent outputs. */
    suspend fun rebuildMap(skills: List<Skill> = emptyList()) = withContext(Dispatchers.IO) {
        synchronized(lock) { rebuildMapLocked(skills) }
    }

    private fun rebuildMapLocked(skills: List<Skill>) {
        try {
            val recent = outputsDir.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".md") }
                ?.sortedByDescending { it.lastModified() }
                ?.take(10)
                ?.map { it.name }
                .orEmpty()
            val text = StringBuilder()
            text.append("# The Structure — JARVIS OS vault\n\n")
            text.append("Memory lives here as markdown, no database.\n\n")
            text.append("- `raw/` — daily voice logs, one line per voice result.\n")
            text.append("- `wiki/` — notes. The Plan Tomorrow skill reads notes that mention tomorrow.\n")
            text.append("- `outputs/` — one file per completed skill or brain task.\n\n")
            if (skills.isNotEmpty()) {
                text.append("## Skills\n\n")
                for (skill in skills) {
                    text.append("- ${skill.id} — ${skill.name}: ${skill.description}\n")
                }
                text.append("\n")
            }
            if (recent.isNotEmpty()) {
                text.append("## Recent outputs\n\n")
                for (name in recent) {
                    text.append("- outputs/$name\n")
                }
                text.append("\n")
            }
            claudeMd.writeText(text.toString())
        } catch (_: Exception) {
        }
    }

    private fun slugify(title: String): String {
        val slug = title.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(40)
            .trim('-')
        return slug.ifBlank { "output" }
    }
}
