package com.sudiplun.notes

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.sudiplun.notes.resources.Res
import com.sudiplun.notes.resources.cancelButtonLabel
import com.sudiplun.notes.resources.microphoneNotAvailable
import com.sudiplun.notes.resources.stopRecordingLabel
import com.sudiplun.notes.sync.MediaFileIntake
import com.sudiplun.notes.theme.AppDimens
import io.github.nadeemiqbal.soundscape.core.RecordingState
import io.github.nadeemiqbal.soundscape.recorder.Recorder
import io.github.nadeemiqbal.soundscape.recorder.RecordingConfig
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * Inline recording controls that replace the group's message bar, in the style of a chat recorder:
 * pulse dot, timer, live waveform, and discard/send buttons. Recording starts as soon as it is
 * shown and is discarded if the composable leaves the composition.
 */
@Composable
fun AudioRecorderBar(
    intake: MediaFileIntake,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val recorder = remember { Recorder.create() }
    val scope = rememberCoroutineScope()
    val state by recorder.state.collectAsState()
    val samples = remember { mutableStateListOf<Float>() }
    val notAvailable = stringResource(Res.string.microphoneNotAvailable)
    val stopLabel = stringResource(Res.string.stopRecordingLabel)
    val cancelLabel = stringResource(Res.string.cancelButtonLabel)
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var outputPath by remember { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching {
                val seconds = kotlin.time.Clock.System.now().toEpochMilliseconds() / 1000
                val path = intake.recordingPath("recording_$seconds.wav")
                outputPath = path
                recorder.start(RecordingConfig.preset(RecordingConfig.Quality.Voice, path))
            }
            .onFailure { failure = it.message ?: notAvailable }
    }

    LaunchedEffect(recorder) {
        recorder.levels.collect { level ->
            samples.add(level)
            if (samples.size > MAX_SAMPLES) samples.removeAt(0)
        }
    }

    // Count only the time actually recorded, from the wall clock instead of accumulated ticks,
    // so the timer does not drift and stays put while paused.
    LaunchedEffect(recorder) {
        var recorded = 0L
        var startedAt = 0L
        var wasRecording = false
        while (true) {
            val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
            val recording = recorder.state.value is RecordingState.Recording
            if (recording && wasRecording) {
                recorded += now - startedAt
            }
            if (recording) startedAt = now
            wasRecording = recording
            elapsedMs = recorded
            delay(TIMER_TICK_MILLIS)
        }
    }

    DisposableEffect(recorder) { onDispose { runCatching { recorder.close() } } }

    fun save() {
        if (done) return
        done = true
        saving = true
        scope.launch {
            runCatching { recorder.stop() }
                .onSuccess { result -> onSaved(result.outputPath) }
                .onFailure { failure = it.message ?: notAvailable }
            saving = false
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
    val recorderError = (state as? RecordingState.Error)?.cause?.message
    val waveAlpha by animateFloatAsState(
        targetValue = if (paused) 0.35f else 1f,
        animationSpec = tween(250),
        label = "waveformAlpha",
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        (failure ?: recorderError)?.let { message ->
            Text(
                message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = AppDimens.BottomInputBarPadding),
            )
        }
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(AppDimens.BottomInputBarPadding)
                    .heightIn(min = AppDimens.BottomInputMinHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f).padding(start = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                RecordingDot(recording = recording, paused = paused)
                Text(
                    formatElapsed(elapsedMs),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.widthIn(min = 44.dp),
                )
                WaveBars(
                    samples = samples.toFloatArray(),
                    height = 40.dp,
                    modifier = Modifier.weight(1f).alpha(waveAlpha),
                )
            }
            Spacer(Modifier.width(AppDimens.BottomActionOuterPadding))
            Box(
                modifier =
                    Modifier.size(AppDimens.BottomActionButtonSize)
                        .clickable(enabled = !saving) { cancel() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = cancelLabel,
                    tint = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.width(AppDimens.BottomActionOuterPadding))
            Box(
                modifier =
                    Modifier.size(AppDimens.BottomActionButtonSize)
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                        .clickable(enabled = !saving) { save() },
                contentAlignment = Alignment.Center,
            ) {
                Crossfade(targetState = saving, label = "sendState") { isSaving ->
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = stopLabel,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordingDot(recording: Boolean, paused: Boolean) {
    val transition = rememberInfiniteTransition(label = "recordingPulse")
    val scale by
        transition.animateFloat(
            initialValue = 0.85f,
            targetValue = 1.25f,
            animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
            label = "pulseScale",
        )
    val alpha by
        transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
            label = "pulseAlpha",
        )
    val color =
        when {
            recording -> MaterialTheme.colorScheme.error
            paused -> MaterialTheme.colorScheme.tertiary
            else -> MaterialTheme.colorScheme.outline
        }
    Box(
        modifier =
            Modifier.size(10.dp)
                .graphicsLayer {
                    if (recording) {
                        scaleX = scale
                        scaleY = scale
                    }
                }
                .background(if (recording) color.copy(alpha = alpha) else color, CircleShape)
    )
}

private const val TIMER_TICK_MILLIS = 60L
private const val MAX_SAMPLES = 240

private fun formatElapsed(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
}
