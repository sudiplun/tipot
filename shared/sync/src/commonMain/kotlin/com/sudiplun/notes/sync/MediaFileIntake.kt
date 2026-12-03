package com.sudiplun.notes.sync

import com.sudiplun.notes.core.ItemType
import com.sudiplun.notes.core.MediaDurations
import com.sudiplun.notes.core.MediaProbe
import com.sudiplun.notes.core.MimeTypes
import com.sudiplun.notes.core.PlatformMediaProbe
import com.sudiplun.notes.crypto.Sha256

/** A picked file already copied into the media directory. */
data class PreparedMedia(
    /** Final local path under `documentsDir/mediaDir/<mimeDirectory>/`. */
    val path: String,
    /** Content hash plus the original extension, used as the file name. */
    val fileName: String,
    /** The picked file's name, shown on the note. */
    val title: String,
    val size: Long,
    val mime: String,
    /** The note type the MIME directory selects (image/video/audio/document). */
    val type: ItemType,
    /** The 200 px PNG preview, for images and when a video frame was read. */
    val thumbnail: ByteArray?,
    /** Video width / height; null when the probe could not read the file. */
    val aspect: Double? = null,
    /** Video/audio duration seconds; null when the probe could not read it. */
    val durationSeconds: Long? = null,
) {
    /** Flutter's `mediaFileDurationFromSeconds`, or null when unknown. */
    val duration: String?
        get() = durationSeconds?.let(MediaDurations::format)
}

/**
 * Port of `processAndGetFileAttributes` + the image branch of
 * `PageItems.processFiles`: the picked file is named after its SHA-256 hash,
 * copied into the media directory (once; the hash makes it a no-op for a file
 * that is already there), and an image also gets the 200 px PNG thumbnail.
 * A video is probed for its duration, aspect and a frame thumbnail; an audio
 * file is probed for its duration.
 *
 * Flutter reads Dart's `mime` package for the type, `image` for the
 * thumbnail and `video_player`/`just_audio` for the video and audio
 * metadata; [thumbnails] and [probe] are the platform seams for those, so
 * this class is testable without a display.
 */
class MediaFileIntake(
    private val mediaPaths: LocalMediaPaths,
    private val files: LocalFileSystem,
    private val thumbnails: (ByteArray) -> ByteArray? = { null },
    private val probe: MediaProbe = PlatformMediaProbe,
) {

    /**
     * The output path of a new recording: `record` writes into the temp
     * directory, but the media directory is the one the app can always write,
     * and [prepare] copies the file to its hash name before [discardRecording].
     */
    suspend fun recordingPath(fileName: String): String =
        mediaPaths.filePath("audio", fileName)

    /** Removes the temporary recording once it is taken in or cancelled. */
    suspend fun discardRecording(path: String) {
        files.delete(path)
    }

    /** Returns null when the file cannot be read or has no known MIME type. */
    suspend fun prepare(sourcePath: String, displayName: String? = null): PreparedMedia? {
        val bytes = files.read(sourcePath) ?: return null
        val title = displayName?.takeIf { it.isNotBlank() }
            ?: sourcePath.substringAfterLast('/')
        val mime = MimeTypes.fromName(title) ?: MimeTypes.UNKNOWN
        val extension = MimeTypes.extension(title)
        val fileName = Sha256.hex(Sha256.hash(bytes)) +
            if (extension.isEmpty()) "" else ".$extension"
        val path = mediaPaths.filePath(MimeTypes.directory(mime), fileName)
        // The hash names the file: a duplicate pick keeps the existing copy.
        if (!files.exists(path)) files.write(path, bytes)
        val type = when {
            MimeTypes.isImage(mime) -> ItemType.IMAGE
            MimeTypes.isVideo(mime) -> ItemType.VIDEO
            MimeTypes.isAudio(mime) -> ItemType.AUDIO
            else -> ItemType.DOCUMENT
        }
        val video = if (type == ItemType.VIDEO) probe.video(path) else null
        val audioDuration = if (type == ItemType.AUDIO) {
            probe.audioDurationSeconds(path)
        } else {
            null
        }
        return PreparedMedia(
            path = path,
            fileName = fileName,
            title = title,
            size = bytes.size.toLong(),
            mime = mime,
            type = type,
            thumbnail = when (type) {
                ItemType.IMAGE -> thumbnails(bytes)
                ItemType.VIDEO -> video?.thumbnail
                else -> null
            },
            aspect = video?.aspect,
            durationSeconds = video?.durationSeconds ?: audioDuration,
        )
    }
}
