package com.sudiplun.notes.sync

import com.sudiplun.notes.core.ItemType
import com.sudiplun.notes.core.MediaDurations
import com.sudiplun.notes.core.MediaProbe
import com.sudiplun.notes.core.MimeTypes
import com.sudiplun.notes.core.PlatformMediaProbe
import com.sudiplun.notes.crypto.Sha256

data class PreparedMedia(
    val path: String,
    val fileName: String,
    val title: String,
    val size: Long,
    val mime: String,
    val type: ItemType,
    val thumbnail: ByteArray?,
    val aspect: Double? = null,
    val durationSeconds: Long? = null,
) {
    val duration: String?
        get() = durationSeconds?.let(MediaDurations::format)
}

class MediaFileIntake(
    private val mediaPaths: LocalMediaPaths,
    private val files: LocalFileSystem,
    private val thumbnails: (ByteArray) -> ByteArray? = { null },
    private val probe: MediaProbe = PlatformMediaProbe,
) {
    suspend fun recordingPath(fileName: String): String = mediaPaths.filePath("audio", fileName)

    suspend fun discardRecording(path: String) {
        files.delete(path)
    }

    suspend fun prepare(sourcePath: String, displayName: String? = null): PreparedMedia? {
        val bytes = files.read(sourcePath) ?: return null
        val title = displayName?.takeIf { it.isNotBlank() } ?: sourcePath.substringAfterLast('/')
        val mime = MimeTypes.fromName(title) ?: MimeTypes.UNKNOWN
        val extension = MimeTypes.extension(title)
        val fileName =
            Sha256.hex(Sha256.hash(bytes)) + if (extension.isEmpty()) "" else ".$extension"
        val path = mediaPaths.filePath(MimeTypes.directory(mime), fileName)
        if (!files.exists(path)) files.write(path, bytes)
        val type =
            when {
                MimeTypes.isImage(mime) -> ItemType.IMAGE
                MimeTypes.isVideo(mime) -> ItemType.VIDEO
                MimeTypes.isAudio(mime) -> ItemType.AUDIO
                else -> ItemType.DOCUMENT
            }
        val video = if (type == ItemType.VIDEO) probe.video(path) else null
        val audioDuration =
            if (type == ItemType.AUDIO) {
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
            thumbnail =
                when (type) {
                    ItemType.IMAGE -> thumbnails(bytes)
                    ItemType.VIDEO -> video?.thumbnail
                    else -> null
                },
            aspect = video?.aspect,
            durationSeconds = video?.durationSeconds ?: audioDuration,
        )
    }
}
