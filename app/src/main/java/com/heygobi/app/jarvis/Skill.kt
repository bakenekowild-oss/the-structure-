package com.heygobi.app.jarvis

import android.content.Context
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * JARVIS OS skills (v2.0.0 rebuild) — the phone port of the launch plan's
 * Step 1: one task, one SKILL.md file, in a folder of skills.
 *
 * On the phone there is no Claude Code, so the skills live on-device as
 * real SKILL.md files under filesDir/jarvis-skills/<skill-id>/SKILL.md and
 * the router below picks one by keyword or by an explicit "run <id>".
 * Built-in skills run as real Kotlin code in JarvisRunner; a skill file
 * added later runs with its SKILL.md as the instruction to the brain
 * (Groq -> Gemini -> Gemma, the existing brain chain) and its answer is
 * saved to the vault — a skill file is never a dead button.
 *
 * A skill file is never overwritten once it exists: if the user edits a
 * SKILL.md, their edit wins on the next load.
 */
enum class SkillKind { BUILTIN, FILE }

data class Skill(
    val id: String,
    val name: String,
    val description: String,
    val keywords: List<String>,
    val kind: SkillKind,
    val sourceFile: File?
)

class SkillRepository(context: Context) {

    private val skillsDir = File(context.filesDir, "jarvis-skills")
    private val lock = Any()

    @Volatile
    private var cached: List<Skill>? = null

    /**
     * Writes the two built-in SKILL.md files the first time the app runs
     * v2.0.0. Only writes a file that does not exist yet — an edited file
     * is never clobbered. Safe to call on every start.
     */
    suspend fun ensureDefaults() = withContext(Dispatchers.IO) {
        for ((folder, content) in BUILTIN_SKILLS) {
            val file = File(File(skillsDir, folder), "SKILL.md")
            if (!file.exists()) {
                try {
                    file.parentFile?.mkdirs()
                    file.writeText(content)
                } catch (_: Exception) {
                    // A skill that cannot be written is skipped, never a
                    // crash: the router simply has one fewer skill.
                }
            }
        }
    }

    /** All skills, from disk, cached in memory after the first load. */
    suspend fun loadAll(): List<Skill> = withContext(Dispatchers.IO) {
        cached?.let { return@withContext it }
        val found = mutableListOf<Skill>()
        val dirs = try {
            skillsDir.listFiles()
                ?.filter { it.isDirectory }
                ?.sortedBy { it.name }
                .orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        for (dir in dirs) {
            val file = File(dir, "SKILL.md")
            if (file.exists()) {
                parseSkill(dir.name, file)?.let { found.add(it) }
            }
        }
        synchronized(lock) { cached = found }
        found
    }

    /** Forget the cache so a new or edited SKILL.md is picked up. */
    suspend fun refresh(): List<Skill> = withContext(Dispatchers.IO) {
        synchronized(lock) { cached = null }
        loadAll()
    }

    /** Memory-only lookup, used after [loadAll] has run once. */
    fun cachedSkills(): List<Skill> = cached.orEmpty()

    /**
     * Picks the skill for normalised voice or typed text [n] (lowercase,
     * punctuation stripped — the same normalisation CommandEngine uses).
     * "run <skill-id>" or "run <skill-name>" is a direct hit. Otherwise
     * each keyword phrase contained in the text scores one point; the
     * highest score wins, and a zero score means "no skill — fall back
     * to the phone commands, then the brain". Ties go to the first skill
     * in folder order, so routing is deterministic.
     */
    fun findFor(n: String): Skill? {
        val list = cached.orEmpty()
        if (list.isEmpty()) return null
        val text = " $n "
        var best: Skill? = null
        var bestScore = 0
        for (skill in list) {
            var score = 0
            if (n == "run ${skill.id}" || n.startsWith("run ${skill.id} ") ||
                n == "run ${skill.name.lowercase()}" ||
                n.startsWith("run ${skill.name.lowercase()} ")
            ) {
                score += 10
            }
            for (keyword in skill.keywords) {
                val k = keyword.trim().lowercase()
                if (k.isNotEmpty() && text.contains(" $k")) {
                    score += 1
                }
            }
            if (score > bestScore) {
                bestScore = score
                best = skill
            }
        }
        return if (bestScore > 0) best else null
    }

    private fun parseSkill(id: String, file: File): Skill? {
        return try {
            var name = id
            var description = ""
            var keywords = emptyList<String>()
            for (rawLine in file.readLines()) {
                val line = rawLine.trim()
                when {
                    line.startsWith("# ") && name == id -> {
                        name = line.removePrefix("# ").trim().ifBlank { id }
                    }
                    line.startsWith("Keywords:", ignoreCase = true) -> {
                        keywords = line.substringAfter(":")
                            .split(",")
                            .map { it.trim().lowercase() }
                            .filter { it.isNotEmpty() }
                    }
                    line.startsWith("Description:", ignoreCase = true) -> {
                        description = line.substringAfter(":").trim()
                    }
                }
            }
            val kind = if (BUILTIN_SKILLS.containsKey(id)) SkillKind.BUILTIN else SkillKind.FILE
            Skill(id, name, description, keywords, kind, file)
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private val BUILTIN_SKILLS = mapOf(
            "inbox-brief" to """
                # Inbox Brief
                Keywords: inbox brief, inbox, notifications summary, ye messages, messages vachayi
                Description: Summarise the newest notifications kept in memory (last 30 only, never uploaded) and save the brief as markdown in the vault.
            """.trimIndent(),
            "plan-tomorrow" to """
                # Plan Tomorrow
                Keywords: plan tomorrow, tomorrow plan, repu plan, tomorrow
                Description: Build tomorrow's plan from vault notes and saved routines, and save it as markdown in the vault. No calendar is connected, so the plan only uses what is on the phone.
            """.trimIndent()
        )
    }
}
