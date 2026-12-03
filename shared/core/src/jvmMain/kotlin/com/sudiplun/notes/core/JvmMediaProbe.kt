package com.sudiplun.notes.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.sound.sampled.AudioSystem

/**
 * Desktop metadata reader. The JDK decodes WAV/AIFF lengths, so those audio
 * notes carry a duration; video metadata needs a media framework the desktop
 * app does not ship, so desktop video notes have no thumbnail, aspect or
 * duration and their viewer opens the file in the system player.
 */
actual object PlatformMediaProbe : MediaProbe {

    actual override suspend fun video(path: String): VideoInfo? = null

    actual override suspend fun audioDurationSeconds(path: String): Long? =
        withContext(Dispatchers.IO) {
            runCatching {
                AudioSystem.getAudioInputStream(File(path)).use { stream ->
                    val frames = stream.frameLength
                    val rate = stream.format.frameRate
                    if (frames <= 0L || rate <= 0f) {
                        null
                    } else {
                        (frames.toDouble() / rate).toLong()
                    }
                }
            }.getOrNull()
        }
}
