package com.heygobi.app.audio

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Vosk offline speech recognition.
 *
 * One small English model (vosk-model-small-en-us-0.15, ~40 MB, Apache-2.0)
 * is downloaded once on first run and stored in the app's private files.
 * Everything after that is offline: wake-word spotting and command
 * recognition never touch the network.
 *
 * Wake-word detection runs in grammar mode: the recognizer only listens
 * for the wake phrase (plus [unk] for everything else). That is the fast,
 * low-false-alarm path. The wake phrase is "Hey Gobi" — a made-up phrase,
 * so false wakes are rare. Vosk sometimes hears "gobi" as "goby", so the
 * grammar and the matcher accept that too, and "The Structure" (the app's
 * name) still wakes it as an alias, with its usual variants ("da
 * structure", "de structure", "a structure", "the structer", "the
 * structures", the bare word "structure"). Full listening is the
 * recommended mode: the recognizer then hears everything and the app
 * looks for the phrase in the partial results. Both modes are real Vosk
 * recognition; neither is faked.
 *
 * Trade-off, stated plainly: "structure" is a common English word, so
 * the phone may wake on other speech too (TV, someone talking about a
 * structure). The voiceprint check and the passcode gate still protect
 * the phone — a false wake alone does nothing — but expect more false
 * wakes from the "structure" alias than from "hey gobi" itself.
 *
 * NOTE on Telugu: a small Telugu Vosk model exists, but its published word
 * error rate is ~88% — effectively unusable. So speech input is English /
 * Tanglish through the English model, and the BRAIN answers in Telugu Roman.
 * The user speaks Tanglish, which is how he talks.
 */
class VoskManager(private val context: Context) {

    companion object {
        const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
        const val MODEL_DIR_NAME = "vosk-model-small-en-us-0.15"
        const val MIN_MODEL_BYTES = 30_000_000L // the zip is ~40 MB; anything far smaller is a broken download

        /**
         * Grammar-mode wake phrases. [unk] is required or the search stalls.
         * "hey gobi" is the wake phrase as spoken; "hey goby" covers Vosk
         * hearing "gobi" as "goby". "a gobi" / "he gobi" cover "hey"
         * reduced to "a" / "he" in fast speech. "the structure" / "da structure" /
         * "structure" are kept as aliases (the app's name), with the same
         * weak-"the" coverage as before.
         */
        const val WAKE_GRAMMAR = "[\"hey gobi\", \"hey goby\", \"a gobi\", \"he gobi\", \"the structure\", \"da structure\", \"structure\", \"[unk]\"]"

        /** The wake phrase as the user says it. */
        const val WAKE_PHRASE = "hey gobi"

        /**
         * Other ways Vosk commonly hears the wake phrase. "gobi" is
         * sometimes heard as "goby"; "hey" is sometimes reduced to "he"
         * or "a". For the "structure" alias, "the" is weak and often
         * reduced ("da", "de", "a") or dropped; "structure" is sometimes
         * heard as "structer" or pluralised. The bare word "structure"
         * is included on purpose — Vosk drops "the" often — which is
         * also why false wakes are more likely from that alias than
         * from "hey gobi" (see the class note above).
         */
        val WAKE_ALIASES = listOf(
            "hey gobi",
            "hey goby",
            "he gobi",
            "a gobi",
            "da structure",
            "de structure",
            "a structure",
            "the structer",
            "da structer",
            "the structures",
            "structure"
        )
    }

    val modelDir: File get() = File(context.filesDir, MODEL_DIR_NAME)

    fun isModelReady(): Boolean {
        val dir = modelDir
        return dir.isDirectory && File(dir, "am").exists() && File(dir, "conf").exists()
    }

    /**
     * Downloads and unpacks the Vosk model. Reports progress 0.0-1.0.
     * Returns false on any failure (network, short download, bad zip) and
     * leaves no half-unpacked model behind.
     */
    suspend fun downloadModel(onProgress: (Float) -> Unit): Boolean = withContext(Dispatchers.IO) {
        try {
            val zipFile = File(context.cacheDir, "vosk-model.zip")
            val url = URL(MODEL_URL)
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 30_000
            conn.readTimeout = 120_000
            conn.connect()
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return@withContext false
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                FileOutputStream(zipFile).use { output ->
                    val buf = ByteArray(64 * 1024)
                    var downloaded = 0L
                    while (true) {
                        val read = input.read(buf)
                        if (read < 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        if (total > 0) onProgress((downloaded.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            if (zipFile.length() < MIN_MODEL_BYTES) {
                zipFile.delete()
                return@withContext false
            }
            // Unpack into a temp dir first, then move into place.
            val tmpDir = File(context.filesDir, "$MODEL_DIR_NAME.tmp")
            tmpDir.deleteRecursively()
            tmpDir.mkdirs()
            ZipInputStream(zipFile.inputStream()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val outFile = File(tmpDir, entry.name).canonicalFile
                    require(outFile.path.startsWith(tmpDir.canonicalPath)) { "bad zip entry" }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        outFile.outputStream().use { out -> zip.copyTo(out) }
                    }
                    entry = zip.nextEntry
                }
            }
            zipFile.delete()
            val unpacked = File(tmpDir, MODEL_DIR_NAME)
            val target = modelDir
            if (!unpacked.isDirectory) {
                tmpDir.deleteRecursively()
                return@withContext false
            }
            target.deleteRecursively()
            if (!unpacked.renameTo(target)) {
                tmpDir.deleteRecursively()
                return@withContext false
            }
            tmpDir.deleteRecursively()
            onProgress(1f)
            isModelReady()
        } catch (_: Exception) {
            false
        }
    }

    fun createModel(): Model? {
        if (!isModelReady()) return null
        return runCatching { Model(modelDir.absolutePath) }.getOrNull()
    }

    /** Creates a recognizer. [grammar] is a JSON array string, or null for the full language model. */
    fun createRecognizer(model: Model, grammar: String? = null): Recognizer =
        if (grammar != null) Recognizer(model, AudioCapture.SAMPLE_RATE.toFloat(), grammar)
        else Recognizer(model, AudioCapture.SAMPLE_RATE.toFloat())

    /** Feeds PCM to the recognizer. Returns true when a final result is ready. */
    fun feed(recognizer: Recognizer, chunk: ShortArray, length: Int): Boolean =
        recognizer.acceptWaveForm(chunk, length)

    fun partialText(recognizer: Recognizer): String =
        runCatching { JSONObject(recognizer.partialResult).optString("partial", "") }.getOrDefault("")

    fun finalText(recognizer: Recognizer): String =
        runCatching { JSONObject(recognizer.result).optString("text", "") }.getOrDefault("")

    fun finalResult(recognizer: Recognizer): String = recognizer.result

    /**
     * One final result, parsed once — the text AND the word-level
     * confidence. The recognizer's result JSON carries a "result" array
     * of {word, conf, start, end}; the average conf tells whether Vosk
     * actually heard words or just mumbled noise. When the JSON carries
     * no word entries, confidence is 1 — trust the text (older result
     * shapes have no confidences at all).
     */
    data class FinalResult(val text: String, val avgConfidence: Float)

    fun parseFinalResult(json: String): FinalResult = runCatching {
        val obj = JSONObject(json)
        val text = obj.optString("text", "")
        val arr = obj.optJSONArray("result")
        var sum = 0f
        var count = 0
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val conf = arr.optJSONObject(i)?.optDouble("conf", -1.0) ?: -1.0
                if (conf >= 0) {
                    sum += conf.toFloat()
                    count++
                }
            }
        }
        FinalResult(text, if (count > 0) sum / count else 1f)
    }.getOrDefault(FinalResult("", 0f))

    /** Normalises recognised text and checks for the wake phrase. */
    fun containsWakeWord(text: String): Boolean {
        val norm = " " + text.lowercase()
            .replace(Regex("[^a-z ]"), " ")
            .replace(Regex("\\s+"), " ") + " "
        if (norm.contains(" $WAKE_PHRASE ")) return true
        return WAKE_ALIASES.any { norm.contains(" $it ") }
    }
}
