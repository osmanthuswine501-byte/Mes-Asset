package com.rostomusic.app.core.diag

import android.content.Context
import android.content.Intent
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Crashes written to a small file on the phone (never sent anywhere): the user shares it from the
 * settings to report a bug. Only the latest ~64 KB are kept.
 */
object CrashLog {
    private const val MAX = 64 * 1024

    private fun file(context: Context) = File(context.filesDir, "crash.log")

    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching { write(context, thread.name, e) }
            DebugLog.log(DebugLog.Cat.CRASH, "${thread.name}: $e")
            previous?.uncaughtException(thread, e)
        }
    }

    private fun write(context: Context, thread: String, e: Throwable) {
        val trace = StringWriter().also { e.printStackTrace(PrintWriter(it)) }.toString()
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
        val f = file(context)
        val text = (if (f.exists()) f.readText() else "") + "=== $stamp · $thread\n$trace\n"
        f.writeText(text.takeLast(MAX))
    }

    /** How many crashes are saved. */
    fun count(context: Context): Int = runCatching { file(context).readText().split("\n=== ").count { it.isNotBlank() } }.getOrDefault(0)

    /** Opens the share sheet with the device, the version and the saved crashes. */
    fun share(context: Context, version: String) {
        val body = buildString {
            appendLine("Rostomusic $version · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine()
            append(runCatching { file(context).readText() }.getOrDefault("").ifEmpty { "Aucun plantage enregistré." })
        }
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "Rostomusic $version · journal de diagnostic")
            .putExtra(Intent.EXTRA_TEXT, body)
        runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun clear(context: Context) { file(context).delete() }
}
