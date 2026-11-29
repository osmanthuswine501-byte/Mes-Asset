package com.rostomusic.app.data.repo

import android.content.Context
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.rostomusic.app.domain.LyricLine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Where a translation comes from: Apple's own, or translated on the phone. */
enum class TranslationSource { APPLE, DEVICE }

/** One translated line per lyrics line (null: nothing to show under that line). */
data class LyricsTranslation(val lines: List<String?>, val source: TranslationSource, val language: String)

/** Why no translation is shown. */
enum class TranslationIssue { SAME_LANGUAGE, UNSUPPORTED, OFFLINE }

class TranslationException(val issue: TranslationIssue) : Exception(issue.name)

/**
 * Lyrics translations into the phone's language: Apple's own when it ships them with the lyrics,
 * otherwise Google's on-device translator (its model is downloaded once, then works offline).
 * Every result is saved, so a song is translated once.
 */
@Singleton
class LyricsTranslator @Inject constructor(@ApplicationContext private val context: Context) {
    private val dir = File(context.filesDir, "lyrics_tr").apply { mkdirs() }

    /** The phone's language, as a two-letter code. */
    fun target(): String = Locale.getDefault().language.lowercase(Locale.ROOT)

    /** Keeps Apple's translations of a song's lyrics (language → line start → text). */
    fun saveApple(songId: Long, translations: Map<String, Map<Long, String>>) {
        val file = File(dir, "apple_$songId.json")
        if (translations.isEmpty()) { file.delete(); return }
        val o = JSONObject()
        for ((lang, lines) in translations) o.put(lang, JSONObject().apply { lines.forEach { (t, s) -> put(((t / 10) * 10).toString(), s) } })
        runCatching { file.writeText(o.toString()) }
    }

    /** Throws [TranslationException] when there is nothing to translate or it cannot be done now. */
    suspend fun translate(songId: Long, lines: List<LyricLine>): LyricsTranslation = withContext(Dispatchers.IO) {
        val target = target()
        apple(songId, lines, target)?.let { return@withContext it }
        val texts = lines.map { it.text }
        val cache = File(dir, "dev_${songId}_${target}_${hash(texts.joinToString("\n"))}.json")
        runCatching {
            val o = JSONObject(cache.readText())
            val arr = o.getJSONArray("lines")
            return@withContext LyricsTranslation(List(arr.length()) { i -> arr.optString(i).takeIf { s -> s.isNotEmpty() } }, TranslationSource.DEVICE, o.optString("from"))
        }
        val sample = texts.filter { it.isNotBlank() }.joinToString("\n")
        val from = runCatching { LanguageIdentification.getClient().identifyLanguage(sample).await() }.getOrNull()
            ?.takeIf { it != "und" } ?: throw TranslationException(TranslationIssue.UNSUPPORTED)
        if (from.substringBefore('-') == target) throw TranslationException(TranslationIssue.SAME_LANGUAGE)
        val source = TranslateLanguage.fromLanguageTag(from) ?: throw TranslationException(TranslationIssue.UNSUPPORTED)
        val dest = TranslateLanguage.fromLanguageTag(target) ?: throw TranslationException(TranslationIssue.UNSUPPORTED)
        val translator = Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(dest).build())
        try {
            runCatching { translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).await() }
                .getOrElse { throw TranslationException(TranslationIssue.OFFLINE) }
            val done = HashMap<String, String>()
            val out = texts.map { t ->
                if (t.isBlank()) null
                else done.getOrPut(t) { translator.translate(t).await() }.takeIf { it.isNotBlank() && !it.equals(t, ignoreCase = true) }
            }
            runCatching {
                cache.writeText(JSONObject().put("from", from).put("lines", org.json.JSONArray(out.map { it.orEmpty() })).toString())
            }
            LyricsTranslation(out, TranslationSource.DEVICE, from)
        } finally {
            translator.close()
        }
    }

    /** Apple's translation in the phone's language, matched to the lines by start time. */
    private fun apple(songId: Long, lines: List<LyricLine>, target: String): LyricsTranslation? {
        val o = runCatching { JSONObject(File(dir, "apple_$songId.json").readText()) }.getOrNull() ?: return null
        val byTime = o.optJSONObject(target) ?: return null
        val out = lines.map { l -> if (l.timeMs < 0) null else byTime.optString(l.timeMs.toString()).takeIf { it.isNotEmpty() } }
        return if (out.any { it != null }) LyricsTranslation(out, TranslationSource.APPLE, target) else null
    }

    private fun hash(s: String): String = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)
}
