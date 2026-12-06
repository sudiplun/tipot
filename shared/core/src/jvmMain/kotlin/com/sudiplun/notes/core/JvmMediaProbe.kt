package com.sudiplun.notes.core

import java.io.File
import javax.sound.sampled.AudioSystem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
                }
                .getOrNull()
        }
}
