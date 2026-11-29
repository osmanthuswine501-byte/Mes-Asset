package com.rostomusic.app.core.beta

import android.content.Context
import com.rostomusic.app.BuildConfig
import java.net.HttpURLConnection
import java.net.URL

/**
 * Beta limits: the beta stops for good after its end date, and an account not checked online for
 * [OFFLINE_LIMIT] must go online again. Time only moves forward here: the latest time ever seen (phone
 * clock or a server's) is kept, so setting the phone clock back unlocks nothing.
 */
object BetaGuard {
    // The screen tests (Robolectric) run with no limits.
    private val active = android.os.Build.FINGERPRINT != "robolectric"
    // The end date (25 Dec 2026 23:59:59, UTC+3) is kept masked, never as a plain number in the app.
    private const val MASK = 0x5A17C3E9B2D40F61L
    private val end: Long get() = BuildConfig.BETA_SEAL xor MASK
    const val OFFLINE_LIMIT = 7L * 24 * 60 * 60 * 1000

    private fun prefs(context: Context) = context.getSharedPreferences("rosto_state", Context.MODE_PRIVATE)

    /** The latest time ever seen; also records [now] when it is later. */
    private fun latest(context: Context, now: Long = System.currentTimeMillis()): Long {
        val p = prefs(context)
        val seen = maxOf(now, p.getLong("t", 0L))
        if (seen != p.getLong("t", 0L)) p.edit().putLong("t", seen).apply()
        return seen
    }

    fun ended(context: Context): Boolean = active && latest(context) > end

    /** True when the account was last checked online more than [OFFLINE_LIMIT] ago. */
    fun offlineTooLong(context: Context): Boolean {
        if (!active) return false
        val p = prefs(context)
        var checked = p.getLong("c", 0L)
        // Signed in before this rule existed: the count starts now.
        if (checked == 0L) checked = latest(context).also { p.edit().putLong("c", it).apply() }
        return latest(context) - checked > OFFLINE_LIMIT
    }

    /** The account was just confirmed by the server. */
    fun markChecked(context: Context) {
        prefs(context).edit().putLong("c", latest(context)).apply()
    }

    fun forgetCheck(context: Context) {
        prefs(context).edit().remove("c").apply()
    }

    /** Takes the time from a server's Date header, so a phone clock set back is caught. Call off the main thread. */
    fun syncServerTime(context: Context) {
        runCatching {
            val conn = URL("https://www.google.com/generate_204").openConnection() as HttpURLConnection
            conn.connectTimeout = 5_000
            conn.readTimeout = 5_000
            try {
                conn.responseCode
                val date = conn.date
                if (date > 0) latest(context, date)
            } finally {
                conn.disconnect()
            }
        }
    }
}
