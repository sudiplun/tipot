package com.sudiplun.notes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import io.github.nadeemiqbal.soundscape.core.AudioSource
import io.github.nadeemiqbal.soundscape.core.PlaybackState
import io.github.nadeemiqbal.soundscape.player.MediaItem
import io.github.nadeemiqbal.soundscape.player.SoundscapePlayer
import io.github.nadeemiqbal.soundscape.uicompose.Scrubber
import io.github.nadeemiqbal.soundscape.uicompose.Waveform
import kotlin.time.Duration
import kotlin.time.Duration.Companion.ZERO

/**
 * The playback half of `page_items`: the audio note's page.
 *
 * Flutter's audio page only wires `just_audio`'s controls into the row. This
 * uses soundscape's player instead, so the page can draw the recorded WAV's
 * peak envelope ([WaveformSamples]) and a seek bar ([Scrubber]) over the same
 * position and duration the platform player reports.
 *
 * The desktop player and Android player differ in format support: the waveform
 * page is only used when the file is PCM WAV, and other audio keeps the
 * platform media player.
 */
@Composable
fun AudioNotePlayer(
    path: String,
    samples: FloatArray,
    modifier: Modifier = Modifier,
) {
    val player = remember(path) { SoundscapePlayer.create() }
    DisposableEffect(player) {
        onDispose { runCatching { player.close() } }
    }
    LaunchedEffect(path) {
        player.setQueue(listOf(MediaItem(id = path, source = AudioSource.File(path))))
    }

    val state by player.state.collectAsState()
    val position by player.position.collectAsState(initial = Duration.ZERO)
    val duration by player.duration.collectAsState()

    val totalMs = duration?.inWholeMilliseconds ?: 0L
    val progress = if (totalMs > 0L) {
        (position.inWholeMilliseconds.toFloat() / totalMs).coerceIn(0f, 1f)
    } else {
        0f
    }
    val playing = state is PlaybackState.Playing
    val failed = state is PlaybackState.Error

    Column(
        modifier = modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Waveform(
            samples = samples,
            progress = progress,
            height = 120.dp,
            modifier = Modifier.fillMaxWidth(),
        )
        Scrubber(
            position = position,
            duration = duration,
            onSeek = { player.seekTo(it) },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlayPauseButton(
                playing = playing,
                onClick = { if (playing) player.pause() else player.play() },
            )
        }
        if (failed) {
            Text(
                (state as? PlaybackState.Error)?.cause?.message.orEmpty(),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** A drawn play/pause control: Compose material3 ships no such icon here. */
@Composable
private fun PlayPauseButton(playing: Boolean, onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.primary
    IconButton(onClick = onClick) {
        Canvas(Modifier.size(48.dp)) {
            if (playing) {
                val bar = size.width * 0.16f
                drawRect(
                    color = color,
                    topLeft = Offset(size.width * 0.28f - bar / 2f, size.height * 0.2f),
                    size = Size(bar, size.height * 0.6f),
                )
                drawRect(
                    color = color,
                    topLeft = Offset(size.width * 0.72f - bar / 2f, size.height * 0.2f),
                    size = Size(bar, size.height * 0.6f),
                )
            } else {
                val triangle = Path().apply {
                    moveTo(size.width * 0.32f, size.height * 0.18f)
                    lineTo(size.width * 0.78f, size.height * 0.5f)
                    lineTo(size.width * 0.32f, size.height * 0.82f)
                    close()
                }
                drawPath(triangle, color)
            }
        }
    }
}
