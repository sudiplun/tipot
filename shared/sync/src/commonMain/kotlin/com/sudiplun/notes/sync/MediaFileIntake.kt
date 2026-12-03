package com.sudiplun.notes.sync

import com.sudiplun.notes.core.ItemType
import com.sudiplun.notes.core.MimeTypes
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
    /** [ItemType.IMAGE] for an image MIME type, else [ItemType.DOCUMENT]. */
    val type: ItemType,
    /** The 200 px PNG preview, only for images. */
    val thumbnail: ByteArray?,
)

/**
 * Port of `processAndGetFileAttributes` + the image branch of
 * `PageItems.processFiles`: the picked file is named after its SHA-256 hash,
 * copied into the media directory (once; the hash makes it a no-op for a file
 * that is already there), and an image also gets the 200 px PNG thumbnail.
 *
 * Flutter reads Dart's `mime` package for the type and `image` for the
 * thumbnail; [thumbnails] is the platform seam for the latter, so this class is
 * testable without a display.
 */
class MediaFileIntake(
    private val mediaPaths: LocalMediaPaths,
    private val files: LocalFileSystem,
    private val thumbnails: (ByteArray) -> ByteArray? = { null },
) {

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
        val image = MimeTypes.isImage(mime)
        return PreparedMedia(
            path = path,
            fileName = fileName,
            title = title,
            size = bytes.size.toLong(),
            mime = mime,
            type = if (image) ItemType.IMAGE else ItemType.DOCUMENT,
            thumbnail = if (image) thumbnails(bytes) else null,
        )
    }
}
