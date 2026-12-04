package com.sudiplun.notes.core

data class VideoInfo(
    val durationSeconds: Long? = null,
    val aspect: Double? = null,
    val thumbnail: ByteArray? = null,
)

interface MediaProbe {
    suspend fun video(path: String): VideoInfo?

    suspend fun audioDurationSeconds(path: String): Long?
}

expect object PlatformMediaProbe : MediaProbe {
    override suspend fun video(path: String): VideoInfo?

    override suspend fun audioDurationSeconds(path: String): Long?
}

object MediaDurations {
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
