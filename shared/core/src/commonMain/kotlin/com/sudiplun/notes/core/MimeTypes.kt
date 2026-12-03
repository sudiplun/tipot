package com.sudiplun.notes.core

/**
 * The small half of Dart's `mime` package that media notes need: the MIME type
 * of a picked file from its extension.
 *
 * Flutter's `lookupMimeType` knows more extensions; an unknown one becomes
 * `application/octet-stream`, which still creates a document note instead of
 * dropping the file.
 */
object MimeTypes {
    const val UNKNOWN = "application/octet-stream"

    private val BY_EXTENSION = mapOf(
        // images
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "gif" to "image/gif",
        "webp" to "image/webp",
        "bmp" to "image/bmp",
        "heic" to "image/heic",
        "heif" to "image/heif",
        "avif" to "image/avif",
        // video and audio notes
        "mp4" to "video/mp4",
        "mov" to "video/quicktime",
        "webm" to "video/webm",
        "mkv" to "video/x-matroska",
        "mp3" to "audio/mpeg",
        "wav" to "audio/wav",
        "m4a" to "audio/mp4",
        "ogg" to "audio/ogg",
        "flac" to "audio/flac",
        // documents
        "pdf" to "application/pdf",
        "txt" to "text/plain",
        "md" to "text/markdown",
        "csv" to "text/csv",
        "html" to "text/html",
        "json" to "application/json",
        "xml" to "application/xml",
        "zip" to "application/zip",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    )

    /** Dart's `lookupMimeType(fileName)`: null when the extension is unknown. */
    fun fromName(name: String): String? =
        BY_EXTENSION[extension(name).lowercase()]

    /** `name`'s extension without the dot; empty when there is none. */
    fun extension(name: String): String = name.substringAfterLast('.', "")

    fun isImage(mime: String): Boolean = mime.startsWith("image/")

    fun isVideo(mime: String): Boolean = mime.startsWith("video/")

    fun isAudio(mime: String): Boolean = mime.startsWith("audio/")

    /** `getFilePath`'s `mimeDirectory`, the first segment of the MIME type. */
    fun directory(mime: String): String = mime.substringBefore('/')
}
