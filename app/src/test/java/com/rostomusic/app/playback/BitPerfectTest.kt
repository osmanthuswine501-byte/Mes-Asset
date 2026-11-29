package com.rostomusic.app.playback

import android.media.AudioFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BitPerfectTest {
    @Test
    fun narrowestLosslessEncodingFirst() {
        assertEquals(AudioFormat.ENCODING_PCM_16BIT, BitPerfect.encodings(16).first())
        assertEquals(AudioFormat.ENCODING_PCM_24BIT_PACKED, BitPerfect.encodings(24).first())
        assertTrue(AudioFormat.ENCODING_PCM_16BIT !in BitPerfect.encodings(24))
        assertTrue(BitPerfect.encodings(32).isEmpty())
    }

    @Test
    fun rateLabels() {
        assertEquals("96 kHz", BitPerfect.formatRate(96_000))
        assertEquals("44,1 kHz", BitPerfect.formatRate(44_100))
    }
}

class PlayerDetailTest {
    private fun d(bits: Int = 0, rate: Int = 0) = com.rostomusic.app.domain.AudioQuality.playerDetail(bits, rate)

    @org.junit.Test
    fun bitsElseRate() {
        org.junit.Assert.assertEquals("24 bits", d(24, 96_000))
        org.junit.Assert.assertEquals("16 bits", d(16, 44_100))
        org.junit.Assert.assertEquals("44,1 kHz", d(0, 44_100))
        org.junit.Assert.assertEquals("48 kHz", d(32, 48_000))
        org.junit.Assert.assertEquals("", d(0, 0))
    }
}
