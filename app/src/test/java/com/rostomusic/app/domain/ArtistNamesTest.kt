package com.rostomusic.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class ArtistNamesTest {
    @Test fun commas() = assertEquals(listOf("Bruno Mars", "B.o.B", "CeeLo Green"), ArtistNames.split("Bruno Mars, B.o.B, CeeLo Green"))
    @Test fun feat() = assertEquals(listOf("Eminem", "Rihanna"), ArtistNames.split("Eminem feat. Rihanna"))
    @Test fun ft() = assertEquals(listOf("Zaho", "MC Solaar"), ArtistNames.split("Zaho ft MC Solaar"))
    @Test fun slashAndSemicolon() = assertEquals(listOf("A", "B", "C"), ArtistNames.split("A / B; C"))
    @Test fun ampersandSplits() = assertEquals(listOf("Ceasar", "Denise"), ArtistNames.split("Ceasar & Denise"))
    @Test fun mixedSeparators() = assertEquals(
        listOf("Tefihaja", "Bob Tobias", "Lion Hill", "Gaby"),
        ArtistNames.split("Tefihaja, Bob Tobias & Lion Hill (feat. Gaby)"),
    )
    @Test fun bracketFeat() = assertEquals(listOf("Drake", "Future"), ArtistNames.split("Drake [ft. Future]"))
    @Test fun wordsContainingXKept() = assertEquals(listOf("Max Romeo", "Xzibit"), ArtistNames.split("Max Romeo, Xzibit"))
    @Test fun duplicatesOnce() = assertEquals(listOf("Bruno Mars"), ArtistNames.split("Bruno Mars, bruno mars"))
    @Test fun bandNamesKeptWhole() {
        assertEquals(listOf("AC/DC"), ArtistNames.split("AC/DC"))
        assertEquals(listOf("Earth, Wind & Fire", "Ray Parker Jr."), ArtistNames.split("Earth, Wind & Fire feat. Ray Parker Jr."))
        assertEquals(listOf("ac/dc", "Bon Scott"), ArtistNames.split("ac/dc / Bon Scott"))
    }
    @Test fun empty() = assertEquals(emptyList<String>(), ArtistNames.split("  "))
    @Test fun has() {
        assertTrue(ArtistNames.has("Bruno Mars, Damian Marley", "damian marley"))
        assertFalse(ArtistNames.has("Bruno Mars", "Mars"))
    }
}
