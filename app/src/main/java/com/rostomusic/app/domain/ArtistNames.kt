package com.rostomusic.app.domain

/**
 * The artists of a song's artist field. "Bruno Mars, Damian Marley" and "Eminem feat. Rihanna"
 * name two artists each, so each one gets the song once instead of a new "artist" per combination.
 * "&" separates artists too ("Tefihaja & Lion Hill"), as do "(feat. X)" and "[ft. X]".
 */
object ArtistNames {
    private val separators = Regex(
        """\s*(?:[,;/&]|[(\[]\s*(?:feat\.?|ft\.?|featuring)\s|\s(?:feat\.?|ft\.?|featuring|x|with)\s)\s*""",
        RegexOption.IGNORE_CASE,
    )

    /** Bands whose name holds a separator: never cut ("AC/DC" is one artist, not "AC" and "DC"). */
    private val whole = listOf(
        "AC/DC", "Earth, Wind & Fire", "Simon & Garfunkel", "Hall & Oates", "Mumford & Sons",
        "Crosby, Stills, Nash & Young", "Crosby, Stills & Nash", "Tyler, The Creator", "Florence + The Machine",
    )
    private val wholeRegex = Regex(whole.joinToString("|") { Regex.escape(it) }, RegexOption.IGNORE_CASE)
    private val placeholder = Regex("\u0000(\\d+)\u0000")

    fun split(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        val seen = HashSet<String>()
        // Each band name is set aside under a placeholder with no separator in it, then put back.
        val kept = ArrayList<String>()
        val masked = raw.replace(wholeRegex) { kept += it.value; "\u0000${kept.size - 1}\u0000" }
        return masked.split(separators)
            .map { part -> part.replace(placeholder) { kept[it.groupValues[1].toInt()] }.trim().trim('(', ')', '[', ']').trim() }
            .filter { it.isNotEmpty() && seen.add(it.lowercase()) }
    }

    /** True when [name] is one of the artists of [raw]. */
    fun has(raw: String, name: String): Boolean = split(raw).any { it.equals(name, ignoreCase = true) }
}
