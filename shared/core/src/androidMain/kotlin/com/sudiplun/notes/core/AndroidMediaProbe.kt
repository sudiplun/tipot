package com.sudiplun.notes.core

import android.media.MediaMetadataRetriever
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Android version of Flutter's `VideoInfoExtractor` and audio duration. */
actual object PlatformMediaProbe : MediaProbe {

    actual override suspend fun video(path: String): VideoInfo? =
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(path)
                val durationMillis = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
                    ?: return@withContext null
                val durationSeconds = durationMillis / 1000
                val width = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull()
                val height = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull()
                val aspect = if (width != null && height != null && height > 0) {
                    width.toDouble() / height
                } else {
                    null
                }
                // `getThumbnail` seeks to half the duration (Dart: seconds * 500 ms).
                val frame = retriever.getFrameAtTime(
                    durationSeconds * 500_000,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                )
                val thumbnail = frame?.toPngThumbnail(200)
                frame?.recycle()
                VideoInfo(
                    durationSeconds = durationSeconds,
                    aspect = aspect,
                    thumbnail = thumbnail,
                )
            } catch (error: RuntimeException) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }

    actual override suspend fun audioDurationSeconds(path: String): Long? =
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(path)
                retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
                    ?.div(1000)
            } catch (error: RuntimeException) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }
}
