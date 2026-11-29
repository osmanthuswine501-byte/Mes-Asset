package com.rostomusic.app.data.apple

import org.jaudiotagger.tag.FieldKey

/** The groups of "Compléter les infos", as in Mornye's re-enrich. */
enum class FillGroup { BASIC, TRACK, RELEASE }

/** One tag that can be filled from Apple, and whether it differs per song (never copied between songs). */
enum class FillField(val key: FieldKey, val group: FillGroup, val perTrack: Boolean, val identity: Boolean = false) {
    TITLE(FieldKey.TITLE, FillGroup.BASIC, perTrack = true, identity = true),
    ARTIST(FieldKey.ARTIST, FillGroup.BASIC, perTrack = true, identity = true),
    ALBUM(FieldKey.ALBUM, FillGroup.BASIC, perTrack = false, identity = true),
    ALBUM_ARTIST(FieldKey.ALBUM_ARTIST, FillGroup.BASIC, perTrack = false, identity = true),
    TRACK(FieldKey.TRACK, FillGroup.TRACK, perTrack = true),
    TRACK_TOTAL(FieldKey.TRACK_TOTAL, FillGroup.TRACK, perTrack = false),
    DISC(FieldKey.DISC_NO, FillGroup.TRACK, perTrack = true),
    DISC_TOTAL(FieldKey.DISC_TOTAL, FillGroup.TRACK, perTrack = false),
    COMPOSER(FieldKey.COMPOSER, FillGroup.TRACK, perTrack = true),
    ISRC(FieldKey.ISRC, FillGroup.TRACK, perTrack = true),
    YEAR(FieldKey.YEAR, FillGroup.RELEASE, perTrack = false),
    GENRE(FieldKey.GENRE, FillGroup.RELEASE, perTrack = false),
    LABEL(FieldKey.RECORD_LABEL, FillGroup.RELEASE, perTrack = false),
    COPYRIGHT(FieldKey.COPYRIGHT, FillGroup.RELEASE, perTrack = false),
    UPC(FieldKey.BARCODE, FillGroup.RELEASE, perTrack = false),
}

/** A local song, what its tags say now, and the Apple song it was paired with (null: none found). */
data class FillTrack(
    val songId: Long,
    val title: String,
    val trackNumber: Int,
    val durationMs: Long,
    val current: Map<FillField, String>,
    val apple: AppleTrack?,
)

/** One field row: the value now (or "several" when the songs differ), Apple's, and whether it starts checked. */
data class FillRow(val field: FillField, val current: String, val varies: Boolean, val apple: String, val checked: Boolean)

/**
 * The pure part of "Compléter les infos": pairs local songs with Apple's, and works out which fields
 * to offer and which start checked. Nothing here writes or reaches the network.
 */
object FillPlan {
    /**
     * Pairs each local song with an Apple song of [album]: same disc and number with a length within
     * 5 s, else the same title, else the closest length within 3 s with a close title. One Apple song
     * is never given to two local songs.
     */
    fun pair(locals: List<Triple<String, Int, Long>>, album: AppleAlbum): List<AppleTrack?> {
        val used = HashSet<String>()
        fun take(t: AppleTrack?) = t?.takeIf { used.add(it.id) }
        return locals.map { (title, number, duration) ->
            val disc = number / 1000
            val no = number % 1000
            val byNumber = album.tracks.firstOrNull {
                it.id !in used && it.trackNumber == no && (disc == 0 || it.discNumber == disc) &&
                    (duration <= 0 || kotlin.math.abs(it.durationMs - duration) <= 5000)
            }
            take(byNumber)
                ?: take(album.tracks.firstOrNull { it.id !in used && Match.key(it.name) == Match.key(title) })
                ?: take(album.tracks.filter { it.id !in used && duration > 0 && kotlin.math.abs(it.durationMs - duration) <= 3000 }
                    .firstOrNull { Match.albumNameClose(it.name, title) })
        }
    }

    /** Apple's value of [field] for one song of [album]. */
    fun appleValue(field: FillField, t: AppleTrack?, album: AppleAlbum?): String = when (field) {
        FillField.TITLE -> t?.name.orEmpty()
        FillField.ARTIST -> t?.artist.orEmpty()
        FillField.ALBUM -> album?.name ?: t?.albumName.orEmpty()
        FillField.ALBUM_ARTIST -> album?.artist ?: t?.albumArtist.orEmpty()
        FillField.TRACK -> t?.trackNumber?.takeIf { it > 0 }?.toString().orEmpty()
        FillField.TRACK_TOTAL -> album?.trackCount?.takeIf { it > 0 }?.toString().orEmpty()
        FillField.DISC -> t?.discNumber?.takeIf { it > 0 }?.toString().orEmpty()
        FillField.DISC_TOTAL -> album?.takeIf { it.tracks.isNotEmpty() }?.discCount?.toString().orEmpty()
        FillField.COMPOSER -> t?.composer.orEmpty()
        FillField.ISRC -> t?.isrc.orEmpty()
        FillField.YEAR -> (album?.releaseDate?.takeIf { it.isNotEmpty() } ?: t?.releaseDate.orEmpty()).take(4)
        FillField.GENRE -> album?.genre?.takeIf { it.isNotEmpty() } ?: t?.genre.orEmpty()
        FillField.LABEL -> album?.label.orEmpty()
        FillField.COPYRIGHT -> album?.copyright.orEmpty()
        FillField.UPC -> album?.upc.orEmpty()
    }

    /**
     * The rows to show. A row starts checked when Apple has a value that is new to the file; names
     * (title, artist, album, album artist) that already differ start unchecked, so a rename is always
     * the user's choice. Nothing starts checked for a doubtful match.
     */
    fun rows(tracks: List<FillTrack>, album: AppleAlbum?, confidence: Confidence): List<FillRow> =
        FillField.entries.mapNotNull { f ->
            val paired = tracks.filter { it.apple != null }
            if (paired.isEmpty()) return@mapNotNull null
            val apples = paired.map { appleValue(f, it.apple, album) }
            val apple = if (f.perTrack && tracks.size > 1) "" else apples.first()
            if (apples.all { it.isBlank() }) return@mapNotNull null
            val currents = paired.map { it.current[f].orEmpty() }
            val varies = currents.distinct().size > 1
            val current = if (varies) "" else currents.first()
            val differs = paired.indices.any { i -> apples[i].isNotBlank() && !same(f, currents[i], apples[i]) }
            if (!differs) return@mapNotNull null
            val blank = currents.all { it.isBlank() }
            val checked = confidence != Confidence.DOUBTFUL && (!f.identity || blank)
            FillRow(f, current, varies, apple, checked)
        }

    /** Equal for a tag reader: "3" and "03", "3/12" and "3", the same text in any case. */
    fun same(f: FillField, a: String, b: String): Boolean = when (f) {
        FillField.TRACK, FillField.DISC, FillField.TRACK_TOTAL, FillField.DISC_TOTAL ->
            a.substringBefore('/').trim().toIntOrNull() == b.substringBefore('/').trim().toIntOrNull()
        FillField.YEAR -> a.take(4) == b.take(4)
        FillField.UPC -> a.trimStart('0') == b.trimStart('0')
        else -> a.trim().equals(b.trim(), ignoreCase = true)
    }
}
