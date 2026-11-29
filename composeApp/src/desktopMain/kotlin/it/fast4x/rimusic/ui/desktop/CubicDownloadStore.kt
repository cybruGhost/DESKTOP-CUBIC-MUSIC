package app.it.fast4x.rimusic.ui.desktop

import app.it.fast4x.rimusic.net.CubicRangeTransfer
import database.entities.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.io.RandomAccessFile
import java.awt.Desktop
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal object CubicDownloadStore {
    private val mediaExtensions = setOf("m4a", "mp3", "mp4", "webm", "ogg", "opus")
    val directory: File by lazy {
        File(System.getProperty("user.home"), "Music/Cubic Music/Downloads").apply { mkdirs() }
    }

    fun downloadedFiles(): List<File> = directory.listFiles()
        .orEmpty()
        .filter { it.isFile && it.extension.lowercase() in mediaExtensions && isMarkedComplete(it) }
        .sortedByDescending(File::lastModified)

    fun downloadedSongIds(): Set<String> = downloadedFiles()
        .mapNotNull { it.name.substringBeforeLast('.').takeIf(String::isNotBlank) }
        .toSet()

    fun localFile(songId: String): File? =
        directory.listFiles()
            .orEmpty()
            .firstOrNull { it.isFile && it.extension.lowercase() in mediaExtensions &&
                it.name.substringBeforeLast('.') == safeId(songId) && isMarkedComplete(it) }

    fun reveal(songId: String): Boolean {
        val file = localFile(songId) ?: return false
        return reveal(file)
    }

    fun reveal(file: File): Boolean {
        if (!file.isFile) return false
        return runCatching {
            if (System.getProperty("os.name").contains("Windows", ignoreCase = true)) {
                ProcessBuilder("explorer.exe", "/select,${file.absolutePath}").start()
            } else {
                Desktop.getDesktop().open(file.parentFile ?: directory)
            }
        }.isSuccess
    }

    fun delete(file: File): Boolean = runCatching {
        val canonical = file.canonicalFile
        if (canonical.parentFile != directory.canonicalFile || !canonical.isFile || !canonical.delete()) return@runCatching false
        completionMarker(canonical).delete()
        true
    }.getOrDefault(false)

    fun clear() {
        directory.listFiles().orEmpty().filter(File::isFile).forEach(File::delete)
    }

    suspend fun download(
        client: OkHttpClient,
        song: Song,
        streamUrl: String,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            directory.mkdirs()
            val partial = File(directory, "${safeId(song.id)}.part")
            var responseMime = ""
            val copied = partial.outputStream().buffered().use { output ->
                CubicRangeTransfer.copy(client, streamUrl, output, onProgress = { copied, total ->
                    if (total > 0) onProgress((copied.toFloat() / total).coerceIn(0f, 1f))
                }, onContentType = { mime -> if (mime.isNotBlank()) responseMime = mime })
            }
            check(copied > 0L) { "The download returned no media bytes." }
            check(isValidMediaFile(partial)) { "The downloaded file failed media validation." }
            val url = streamUrl.toHttpUrlOrNull()
            val mime = responseMime.substringBefore(';').ifBlank { url?.queryParameter("mime").orEmpty() }
            val path = url?.encodedPath.orEmpty().lowercase()
            val extension = when {
                mime.equals("audio/mpeg", ignoreCase = true) || path.endsWith(".mp3") ||
                    url?.queryParameter("f").equals("mp3", ignoreCase = true) || isMp3File(partial) -> "mp3"
                mime.contains("webm", ignoreCase = true) || isFileHeader(partial, byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())) -> "webm"
                mime.contains("ogg", ignoreCase = true) || mime.contains("opus", ignoreCase = true) ||
                    isFileHeader(partial, "OggS".toByteArray(Charsets.US_ASCII)) -> "ogg"
                mime.contains("video/mp4", ignoreCase = true) -> "mp4"
                else -> "m4a"
            }
            val destination = File(directory, "${safeId(song.id)}.$extension")
            runCatching {
                Files.move(partial.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            }.recoverCatching {
                Files.move(partial.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }.getOrThrow()
            completionMarker(destination).writeText("Cubic Music complete\n$copied\n")
            directory.listFiles().orEmpty()
                .filter { it.isFile && it.extension.lowercase() in mediaExtensions && it.nameWithoutExtension == safeId(song.id) && it != destination }
                .forEach { old -> old.delete(); completionMarker(old).delete() }
            onProgress(1f)
            destination
        }.onFailure { partialFile(song.id).delete() }
    }

    private fun partialFile(songId: String) = File(directory, "${safeId(songId)}.part")

    private fun completionMarker(file: File): File = File(file.parentFile, file.name + ".complete")

    private fun isMarkedComplete(file: File): Boolean =
        completionMarker(file).isFile && isValidMediaFile(file)

    /** Container-level validation prevents half responses and HTML/JSON error payloads from
     * appearing as playable downloads. */
    private fun isValidMediaFile(file: File): Boolean = runCatching {
        if (!file.isFile || file.length() < 32L) return@runCatching false
        RandomAccessFile(file, "r").use { input ->
            val header = ByteArray(12)
            input.readFully(header)
            val isMp4 = String(header, 4, 4, Charsets.US_ASCII) == "ftyp"
            if (!isMp4) {
                val isWebm = header[0] == 0x1A.toByte() && header[1] == 0x45.toByte() && header[2] == 0xDF.toByte() && header[3] == 0xA3.toByte()
                val isOgg = String(header, 0, 4, Charsets.US_ASCII) == "OggS"
                return@use isWebm || isOgg || isMp3(input, header)
            }

            var offset = 0L
            var hasMdat = false
            var hasMovie = false
            var hasAudio = false
            val length = input.length()
            while (offset + 8L <= length) {
                input.seek(offset)
                val size32 = input.readInt().toLong() and 0xFFFF_FFFFL
                val typeBytes = ByteArray(4)
                input.readFully(typeBytes)
                val type = String(typeBytes, Charsets.US_ASCII)
                val headerSize: Long
                val boxSize: Long
                if (size32 == 1L) {
                    boxSize = input.readLong()
                    headerSize = 16L
                } else if (size32 == 0L) {
                    boxSize = length - offset
                    headerSize = 8L
                } else {
                    boxSize = size32
                    headerSize = 8L
                }
                if (boxSize < headerSize || offset + boxSize > length) return@use false
                if (type == "mdat") hasMdat = true
                if (type == "moov" || type == "moof") hasMovie = true
                if (type == "moov") hasAudio = hasAudio || containsAudioTrack(input, offset + headerSize, offset + boxSize)
                offset += boxSize
                if (size32 == 0L) break
            }
            offset == length && hasMdat && hasMovie && hasAudio
        }
    }.getOrDefault(false)

    private fun isMp3(input: RandomAccessFile, header: ByteArray): Boolean {
        var offset = 0L
        if (header[0] == 'I'.code.toByte() && header[1] == 'D'.code.toByte() && header[2] == '3'.code.toByte()) {
            if (header.size < 10) return false
            val tagSize = ((header[6].toInt() and 0x7F) shl 21) or
                ((header[7].toInt() and 0x7F) shl 14) or
                ((header[8].toInt() and 0x7F) shl 7) or
                (header[9].toInt() and 0x7F)
            offset = 10L + tagSize
            if (offset >= input.length()) return false
        }
        val maxOffset = minOf(input.length() - 4L, offset + 64L * 1024L)
        while (offset <= maxOffset) {
            input.seek(offset)
            val frame = input.readInt()
            val sync = (frame ushr 21) and 0x7FF == 0x7FF
            val layer = (frame ushr 17) and 0x3
            val bitrate = (frame ushr 12) and 0xF
            val sampleRate = (frame ushr 10) and 0x3
            if (sync && layer != 0 && bitrate != 0 && bitrate != 0xF && sampleRate != 3) return true
            offset++
        }
        return false
    }

    private fun isMp3File(file: File): Boolean = runCatching {
        RandomAccessFile(file, "r").use { input ->
            val header = ByteArray(12)
            input.readFully(header)
            isMp3(input, header)
        }
    }.getOrDefault(false)

    private fun isFileHeader(file: File, expected: ByteArray): Boolean = runCatching {
        RandomAccessFile(file, "r").use { input ->
            val header = ByteArray(expected.size)
            input.readFully(header)
            header.contentEquals(expected)
        }
    }.getOrDefault(false)

    private fun containsAudioTrack(input: RandomAccessFile, start: Long, end: Long): Boolean {
        var offset = start
        while (offset + 8L <= end) {
            input.seek(offset)
            val size32 = input.readInt().toLong() and 0xFFFF_FFFFL
            val typeBytes = ByteArray(4)
            input.readFully(typeBytes)
            val type = String(typeBytes, Charsets.US_ASCII)
            val headerSize = if (size32 == 1L) 16L else 8L
            val boxSize = when (size32) {
                0L -> end - offset
                1L -> input.readLong()
                else -> size32
            }
            if (boxSize < headerSize || boxSize > end - offset) return false
            if (type == "hdlr" && boxSize >= headerSize + 12L) {
                input.seek(offset + headerSize + 8L)
                val handler = ByteArray(4)
                input.readFully(handler)
                if (String(handler, Charsets.US_ASCII) == "soun") return true
            }
            if (type == "trak" || type == "mdia") {
                if (containsAudioTrack(input, offset + headerSize, offset + boxSize)) return true
            }
            offset += boxSize
        }
        return false
    }

    internal fun safeId(value: String): String = value.replace(Regex("[^A-Za-z0-9_-]"), "_")
}
