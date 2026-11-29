package com.rostomusic.app.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import com.rostomusic.app.core.diag.DebugLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bit-perfect playback to a USB DAC (Android 14 and later, when the phone's maker allows it): the USB
 * output is set to each song's own sample rate and bit depth, and Android sends the samples unchanged,
 * with no resampling, mixing, volume or effects.
 */
@Singleton
class BitPerfect @Inject constructor(@ApplicationContext context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var dac: AudioDeviceInfo? = null

    /** Why bit-perfect cannot be used here, shown under the setting. */
    enum class Missing { ANDROID_14, USB_DAC, PHONE }

    private val _missing = MutableStateFlow<Missing?>(Missing.USB_DAC)
    /** Null when a compatible DAC is plugged in. */
    val missing: StateFlow<Missing?> = _missing

    private val _supported = MutableStateFlow(false)
    /** A USB DAC that accepts bit-perfect playback is plugged in. */
    val supported: StateFlow<Boolean> = _supported

    private val _active = MutableStateFlow<String?>(null)
    /** The format sent unchanged right now, e.g. "96 kHz · 24 bits"; null when not bit-perfect. */
    val active: StateFlow<String?> = _active

    init {
        runCatching {
            audio.registerAudioDeviceCallback(object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = refresh()
                override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = refresh()
            }, Handler(Looper.getMainLooper()))
        }
        refresh()
    }

    fun refresh() {
        dac = if (Build.VERSION.SDK_INT >= 34) findDac() else null
        _supported.value = dac != null
        _missing.value = when {
            Build.VERSION.SDK_INT < 34 -> Missing.ANDROID_14
            dac != null -> null
            usbPlugged() -> Missing.PHONE
            else -> Missing.USB_DAC
        }
        if (dac == null) _active.value = null
    }

    /**
     * Sets the DAC to [sampleRate] Hz, [channels] channels and [bits] bits. The player sends float samples
     * here, which carry 16 or 24-bit samples exactly, so the DAC receives the file's own values.
     * Returns false when the DAC or the phone does not offer that format.
     */
    fun apply(sampleRate: Int, channels: Int, bits: Int): Boolean {
        val d = dac
        if (Build.VERSION.SDK_INT < 34 || d == null) {
            _active.value = null
            return false
        }
        return set(d, sampleRate, channels, bits)
    }

    fun clear() {
        val d = dac
        if (Build.VERSION.SDK_INT >= 34 && d != null) runCatching { audio.clearPreferredMixerAttributes(MEDIA, d) }
        _active.value = null
    }

    @RequiresApi(34)
    private fun set(d: AudioDeviceInfo, sampleRate: Int, channels: Int, bits: Int): Boolean {
        val label = "${formatRate(sampleRate)} · $bits bits"
        val modes = modes(d).filter { it.format.sampleRate == sampleRate && it.format.channelCount == channels }
        // The file's own width first, then wider ones, which hold its samples unchanged.
        val pick = encodings(bits).firstNotNullOfOrNull { enc -> modes.firstOrNull { it.format.encoding == enc } }
        val ok = pick != null && runCatching { audio.setPreferredMixerAttributes(MEDIA, d, pick) }.getOrDefault(false)
        if (!ok) runCatching { audio.clearPreferredMixerAttributes(MEDIA, d) }
        val was = _active.value
        _active.value = if (ok) label else null
        if (ok && was != label) DebugLog.log(DebugLog.Cat.PLAYBACK, "Bit-perfect actif : $label")
        if (!ok) DebugLog.log(DebugLog.Cat.PLAYBACK, "Bit-perfect refusé : $label (${when { bits > 24 -> "32 bits non pris en charge"; pick == null -> "format non proposé par le DAC"; else -> "refusé par le téléphone" }})")
        return ok
    }

    private fun usbPlugged(): Boolean = runCatching {
        audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET }
    }.getOrDefault(false)

    @RequiresApi(34)
    private fun findDac(): AudioDeviceInfo? = runCatching {
        audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
            (it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET) && modes(it).isNotEmpty()
        }
    }.getOrNull()

    @RequiresApi(34)
    private fun modes(d: AudioDeviceInfo): List<AudioMixerAttributes> =
        runCatching { audio.getSupportedMixerAttributes(d) }.getOrDefault(emptyList())
            .filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }

    companion object {
        private val MEDIA: AudioAttributes by lazy {
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        }

        /** Output encodings that keep a [bits]-bit sample unchanged, the narrowest first. */
        fun encodings(bits: Int): List<Int> = when {
            bits <= 16 -> listOf(AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_PCM_24BIT_PACKED, AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT)
            bits <= 24 -> listOf(AudioFormat.ENCODING_PCM_24BIT_PACKED, AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT)
            // shortcut: the player's float samples hold at most 24 bits exactly; 32-bit files are not bit-perfect yet.
            else -> emptyList()
        }

        fun formatRate(hz: Int): String = if (hz % 1000 == 0) "${hz / 1000} kHz" else "%.1f kHz".format(java.util.Locale.FRANCE, hz / 1000f)
    }
}
