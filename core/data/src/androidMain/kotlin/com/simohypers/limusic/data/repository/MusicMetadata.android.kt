package com.simohypers.limusic.data.repository

import com.landofoz.musicmeta.ArtworkSize
import com.landofoz.musicmeta.CanonicalStatus
import com.landofoz.musicmeta.EnrichmentConfig
import com.landofoz.musicmeta.EnrichmentData
import com.landofoz.musicmeta.EnrichmentEngine
import com.landofoz.musicmeta.EnrichmentRequest
import com.landofoz.musicmeta.EnrichmentType
import com.landofoz.musicmeta.albumProfile
import com.landofoz.musicmeta.artistProfile
import com.landofoz.musicmeta.cache.CacheMode
import com.landofoz.musicmeta.okhttp.OkHttpEnrichmentClient
import com.landofoz.musicmeta.trackProfile
import com.simohypers.limusic.domain.data.model.browse.album.AlbumBrowse
import com.simohypers.limusic.domain.data.model.browse.artist.ArtistBrowse
import com.simohypers.limusic.domain.data.model.searchResult.songs.Thumbnail
import com.simohypers.limusic.lyrics.LyricsQuery
import com.simohypers.limusic.lyrics.domain.Lyrics
import com.simohypers.limusic.lyrics.parseProviderSyncedLyrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

internal actual object MusicMetadata {
    private const val USER_AGENT = "LiMusic/1.1 (https://github.com/16yjo/KLB)"
    private const val LOOKUP_BUDGET_MS = 7_000L

    private val engine by lazy {
        val http = OkHttpClient.Builder()
            .callTimeout(3, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
        EnrichmentEngine.Builder()
            .config(EnrichmentConfig(
                userAgent = USER_AGENT,
                enrichTimeoutMs = 3_000L,
                cacheMode = CacheMode.STALE_IF_ERROR,
                radioLimit = 10,
            ))
            .httpClient(OkHttpEnrichmentClient(http, USER_AGENT, maxAttempts = 1))
            .withDefaultProviders()
            .build()
    }

    actual suspend fun album(value: AlbumBrowse): AlbumBrowse = lookup {
        val artist = value.artists.firstOrNull()?.name.orEmpty()
        if (artist.isBlank()) return@lookup null
        for ((title, name) in queries(value.title, artist)) {
            val profile = engine.albumProfile(title, name, types = setOf(EnrichmentType.ALBUM_ART, EnrichmentType.RELEASE_DATE))
            if (profile.canonicalStatus == CanonicalStatus.AMBIGUOUS) continue
            val cover = profile.artwork?.hdThumbnail()
            val year = value.year?.takeIf { it.isNotBlank() }
                ?: profile.releaseDate?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) }
            if (cover != null || year != value.year) {
                return@lookup value.copy(
                    thumbnails = cover?.let(::listOf) ?: value.thumbnails,
                    year = year,
                )
            }
        }
        null
    } ?: value

    actual suspend fun artist(value: ArtistBrowse): ArtistBrowse = lookup {
        for (name in musicNameVariants(value.name)) {
            val profile = engine.artistProfile(name, types = setOf(EnrichmentType.ARTIST_PHOTO))
            if (profile.canonicalStatus == CanonicalStatus.AMBIGUOUS) continue
            val photo = profile.photo?.hdThumbnail() ?: continue
            return@lookup value.copy(thumbnails = listOf(photo))
        }
        null
    } ?: value

    actual suspend fun syncedLyrics(query: LyricsQuery): Lyrics? = lookup {
        val duration = query.durationSeconds?.takeIf { it > 0 } ?: return@lookup null
        for ((title, artist) in queries(query.title, query.artist)) {
            val request = EnrichmentRequest.forTrack(title, artist, query.album, durationMs = duration * 1_000L)
            val results = engine.enrich(request, setOf(EnrichmentType.LYRICS_SYNCED))
            val synced = results.lyrics()?.syncedLyrics?.takeIf(String::isNotBlank) ?: continue
            parseProviderSyncedLyrics(synced)?.let { return@lookup it }
        }
        null
    }

    actual suspend fun recommendations(title: String, artist: String, album: String?): List<Pair<String, String>> = lookup {
        for ((track, name) in queries(title, artist)) {
            val profile = engine.trackProfile(track, name, album, types = setOf(EnrichmentType.SIMILAR_TRACKS))
            val similar = profile.similarTracks?.tracks.orEmpty()
            if (similar.isNotEmpty()) return@lookup similar.take(6).map { it.title to it.artist }
        }
        null
    }.orEmpty()

    private fun queries(title: String, artist: String): List<Pair<String, String>> {
        val titles = musicNameVariants(title)
        val artists = musicNameVariants(artist)
        return (titles.zip(artists) + titles.flatMap { track -> artists.map { track to it } }).distinct()
    }

    private fun EnrichmentData.Artwork.hdThumbnail(): Thumbnail? {
        val candidates = sizes.orEmpty() + ArtworkSize(url, width, height) +
            alternatives.orEmpty().flatMap { it.sizes.orEmpty() }
        return candidates.mapNotNull { size ->
            val nominal = size.label?.toIntOrNull() ?: 0
            val width = size.width ?: nominal
            val height = size.height ?: nominal
            if (size.url.startsWith("https://") && minOf(width, height) >= 500) {
                Thumbnail(height, size.url, width)
            } else {
                null
            }
        }.maxByOrNull { minOf(it.width, it.height) }
    }

    private suspend fun <T> lookup(block: suspend () -> T?): T? =
        try {
            withTimeoutOrNull(LOOKUP_BUDGET_MS) { block() }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
}
