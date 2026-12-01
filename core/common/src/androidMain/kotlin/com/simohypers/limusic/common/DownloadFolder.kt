package com.simohypers.limusic.common

import android.content.Context
import kotlinx.coroutines.flow.update
import java.io.File
import java.nio.ByteBuffer
import java.util.Base64

/**
 * Where downloads live: the app's own storage (the download cache) or a folder the user picked,
 * as audio files. The pick is a folder on this phone, so it sits in shared preferences, out of
 * DataStore and the backup zip. The index, files/audio_files.tsv, lists each song kept as a file:
 * a line per save, and a bare video id when the song's file is gone. Later lines win.
 */
object DownloadFolder {
    private lateinit var index: File

    private fun prefs(context: Context) = context.getSharedPreferences("download_folder", Context.MODE_PRIVATE)

    /** Fills [AudioFiles] from disk. Call once, at launch, before anything reads it. */
    @Synchronized
    fun load(context: Context) {
        index = context.filesDir.resolve("audio_files.tsv")
        AudioFiles.folder.value = prefs(context).getString("audio_files", null)
        val lines = if (index.exists()) index.readLines().filter { it.isNotEmpty() } else emptyList()
        val files = parse(lines)
        AudioFiles.files.value = files
        if (lines.size != files.size) index.writeText(files.entries.joinToString("") { (id, file) -> line(id, file) })
    }

    internal fun parse(lines: List<String>): Map<String, AudioFiles.AudioFile> {
        val files = LinkedHashMap<String, AudioFiles.AudioFile>()
        lines.forEach { line ->
            val parts = line.split('\t')
            if (parts.size == 4) {
                files[parts[0]] = AudioFiles.AudioFile(parts[1], parts[2], parts[3].toLongOrNull() ?: 0L)
            } else {
                files.remove(parts[0])
            }
        }
        return files
    }

    /** Downloads go into the folder at [uri] from now on, or back into the app's storage with null. */
    fun pick(
        context: Context,
        uri: String?,
    ) {
        prefs(context).edit().putString("audio_files", uri).commit()
        AudioFiles.folder.value = uri
    }

    @Synchronized
    fun record(
        videoId: String,
        file: AudioFiles.AudioFile,
    ) {
        index.appendText(line(videoId, file))
        AudioFiles.files.update { it + (videoId to file) }
    }

    @Synchronized
    fun forget(videoIds: Collection<String>) {
        index.appendText(videoIds.joinToString("") { "$it\n" })
        AudioFiles.files.update { it - videoIds.toSet() }
    }

    // File names can't hold a tab or a newline (AudioFiles.name), and a uri is percent-encoded.
    private fun line(
        videoId: String,
        file: AudioFiles.AudioFile,
    ) = "$videoId\t${file.name}\t${file.uri}\t${file.bytes}\n"

    /**
     * An Ogg file's cover: a FLAC picture block in a METADATA_BLOCK_PICTURE comment, base64.
     * The bundled ffmpeg 6.0 can't attach a picture to Ogg itself.
     */
    fun opusCoverTag(
        jpeg: ByteArray,
        width: Int,
        height: Int,
    ): String {
        val mime = "image/jpeg".toByteArray()
        val block =
            ByteBuffer
                .allocate(32 + mime.size + jpeg.size)
                .putInt(3) // front cover
                .putInt(mime.size)
                .put(mime)
                .putInt(0) // no description
                .putInt(width)
                .putInt(height)
                .putInt(24)
                .putInt(0)
                .putInt(jpeg.size)
                .put(jpeg)
        return Base64.getEncoder().encodeToString(block.array())
    }
}
