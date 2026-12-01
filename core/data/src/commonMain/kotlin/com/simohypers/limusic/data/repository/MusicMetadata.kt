package com.simohypers.limusic.data.repository

import com.simohypers.limusic.domain.data.model.browse.album.AlbumBrowse
import com.simohypers.limusic.domain.data.model.browse.artist.ArtistBrowse
import com.simohypers.limusic.lyrics.LyricsQuery
import com.simohypers.limusic.lyrics.domain.Lyrics

internal expect object MusicMetadata {
    suspend fun album(value: AlbumBrowse): AlbumBrowse
    suspend fun artist(value: ArtistBrowse): ArtistBrowse
    suspend fun syncedLyrics(query: LyricsQuery): Lyrics?
    suspend fun recommendations(title: String, artist: String, album: String?): List<Pair<String, String>>
}

private val bilingualSeparators = Regex("""[|/()\[\]–—]+""")

internal fun musicNameVariants(value: String): List<String> {
    fun String.hasArabic() = any { it in '\u0600'..'\u06ff' }
    fun String.hasLatin() = any { it in 'A'..'Z' || it in 'a'..'z' }
    val bilingual = value.hasArabic() && value.hasLatin()
    return buildList {
        add(value.trim())
        if (bilingual) {
            addAll(value.split(bilingualSeparators).map(String::trim).filter { it.hasArabic() != it.hasLatin() })
        }
    }.filter(String::isNotBlank).distinct().take(3)
}

private val arabicMarks = Regex("[\u0610-\u061a\u0640\u064b-\u065f\u0670\u06d6-\u06ed]")
private val nameSeparators = Regex("[^\\p{L}\\p{N}]+")

internal fun musicNameKey(value: String): String =
    value.lowercase()
        .replace(arabicMarks, "")
        .replace(Regex("[أإآٱ]"), "ا")
        .replace('ى', 'ي')
        .replace(nameSeparators, " ")
        .trim()

internal fun musicNamesMatch(first: String, second: String): Boolean {
    val target = musicNameVariants(first).map(::musicNameKey).filter(String::isNotEmpty).toSet()
    return musicNameVariants(second).any { musicNameKey(it) in target }
}
