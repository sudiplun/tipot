package com.sudiplun.notes.core

/**
 * What `video_player`'s `VideoInfoExtractor` reads from a picked video:
 * `duration` in seconds, `aspect` (width / height) and a frame for the
 * thumbnail. A missing value means the platform could not read it; the note is
 * still created, and the viewer fills the gap.
 */
data class VideoInfo(
    val durationSeconds: Long? = null,
    val aspect: Double? = null,
    val thumbnail: ByteArray? = null,
)

/**
 * Port of `VideoInfoExtractor` and `just_audio`'s duration probe. Flutter
 * refuses an audio note when the duration cannot be read; the KMP port still
 * creates it without a duration, because the desktop backend only reads WAV
 * lengths and the viewer can play the file anyway.
 */
interface MediaProbe {
    /** Null when the file is not a video the platform can read. */
    suspend fun video(path: String): VideoInfo?

    /** Duration in seconds; null when the platform cannot read it. */
    suspend fun audioDurationSeconds(path: String): Long?
}

/**
 * Platform metadata reader: `MediaMetadataRetriever` on Android, and on the
 * JVM `AudioSystem` for the audio formats the JDK decodes (video metadata is
 * not available without a media framework, so desktop videos are created
 * without a thumbnail or aspect).
 */
expect object PlatformMediaProbe : MediaProbe {
    override suspend fun video(path: String): VideoInfo?

    override suspend fun audioDurationSeconds(path: String): Long?
}

/** Dart's `mediaFileDurationFromSeconds` without the localization lookup. */
object MediaDurations {
    /** `h:mm:ss` with hours, else `mm:ss`, both zero-padded like Flutter. */
    fun format(seconds: Long): String {
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val secs = seconds % 60
        val hoursText = hours.toString().padStart(2, '0')
        val minutesText = minutes.toString().padStart(2, '0')
        val secondsText = secs.toString().padStart(2, '0')
        return if (hours > 0) {
            "$hoursText:$minutesText:$secondsText"
        } else {
            "$minutesText:$secondsText"
        }
    }
}
