package com.rostomusic.app.core.diag

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Live journal of what the app does (animated covers, lyrics, playback, crashes), kept in
 * memory only: the last 2,000 lines. The user e-mails it as a text file to report a problem.
 */
object DebugLog {
    enum class Cat(val label: String) { MOTION("Pochettes"), LYRICS("Paroles"), PLAYBACK("Lecture"), CRASH("Plantage") }
    data class Line(val at: Long, val cat: Cat, val text: String)

    private const val MAX = 2_000
    private val buffer = ArrayDeque<Line>()
    private val _lines = MutableStateFlow<List<Line>>(emptyList())
    val lines: StateFlow<List<Line>> = _lines

    fun log(cat: Cat, text: String) {
        synchronized(buffer) {
            buffer.addLast(Line(System.currentTimeMillis(), cat, text))
            while (buffer.size > MAX) buffer.removeFirst()
            _lines.value = buffer.toList()
        }
        android.util.Log.d("Rosto/${cat.name}", text)
    }

    fun clear() = synchronized(buffer) { buffer.clear(); _lines.value = emptyList() }

    fun format(l: Line): String = SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(Date(l.at)) + "  " + l.cat.label.padEnd(9) + " " + l.text

    private const val TO = "admin@rostova.space"

    /** Writes the journal to a text file and opens a mail app with a message to [TO], file attached. */
    fun share(context: Context, version: String) {
        val header = "Rostomusic $version · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}"
        val f = File(context.cacheDir, "logs/rostomusic-journal.txt").apply { parentFile?.mkdirs() }
        f.writeText(buildString {
            appendLine(header)
            appendLine()
            lines.value.forEach { appendLine(format(it)) }
        })
        val uri = FileProvider.getUriForFile(context, context.packageName + ".logs", f)
        val mail = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(TO))
            .putExtra(Intent.EXTRA_SUBJECT, "Rostomusic $version · journal")
            .putExtra(Intent.EXTRA_TEXT, header)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            .apply {
                clipData = ClipData.newRawUri("", uri)
                // Only mail apps answer mailto:, so the share sheet with every app is skipped.
                selector = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
            }
        try {
            context.startActivity(mail)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, com.rostomusic.app.R.string.debug_log_no_mail, Toast.LENGTH_LONG).show()
        }
    }
}
