package com.sudiplun.notes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sudiplun.notes.resources.Res
import com.sudiplun.notes.resources.cancelButtonLabel
import com.sudiplun.notes.resources.microphoneNotAvailable
import com.sudiplun.notes.resources.pauseRecordingLabel
import com.sudiplun.notes.resources.recordAudioTitle
import com.sudiplun.notes.resources.resumeRecordingLabel
import com.sudiplun.notes.resources.stopRecordingLabel
import com.sudiplun.notes.sync.MediaFileIntake
import io.github.nadeemiqbal.soundscape.core.RecordingState
import io.github.nadeemiqbal.soundscape.recorder.Recorder
import io.github.nadeemiqbal.soundscape.recorder.RecordingConfig
import io.github.nadeemiqbal.soundscape.uicompose.Waveform
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * `PageItems._startRecording` / `_pauseResumeRecording` / `_stopRecording`
 * behind the attachment menu.
 *
 * Flutter long-presses the mic, shows a `TimerWidget` and a Siri-wave
 * animation, then hands the `.m4a` path to `processFiles`. Here the dialog
 * starts `record`'s replacement directly: soundscape's `Recorder` writes a
 * WAV into the media directory, its `levels` flow drives the live
 * [Waveform], and the finished file becomes an audio note through
 * [MediaFileIntake.prepare].
 *
 * Only WAV recording is available on Android and desktop, so the note is
 * `audio/wav` instead of Flutter's `audio/mp4`.
 */
@Composable
fun AudioRecordingDialog(
    intake: MediaFileIntake,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val recorder = remember { Recorder.create() }
    val scope = rememberCoroutineScope()
    val state by recorder.state.collectAsState()
    val samples = remember { mutableStateListOf<Float>() }
    val notAvailable = stringResource(Res.string.microphoneNotAvailable)
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var outputPath by remember { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }

    // A failing start (no microphone, device busy) keeps the dialog open with
    // the reason instead of silently closing like Flutter's log-only branch.
    LaunchedEffect(Unit) {
        runCatching {
            val seconds = kotlin.time.Clock.System.now().toEpochMilliseconds() / 1000
            val path = intake.recordingPath("recording_$seconds.wav")
            outputPath = path
            recorder.start(RecordingConfig.preset(RecordingConfig.Quality.Voice, path))
        }.onFailure {
            failure = it.message ?: notAvailable
        }
    }

    LaunchedEffect(recorder) {
        recorder.levels.collect { level ->
            samples.add(level)
            if (samples.size > MAX_SAMPLES) samples.removeAt(0)
        }
    }

    // The timer mirrors Flutter's `TimerWidget`: paused time does not count.
    LaunchedEffect(state) {
        while (true) {
            delay(TIMER_TICK_MILLIS)
            if (recorder.state.value is RecordingState.Recording) {
                elapsedMs += TIMER_TICK_MILLIS
            }
        }
    }

    DisposableEffect(recorder) {
        onDispose { runCatching { recorder.close() } }
    }

    fun save() {
        if (done) return
        done = true
        scope.launch {
            runCatching { recorder.stop() }
                .onSuccess { result ->
                    onSaved(result.outputPath)
                }
                .onFailure {
                    failure = it.message ?: notAvailable
                }
        }
    }

    fun cancel() {
        if (done) return
        done = true
        scope.launch {
            runCatching { recorder.stop() }
            outputPath?.let { intake.discardRecording(it) }
            onDismiss()
        }
    }

    val recording = state is RecordingState.Recording
    val paused = state is RecordingState.Paused
    val active = recording || paused
    val recorderError = (state as? RecordingState.Error)?.cause?.message

    AlertDialog(
        onDismissRequest = { cancel() },
        title = { Text(stringResource(Res.string.recordAudioTitle)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(formatElapsed(elapsedMs), style = MaterialTheme.typography.headlineMedium)
                Waveform(
                    samples = samples.toFloatArray(),
                    height = 64.dp,
                    modifier = Modifier.fillMaxWidth(),
                )
                (failure ?: recorderError)?.let { message ->
                    Text(message, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (active) {
                    TextButton(
                        onClick = {
                            scope.launch {
                                if (recording) recorder.pause() else recorder.resume()
                            }
                        },
                    ) {
                        Text(
                            if (recording) {
                                stringResource(Res.string.pauseRecordingLabel)
                            } else {
                                stringResource(Res.string.resumeRecordingLabel)
                            },
                        )
                    }
                }
                TextButton(
                    onClick = { save() },
                    enabled = active,
                ) {
                    Text(stringResource(Res.string.stopRecordingLabel))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { cancel() }) {
                Text(stringResource(Res.string.cancelButtonLabel))
            }
        },
    )
}

private const val TIMER_TICK_MILLIS = 100L
private const val MAX_SAMPLES = 240

/** `TimerWidget` in Flutter counts seconds; the dialog also needs pause. */
private fun formatElapsed(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
}
