package com.rostomusic.app.data.apple

import com.rostomusic.app.data.tags.CoverChange
import com.rostomusic.app.data.tags.TagFill
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** "Compléter les infos": pairing, which rows start checked, and writing to real MP3 and FLAC files. */
@RunWith(RobolectricTestRunner::class)
class FillPlanTest {
    private fun track(id: String, name: String, no: Int, ms: Long, disc: Int = 1) =
        AppleTrack(id, name, "Artist", "Album", "Artist", no, disc, ms, "ISRC$id", "Composer $id", "Pop", "2024-07-12", false, "A1")

    private val album = AppleAlbum(
        "A1", "Album (Deluxe)", "Artist", "2024-07-12", "Pop", "Label", "℗ 2024 Label", "00602475208662", 3, false,
        "https://example.test/{w}x{h}bb.jpg",
        listOf(track("1", "One", 1, 200_000), track("2", "Two", 2, 180_000), track("3", "Three", 3, 240_000)),
    )

    @Test
    fun pairsByNumberThenTitleThenLengthNeverTwice() {
        val locals = listOf(
            Triple("One", 1001, 200_500L),        // disc 1, track 1
            Triple("Three", 0, 0L),               // no number: by title
            Triple("Something else", 0, 180_900L), // by length, but the title is not close: unpaired
            Triple("One", 1001, 200_000L),        // "One" is taken already
        )
        val paired = FillPlan.pair(locals, album)
        assertEquals("1", paired[0]?.id)
        assertEquals("3", paired[1]?.id)
        assertNull(paired[2])
        assertNull(paired[3])
    }

    @Test
    fun namesThatDifferStartUncheckedNewValuesStartChecked() {
        val current = FillField.entries.associateWith { "" } + mapOf(
            FillField.TITLE to "one", FillField.ALBUM to "Album", FillField.ARTIST to "Artist", FillField.ALBUM_ARTIST to "Artist",
            FillField.TRACK to "01", FillField.YEAR to "2024",
        )
        val t = FillTrack(1, "one", 1, 200_000, current, album.tracks[0])
        val rows = FillPlan.rows(listOf(t), album, Confidence.LIKELY).associateBy { it.field }
        // Same title in another case, same number "01" = "1", same year: not offered.
        assertNull(rows[FillField.TITLE]); assertNull(rows[FillField.TRACK]); assertNull(rows[FillField.YEAR])
        // The album is named differently on Apple: offered, but a rename stays the user's choice.
        assertFalse(rows.getValue(FillField.ALBUM).checked)
        // New information starts checked.
        assertTrue(rows.getValue(FillField.ISRC).checked)
        assertTrue(rows.getValue(FillField.LABEL).checked)
        assertEquals("00602475208662", rows.getValue(FillField.UPC).apple)
        // A doubtful match never starts checked.
        assertTrue(FillPlan.rows(listOf(t), album, Confidence.DOUBTFUL).none { it.checked })
    }

    @Test
    fun albumRowsSayVariesAndNeverCopyPerTrackValues() {
        val a = FillTrack(1, "One", 1, 200_000, mapOf(FillField.COMPOSER to "X"), album.tracks[0])
        val b = FillTrack(2, "Two", 2, 180_000, mapOf(FillField.COMPOSER to "Y"), album.tracks[1])
        val rows = FillPlan.rows(listOf(a, b), album, Confidence.EXACT).associateBy { it.field }
        assertTrue(rows.getValue(FillField.COMPOSER).varies)
        assertEquals("", rows.getValue(FillField.COMPOSER).apple) // shown as "per track"
        assertEquals("Composer 1", FillPlan.appleValue(FillField.COMPOSER, album.tracks[0], album))
        assertEquals("Composer 2", FillPlan.appleValue(FillField.COMPOSER, album.tracks[1], album))
        assertEquals("3", FillPlan.appleValue(FillField.TRACK_TOTAL, null, album))
    }

    @Test
    fun writesOnlyTheChosenFieldsToMp3AndFlac() {
        for (name in listOf("silence.mp3", "silence.flac")) {
            val file = File.createTempFile("fill", "." + name.substringAfter('.'))
            javaClass.classLoader!!.getResourceAsStream("audio/$name")!!.use { input -> file.outputStream().use { input.copyTo(it) } }
            // The file has a comment the fill must keep.
            AudioFileIO.read(file).let { af -> af.tagOrCreateAndSetDefault.setField(FieldKey.COMMENT, "keep me"); af.commit() }
            val cover = CoverChange.Set(tinyJpeg(), "image/jpeg")
            TagFill.applyFields(
                file,
                mapOf(FieldKey.ISRC to "USUG12403402", FieldKey.RECORD_LABEL to "Shady", FieldKey.BARCODE to "00602475208662", FieldKey.TRACK_TOTAL to "26"),
                cover, "[00:01.00]<00:01.00>Hello <00:01.50>world",
            )
            val tag = AudioFileIO.read(file).tag
            assertEquals(name, "USUG12403402", tag.getFirst(FieldKey.ISRC))
            assertEquals(name, "Shady", tag.getFirst(FieldKey.RECORD_LABEL))
            assertEquals(name, "00602475208662", tag.getFirst(FieldKey.BARCODE))
            assertEquals(name, "26", tag.getFirst(FieldKey.TRACK_TOTAL))
            assertEquals(name, "keep me", tag.getFirst(FieldKey.COMMENT))
            assertTrue(name, tag.getFirst(FieldKey.LYRICS).contains("Hello"))
            assertNotNull(name, tag.firstArtwork)
            file.delete()
        }
    }

    /** The smallest valid JPEG (1×1). */
    private fun tinyJpeg(): ByteArray = java.util.Base64.getDecoder().decode(
        "/9j/4AAQSkZJRgABAQEASABIAAD/2wBDAP//////////////////////////////////////////////////////////////////////////////////////wgALCAABAAEBAREA/8QAFBABAAAAAAAAAAAAAAAAAAAAAP/aAAgBAQABPxA=",
    )
}
