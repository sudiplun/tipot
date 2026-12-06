package com.sudiplun.notes.core

object MimeTypes {
    const val UNKNOWN = "application/octet-stream"

    private val BY_EXTENSION =
        mapOf(
            "jpg" to "image/jpeg",
            "jpeg" to "image/jpeg",
            "png" to "image/png",
            "gif" to "image/gif",
            "webp" to "image/webp",
            "bmp" to "image/bmp",
            "heic" to "image/heic",
            "heif" to "image/heif",
            "avif" to "image/avif",
            "mp4" to "video/mp4",
            "mov" to "video/quicktime",
            "webm" to "video/webm",
            "mkv" to "video/x-matroska",
            "mp3" to "audio/mpeg",
            "wav" to "audio/wav",
            "m4a" to "audio/mp4",
            "ogg" to "audio/ogg",
            "flac" to "audio/flac",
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

    fun fromName(name: String): String? = BY_EXTENSION[extension(name).lowercase()]

    fun extension(name: String): String = name.substringAfterLast('.', "")

    fun isImage(mime: String): Boolean = mime.startsWith("image/")

    fun isVideo(mime: String): Boolean = mime.startsWith("video/")

    fun isAudio(mime: String): Boolean = mime.startsWith("audio/")

    fun directory(mime: String): String = mime.substringBefore('/')
}
