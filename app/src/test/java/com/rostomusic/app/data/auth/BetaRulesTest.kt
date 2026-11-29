package com.rostomusic.app.data.auth

import com.rostomusic.app.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BetaRulesTest {
    @Test
    fun onlyGoogleYahooMicrosoftAddresses() {
        listOf("a@gmail.com", " B@Yahoo.fr ", "c@outlook.com", "d@hotmail.fr", "e@live.com").forEach { assertTrue(it, AuthRepository.allowed(it)) }
        listOf("a@proton.me", "b@gmail.com.evil.io", "c@entreprise.mg", "gmail.com", "").forEach { assertFalse(it, AuthRepository.allowed(it)) }
    }

    @Test
    fun betaEndsOnChristmas2026() {
        // 25 Dec 2026 23:59:59 in Madagascar (UTC+3).
        assertEquals(1798232399000L, BuildConfig.BETA_SEAL xor 0x5A17C3E9B2D40F61L)
    }
}
