package com.sudiplun.tipot.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.location.LocationManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.provider.ContactsContract
import android.provider.DocumentsContract
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.sudiplun.tipot.core.NoteItem
import java.io.File
import kotlin.math.absoluteValue
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun fileUri(context: Context, path: String): Uri =
    FileProvider.getUriForFile(context, context.packageName + ".files", File(path))

fun captureImageUri(context: Context): Uri {
    val dir = File(context.cacheDir, "captures").apply { mkdirs() }
    val file = File(dir, "photo_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, context.packageName + ".files", file)
}

fun openDocument(context: Context, path: String, mime: String?) {
    val intent = Intent(Intent.ACTION_VIEW)
    intent.setDataAndType(fileUri(context, path), mime ?: "*/*")
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(intent) }
}

fun shareText(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(intent, null)) }
}

fun copyText(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Tipot", text))
    Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
}

fun shareFile(context: Context, path: String, mime: String?, text: String? = null) {
    val intent = Intent(Intent.ACTION_SEND)
    intent.type = mime ?: "*/*"
    intent.putExtra(Intent.EXTRA_STREAM, fileUri(context, path))
    if (text != null) intent.putExtra(Intent.EXTRA_TEXT, text)
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(Intent.createChooser(intent, null)) }
}

fun openLocation(context: Context, latitude: Double, longitude: Double) {
    val uri = Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude")
    val intent = Intent(Intent.ACTION_VIEW, uri)
    runCatching { context.startActivity(intent) }
}

@Composable
fun ImageThumb(path: String?, size: Int = 56) {
    val context = LocalContext.current
    val bitmap by
        remember(path) {
            mutableStateOf(
                path?.let { file ->
                    runCatching {
                            val options = BitmapFactory.Options().apply { inSampleSize = 4 }
                            BitmapFactory.decodeFile(file, options)
                        }
                        .getOrNull()
                }
            )
        }
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.size(size.dp).clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop,
        )
    }
}

@Composable
fun MediaViewer(item: NoteItem, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val info = remember(item.data) { mediaInfo(item.data) }
    val location = remember(item.data) { locationInfo(item.data) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) { Text("Close") }
                    Text(
                        text =
                            info?.title?.takeIf { it.isNotBlank() }
                                ?: if (item.type == ITEM_LOCATION) "Location"
                                else typeLabel(item.type),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                }
                Box(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    when (item.type) {
                        ITEM_IMAGE -> ImageItem(info?.path)
                        ITEM_VIDEO -> VideoItem(info?.path)
                        ITEM_LOCATION -> {
                            if (location == null) {
                                Text("Location is not available")
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("${location.latitude}, ${location.longitude}")
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Button(
                                        onClick = {
                                            openLocation(
                                                context,
                                                location.latitude,
                                                location.longitude,
                                            )
                                        }
                                    ) {
                                        Text("Open in maps")
                                    }
                                }
                            }
                        }
                        ITEM_DOCUMENT -> {
                            val path = info?.path
                            if (path == null) {
                                Text("File is not available yet")
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(info.title ?: info.name ?: "Document")
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(readableFileSize(info.size))
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Button(onClick = { openDocument(context, path, info.mime) }) {
                                        Text("Open")
                                    }
                                }
                            }
                        }
                        else -> Text(item.text)
                    }
                }
            }
        }
    }
}

@Composable
private fun ImageItem(path: String?) {
    val bitmap by
        remember(path) {
            mutableStateOf(path?.let { runCatching { BitmapFactory.decodeFile(it) }.getOrNull() })
        }
    if (bitmap == null) {
        Text("File is not available yet")
        return
    }
    var scale by remember(bitmap) { mutableStateOf(1f) }
    var translation by remember(bitmap) { mutableStateOf(Offset.Zero) }
    Image(
        bitmap = bitmap!!.asImageBitmap(),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier =
            Modifier.fillMaxSize()
                .clipToBounds()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = translation.x,
                    translationY = translation.y,
                )
                .pointerInput(bitmap) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 3.5f)
                        translation = if (scale > 1f) translation + pan else Offset.Zero
                    }
                },
    )
}

@Composable
private fun VideoItem(path: String?) {
    if (path == null) {
        Text("File is not available yet")
        return
    }
    val context = LocalContext.current
    AndroidView(
        factory = { viewContext ->
            VideoView(viewContext).apply {
                setVideoPath(path)
                setMediaController(MediaController(viewContext).also { it.setAnchorView(this) })
                setOnPreparedListener { start() }
            }
        },
        modifier = Modifier.fillMaxWidth().height(320.dp),
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(path, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
}

class AudioPlayback {
    var itemId by mutableStateOf<String?>(null)
        private set

    var path by mutableStateOf<String?>(null)
        private set

    var playing by mutableStateOf(false)
        private set

    var prepared by mutableStateOf(false)
        private set

    var failed by mutableStateOf(false)
        private set

    var position by mutableLongStateOf(0L)
        private set

    var duration by mutableLongStateOf(0L)
        private set

    private var player: MediaPlayer? = null

    fun toggle(id: String, path: String) {
        if (itemId == id && player != null) {
            if (!prepared) return
            if (playing) {
                runCatching { player?.pause() }
                playing = false
                position =
                    runCatching { player?.currentPosition?.toLong() ?: position }
                        .getOrDefault(position)
            } else {
                val current = player ?: return
                if (duration > 0L && position >= duration - 250L) {
                    runCatching { current.seekTo(0) }
                    position = 0L
                }
                runCatching { current.start() }
                playing = true
            }
            return
        }
        releasePlayer()
        itemId = id
        this.path = path
        playing = false
        prepared = false
        failed = false
        position = 0L
        duration = 0L
        val created =
            runCatching {
                    val mp = MediaPlayer()
                    mp.setDataSource(path)
                    mp.setOnPreparedListener { ready ->
                        if (player === ready) {
                            duration = ready.duration.toLong()
                            prepared = true
                            runCatching { ready.start() }
                            playing = true
                        }
                    }
                    mp.setOnCompletionListener { done ->
                        if (player === done) {
                            playing = false
                            position = duration
                        }
                    }
                    mp.setOnErrorListener { bad, _, _ ->
                        if (player === bad) {
                            failed = true
                            playing = false
                            prepared = false
                        }
                        true
                    }
                    mp.prepareAsync()
                    mp
                }
                .getOrNull()
        if (created == null) failed = true else player = created
    }

    fun syncPosition() {
        val current = player ?: return
        if (!playing || !prepared) return
        position = runCatching { current.currentPosition.toLong() }.getOrDefault(position)
    }

    fun seekTo(millis: Long) {
        val current = player ?: return
        if (!prepared) return
        val raw = millis.coerceAtLeast(0L)
        val target = if (duration > 0L) raw.coerceAtMost(duration) else raw
        runCatching { current.seekTo(target.toInt()) }
        position = target
    }

    fun release() {
        releasePlayer()
        itemId = null
        path = null
        playing = false
        prepared = false
        failed = false
        position = 0L
        duration = 0L
    }

    private fun releasePlayer() {
        val current = player
        player = null
        runCatching { current?.stop() }
        runCatching { current?.release() }
    }
}

@Composable
fun rememberAudioPlayback(): AudioPlayback {
    val playback = remember { AudioPlayback() }
    LaunchedEffect(playback.playing, playback.prepared) {
        while (playback.playing && playback.prepared) {
            playback.syncPosition()
            delay(80)
        }
    }
    DisposableEffect(playback) { onDispose { playback.release() } }
    return playback
}

private fun parseDurationMillis(text: String?): Long {
    val parts = text?.trim()?.split(':') ?: return 0L
    if (parts.isEmpty() || parts.size > 3) return 0L
    var total = 0L
    for (part in parts) {
        val value = part.toLongOrNull() ?: return 0L
        total = total * 60L + value
    }
    return total * 1000L
}

private fun formatClock(millis: Long): String {
    val total = millis.coerceAtLeast(0L) / 1000L
    val hours = total / 3600L
    val minutes = (total % 3600L) / 60L
    val seconds = total % 60L
    return if (hours > 0L) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(java.util.Locale.US, "%d:%02d", minutes, seconds)
    }
}

private fun fallbackSamples(seed: String, count: Int = 48): FloatArray {
    var state = seed.hashCode().toLong() and 0xffffffffL
    return FloatArray(count) {
        state = (state * 1664525L + 1013904223L) and 0xffffffffL
        val value = (state ushr 8) / 16777215f
        0.25f + value * 0.75f
    }
}

@Composable
private fun rememberAudioSamples(path: String?): FloatArray? {
    var samples by remember(path) { mutableStateOf<FloatArray?>(null) }
    LaunchedEffect(path) {
        samples =
            if (path == null) null
            else
                withContext(Dispatchers.IO) {
                    runCatching { WaveformSamples.fromWav(File(path).readBytes()) }.getOrNull()
                }
    }
    return samples
}

@Composable
fun AudioNoteRow(
    itemId: String,
    path: String?,
    durationHint: String?,
    audio: AudioPlayback,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = audio.itemId == itemId
    val playing = active && audio.playing
    val prepared = active && audio.prepared
    val failed = active && audio.failed
    val loading = active && !prepared && !failed
    val playerDuration = if (active && prepared) audio.duration else 0L
    val duration = if (playerDuration > 0L) playerDuration else parseDurationMillis(durationHint)
    val position = if (active && prepared) audio.position else 0L
    val progress =
        if (duration > 0L) (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
    val samples = rememberAudioSamples(path)
    val shownSamples = samples ?: remember(itemId) { fallbackSamples(itemId) }
    val shownTime = if (active && position > 0L) position else duration
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier =
                Modifier.size(34.dp)
                    .clip(CircleShape)
                    .background(
                        if (playing || loading) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.primaryContainer
                    )
                    .clickable(enabled = !failed && path != null, onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) {
            when {
                loading ->
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                failed ->
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Cannot play",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                playing ->
                    Icon(
                        Icons.Filled.Pause,
                        contentDescription = "Pause",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                else ->
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = "Play",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        WaveBars(
            samples = shownSamples,
            progress = progress,
            height = 28.dp,
            modifier =
                Modifier.weight(1f)
                    .pointerInput(itemId, active, prepared, duration, path) {
                        detectTapGestures { offset ->
                            if (active && prepared && size.width > 0) {
                                audio.seekTo((offset.x / size.width * duration).toLong())
                            } else {
                                onToggle()
                            }
                        }
                    }
                    .pointerInput(itemId, active, prepared, duration, path) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                if (active && prepared && size.width > 0) {
                                    audio.seekTo((offset.x / size.width * duration).toLong())
                                }
                            },
                            onDrag = { change, _ ->
                                if (active && prepared && size.width > 0) {
                                    audio.seekTo(
                                        (change.position.x / size.width * duration).toLong()
                                    )
                                }
                            },
                        )
                    },
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            formatClock(if (duration > 0L) shownTime else 0L),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun WaveBars(
    samples: FloatArray,
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 28.dp,
    barCount: Int = 40,
) {
    val idleColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    val activeColor = MaterialTheme.colorScheme.primary
    Canvas(modifier = modifier.height(height)) {
        val count = barCount.coerceAtLeast(1)
        val slot = size.width / count
        val stroke = (slot * 0.55f).coerceAtLeast(1.5f)
        val first = (samples.size - count).coerceAtLeast(0)
        val split = size.width * progress.coerceIn(0f, 1f)
        for (i in 0 until count) {
            val sampleIndex = first + i
            val value =
                if (sampleIndex >= 0 && sampleIndex < samples.size) {
                    samples[sampleIndex].coerceIn(0.12f, 1f)
                } else {
                    0.12f
                }
            val barHeight = (size.height * value).coerceAtLeast(3.dp.toPx())
            val x = slot * i + slot / 2f
            val top = (size.height - barHeight) / 2f
            drawLine(
                color = if (x <= split) activeColor else idleColor,
                start = Offset(x, top),
                end = Offset(x, top + barHeight),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

private object WaveformSamples {
    private const val RIFF_HEADER_BYTES = 12
    private const val FMT_CHUNK_BYTES = 16
    private const val DEFAULT_BUCKETS = 96

    fun fromWav(bytes: ByteArray?, buckets: Int = DEFAULT_BUCKETS): FloatArray? {
        if (bytes == null || bytes.size < RIFF_HEADER_BYTES + 8) return null
        if (ascii(bytes, 0) != "RIFF" || ascii(bytes, 8) != "WAVE") return null
        var offset = RIFF_HEADER_BYTES
        var channels = 1
        var bitsPerSample = 16
        var dataStart = -1
        var dataSize = 0
        while (offset + 8 <= bytes.size) {
            val id = ascii(bytes, offset)
            val size = readInt(bytes, offset + 4)
            val body = offset + 8
            if (size < 0) return null
            when (id) {
                "fmt " -> {
                    if (size < FMT_CHUNK_BYTES || body + FMT_CHUNK_BYTES > bytes.size) return null
                    if (readShort(bytes, body) != 1) return null
                    channels = readShort(bytes, body + 2)
                    bitsPerSample = readShort(bytes, body + 14)
                }
                "data" -> {
                    dataStart = body
                    dataSize = min(size, bytes.size - body)
                }
            }
            if (dataStart >= 0) break
            offset = body + size + (size and 1)
        }
        if (dataStart < 0 || bitsPerSample != 16 || channels < 1) return null
        val frameBytes = channels * 2
        if (dataSize < frameBytes) return null

        val frames = dataSize / frameBytes
        val count = min(buckets.coerceAtLeast(1), frames)
        val peaks = FloatArray(count)
        var maxPeak = 0f
        for (i in 0 until count) {
            val start = (i.toLong() * frames / count).toInt()
            val end =
                (((i + 1L) * frames / count).toInt()).coerceAtLeast(start + 1).coerceAtMost(frames)
            var bucketPeak = 0f
            for (frame in start until end) {
                for (channel in 0 until channels) {
                    val at = dataStart + frame * frameBytes + channel * 2
                    if (at + 1 >= bytes.size) break
                    val raw = readShort(bytes, at)
                    val sample = (if (raw >= 32_768) raw - 65_536 else raw) / 32_768f
                    val value = sample.absoluteValue
                    if (value > bucketPeak) bucketPeak = value
                }
            }
            peaks[i] = bucketPeak
            if (bucketPeak > maxPeak) maxPeak = bucketPeak
        }
        if (maxPeak <= 0f) return peaks
        for (i in peaks.indices) peaks[i] = peaks[i] / maxPeak
        return peaks
    }

    private fun ascii(bytes: ByteArray, at: Int): String = String(bytes, at, 4, Charsets.US_ASCII)

    private fun readInt(bytes: ByteArray, at: Int): Int =
        (bytes[at].toInt() and 0xFF) or
            ((bytes[at + 1].toInt() and 0xFF) shl 8) or
            ((bytes[at + 2].toInt() and 0xFF) shl 16) or
            ((bytes[at + 3].toInt() and 0xFF) shl 24)

    private fun readShort(bytes: ByteArray, at: Int): Int =
        (bytes[at].toInt() and 0xFF) or ((bytes[at + 1].toInt() and 0xFF) shl 8)
}

@Composable
fun ImageLauncher(content: @Composable (launch: () -> Unit) -> Unit) {
    val context = LocalContext.current
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
            }
        }
    content { launcher.launch(arrayOf("image/*")) }
}

fun recordingClock(elapsed: Long): String {
    val seconds = elapsed / 1000L
    return String.format(java.util.Locale.US, "%d:%02d", seconds / 60L, seconds % 60L)
}

@Composable
fun AudioRecordingBar(onCancel: () -> Unit, onSaved: (String) -> Unit) {
    val context = LocalContext.current
    val file = remember { File(context.cacheDir, "recording_${System.currentTimeMillis()}.m4a") }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recording by remember { mutableStateOf(false) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var error by remember { mutableStateOf<String?>(null) }

    fun start() {
        runCatching {
                val created = MediaRecorder(context)
                created.setAudioSource(MediaRecorder.AudioSource.MIC)
                created.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                created.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                created.setOutputFile(file.absolutePath)
                created.prepare()
                created.start()
                recorder = created
                recording = true
                elapsed = 0L
                error = null
            }
            .onFailure {
                if (it is CancellationException) throw it
                error = it.message ?: "cannot start recording"
            }
    }

    fun stop(save: Boolean) {
        val current = recorder
        recorder = null
        recording = false
        runCatching {
                current?.stop()
                current?.release()
            }
            .onFailure {
                if (it is CancellationException) throw it
                error = it.message ?: "cannot stop recording"
            }
        if (save) {
            if (file.exists() && file.length() > 0) onSaved(file.absolutePath)
            else error = "recording is empty"
        } else {
            file.delete()
            onCancel()
        }
    }

    LaunchedEffect(recording) {
        while (recording) {
            delay(100)
            elapsed += 100L
        }
    }
    LaunchedEffect(Unit) { start() }
    DisposableEffect(Unit) { onDispose { runCatching { recorder?.release() } } }

    val blink by
        rememberInfiniteTransition(label = "recording")
            .animateFloat(
                initialValue = 0.15f,
                targetValue = 1f,
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(durationMillis = 550),
                        repeatMode = RepeatMode.Reverse,
                    ),
                label = "recordingDot",
            )

    Row(
        modifier =
            Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { stop(false) }) {
            Icon(
                Icons.Filled.Delete,
                contentDescription = "Cancel recording",
                tint = MaterialTheme.colorScheme.error,
            )
        }
        Box(
            modifier =
                Modifier.size(10.dp)
                    .graphicsLayer { alpha = if (recording) blink else 1f }
                    .background(MaterialTheme.colorScheme.error, CircleShape)
        )
        Spacer(modifier = Modifier.size(8.dp))
        Text(
            recordingClock(elapsed),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.width(56.dp),
        )
        Column(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(
                if (error != null) "Recording failed"
                else if (recording) "Recording audio" else "Paused",
                style = MaterialTheme.typography.bodySmall,
                color =
                    if (error != null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            error?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        Box(
            modifier =
                Modifier.size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(enabled = recording && error == null) { stop(true) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.AutoMirrored.Filled.Send,
                contentDescription = "Send recording",
                tint = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}

@Composable
private fun ScreenPanel(title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Filled.Close, contentDescription = "Close")
                    }
                    Text(title, style = MaterialTheme.typography.titleMedium)
                }
                content()
            }
        }
    }
}

fun currentLocation(context: Context): Pair<Double, Double>? {
    val hasPermission =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
    if (!hasPermission) return null
    val manager =
        context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
    for (provider in providers) {
        val location = runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        if (location != null) return location.latitude to location.longitude
    }
    return null
}

@Composable
fun LocationPickerDialog(
    initial: LocationInfo?,
    onDismiss: () -> Unit,
    onPick: (Double, Double) -> Unit,
) {
    val context = LocalContext.current
    var latitude by remember { mutableStateOf(initial?.latitude?.toString() ?: "") }
    var longitude by remember { mutableStateOf(initial?.longitude?.toString() ?: "") }
    var message by remember { mutableStateOf<String?>(null) }
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            result ->
            if (result.values.any { it }) {
                val current = currentLocation(context)
                if (current != null) {
                    latitude = current.first.toString()
                    longitude = current.second.toString()
                    message = null
                } else {
                    message = "Location is not available. Enable location services."
                }
            } else {
                message = "Location permission is required."
            }
        }
    val lat = latitude.toDoubleOrNull()
    val lng = longitude.toDoubleOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Location") },
        text = {
            Column {
                OutlinedTextField(
                    value = latitude,
                    onValueChange = { latitude = it },
                    label = { Text("Latitude") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = longitude,
                    onValueChange = { longitude = it },
                    label = { Text("Longitude") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row {
                    TextButton(
                        onClick = {
                            permissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                )
                            )
                        }
                    ) {
                        Text("Use current location")
                    }
                    if (lat != null && lng != null) {
                        TextButton(onClick = { openLocation(context, lat, lng) }) {
                            Text("Open map")
                        }
                    }
                }
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (lat != null && lng != null) onPick(lat, lng) },
                enabled = lat != null && lng != null,
            ) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun linesToValues(text: String): List<String> =
    text.split('\n', ',').map { it.trim() }.filter { it.isNotEmpty() }

private fun contactValues(
    context: Context,
    uri: Uri,
    column: String,
    idColumn: String,
    contactId: String,
): List<String> {
    val values = mutableListOf<String>()
    runCatching {
        context.contentResolver
            .query(uri, arrayOf(column), idColumn + " = ?", arrayOf(contactId), null)
            ?.use { cursor ->
                val index = cursor.getColumnIndexOrThrow(column)
                while (cursor.moveToNext()) {
                    cursor.getString(index)?.takeIf { it.isNotBlank() }?.let { values.add(it) }
                }
            }
    }
    return values.distinct()
}

private fun readContact(context: Context, contactId: String): ContactInfo? {
    var displayName = ""
    runCatching {
        context.contentResolver
            .query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY),
                ContactsContract.Contacts._ID + " = ?",
                arrayOf(contactId),
                null,
            )
            ?.use { cursor ->
                if (cursor.moveToFirst()) displayName = cursor.getString(0)?.trim().orEmpty()
            }
    }
    val phones =
        contactValues(
            context,
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            contactId,
        )
    val emails =
        contactValues(
            context,
            ContactsContract.CommonDataKinds.Email.CONTENT_URI,
            ContactsContract.CommonDataKinds.Email.ADDRESS,
            ContactsContract.CommonDataKinds.Email.CONTACT_ID,
            contactId,
        )
    val addresses =
        contactValues(
            context,
            ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_URI,
            ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS,
            ContactsContract.CommonDataKinds.StructuredPostal.CONTACT_ID,
            contactId,
        )
    if (displayName.isEmpty() && phones.isEmpty() && emails.isEmpty()) return null
    val parts = displayName.split(" ", limit = 2)
    return ContactInfo(
        name = displayName,
        firstName = parts.firstOrNull().orEmpty(),
        lastName = parts.getOrNull(1).orEmpty(),
        phones = phones,
        emails = emails,
        addresses = addresses,
    )
}

@Composable
fun ContactEditorDialog(
    initial: ContactInfo?,
    onDismiss: () -> Unit,
    onSave: (ContactInfo) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var first by remember { mutableStateOf(initial?.firstName.orEmpty()) }
    var last by remember { mutableStateOf(initial?.lastName.orEmpty()) }
    var phones by remember { mutableStateOf(initial?.phones.orEmpty().joinToString("\n")) }
    var emails by remember { mutableStateOf(initial?.emails.orEmpty().joinToString("\n")) }
    var addresses by remember { mutableStateOf(initial?.addresses.orEmpty().joinToString("\n")) }
    var message by remember { mutableStateOf<String?>(null) }
    var pickerOpen by remember { mutableStateOf(false) }

    if (pickerOpen) {
        ContactPickerDialog(
            onDismiss = { pickerOpen = false },
            onPick = { loaded ->
                pickerOpen = false
                name = loaded.name.orEmpty()
                first = loaded.firstName.orEmpty()
                last = loaded.lastName.orEmpty()
                phones = loaded.phones.joinToString("\n")
                emails = loaded.emails.joinToString("\n")
                addresses = loaded.addresses.joinToString("\n")
                message = null
            },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New contact" else "Edit contact") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { pickerOpen = true }) { Text("Pick contact") }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = first,
                    onValueChange = { first = it },
                    label = { Text("First name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = last,
                    onValueChange = { last = it },
                    label = { Text("Last name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = phones,
                    onValueChange = { phones = it },
                    label = { Text("Phones, one per line") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = emails,
                    onValueChange = { emails = it },
                    label = { Text("Emails, one per line") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = addresses,
                    onValueChange = { addresses = it },
                    label = { Text("Addresses, one per line") },
                    modifier = Modifier.fillMaxWidth(),
                )
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        ContactInfo(
                            name = name.trim(),
                            firstName = first.trim(),
                            lastName = last.trim(),
                            phones = linesToValues(phones),
                            emails = linesToValues(emails),
                            addresses = linesToValues(addresses),
                        )
                    )
                },
                enabled = name.isNotBlank() || phones.isNotBlank(),
            ) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

data class ContactRow(val id: String, val name: String, val phone: String?)

private fun loadContactRows(context: Context): List<ContactRow> {
    val phones = mutableMapOf<String, String>()
    runCatching {
        context.contentResolver
            .query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                ),
                null,
                null,
                null,
            )
            ?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    val number = cursor.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                    if (!phones.containsKey(id)) phones[id] = number
                }
            }
    }
    val names = linkedMapOf<String, String>()
    runCatching {
        context.contentResolver
            .query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(
                    ContactsContract.Contacts._ID,
                    ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                ),
                null,
                null,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY + " ASC",
            )
            ?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(ContactsContract.Contacts._ID)
                val nameIndex =
                    cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
                while (cursor.moveToNext()) {
                    val id = cursor.getString(idIndex) ?: continue
                    names[id] = cursor.getString(nameIndex)?.trim().orEmpty()
                }
            }
    }
    return names
        .map { (id, name) -> ContactRow(id, name.ifBlank { phones[id] ?: "Unknown" }, phones[id]) }
        .sortedBy { it.name.lowercase() }
}

@Composable
fun ContactPickerDialog(onDismiss: () -> Unit, onPick: (ContactInfo) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<ContactRow>?>(null) }
    var query by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) loading = true else message = "Contacts permission is required"
        }

    LaunchedEffect(Unit) {
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
                PackageManager.PERMISSION_GRANTED
        if (granted) loading = true
        else permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
    }

    LaunchedEffect(loading) {
        if (!loading) return@LaunchedEffect
        rows = withContext(Dispatchers.IO) { loadContactRows(context) }
        loading = false
    }

    val filtered =
        remember(rows, query) {
            val list = rows.orEmpty()
            val needle = query.trim()
            if (needle.isEmpty()) list
            else list.filter { it.name.contains(needle, ignoreCase = true) }
        }

    ScreenPanel("Pick contact", onDismiss) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Search contacts") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        message?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            TextButton(
                onClick = { permissionLauncher.launch(Manifest.permission.READ_CONTACTS) },
                modifier = Modifier.padding(horizontal = 8.dp),
            ) {
                Text("Allow contacts")
            }
        }
        if (loading && rows == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@ScreenPanel
        }
        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (rows == null) "No contacts" else "No matching contacts")
            }
            return@ScreenPanel
        }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(count = filtered.size, key = { index -> filtered[index].id }) { index ->
                val row = filtered[index]
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .clickable {
                                scope.launch {
                                    val info =
                                        withContext(Dispatchers.IO) { readContact(context, row.id) }
                                    if (info == null) message = "Cannot read this contact"
                                    else onPick(info)
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier =
                            Modifier.size(40.dp)
                                .background(
                                    MaterialTheme.colorScheme.primaryContainer,
                                    CircleShape,
                                ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            row.name.take(1).uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Spacer(modifier = Modifier.size(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(row.name, style = MaterialTheme.typography.bodyLarge)
                        row.phone?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

data class DeviceFile(val uri: Uri, val name: String, val size: Long, val modified: Long)

private const val filesTreePrefs = "tipot.files"
private const val filesTreeKey = "tree"

private fun savedFilesTree(context: Context): Uri? {
    val value =
        context
            .getSharedPreferences(filesTreePrefs, Context.MODE_PRIVATE)
            .getString(filesTreeKey, null) ?: return null
    return runCatching { Uri.parse(value) }.getOrNull()
}

private fun saveFilesTree(context: Context, uri: Uri?) {
    context
        .getSharedPreferences(filesTreePrefs, Context.MODE_PRIVATE)
        .edit()
        .putString(filesTreeKey, uri?.toString())
        .apply()
}

private fun collectDocuments(
    context: Context,
    parent: Uri,
    depth: Int,
    into: MutableList<DeviceFile>,
) {
    if (depth > 6 || into.size >= 400) return
    val documentId =
        runCatching { DocumentsContract.getDocumentId(parent) }
            .getOrElse { DocumentsContract.getTreeDocumentId(parent) }
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(parent, documentId)
    runCatching {
        context.contentResolver
            .query(
                children,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                ),
                null,
                null,
                null,
            )
            ?.use { cursor ->
                val idIndex =
                    cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIndex =
                    cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIndex =
                    cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIndex = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                val dateIndex =
                    cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                while (cursor.moveToNext() && into.size < 400) {
                    val id = cursor.getString(idIndex) ?: continue
                    val name = cursor.getString(nameIndex)?.takeIf { it.isNotBlank() } ?: continue
                    val mime = cursor.getString(mimeIndex)
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        collectDocuments(
                            context,
                            DocumentsContract.buildChildDocumentsUriUsingTree(parent, id),
                            depth + 1,
                            into,
                        )
                    } else {
                        into.add(
                            DeviceFile(
                                DocumentsContract.buildDocumentUriUsingTree(parent, id),
                                name,
                                cursor.getLong(sizeIndex),
                                cursor.getLong(dateIndex),
                            )
                        )
                    }
                }
            }
    }
}

private fun loadDeviceFiles(context: Context): List<DeviceFile> {
    val tree = savedFilesTree(context) ?: return emptyList()
    val files = mutableListOf<DeviceFile>()
    collectDocuments(context, tree, 0, files)
    return files.sortedByDescending { it.modified }
}

@Composable
fun FilePickerDialog(onDismiss: () -> Unit, onPick: (Uri) -> Unit, onSystemPicker: () -> Unit) {
    val context = LocalContext.current
    var files by remember { mutableStateOf<List<DeviceFile>?>(null) }
    var query by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var tree by remember { mutableStateOf(savedFilesTree(context)) }
    val folderLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            saveFilesTree(context, uri)
            tree = uri
            loading = true
        }

    LaunchedEffect(Unit) { if (tree != null) loading = true }

    LaunchedEffect(loading) {
        if (!loading) return@LaunchedEffect
        files = withContext(Dispatchers.IO) { loadDeviceFiles(context) }
        loading = false
    }

    val filtered =
        remember(files, query) {
            val list = files.orEmpty()
            val needle = query.trim()
            if (needle.isEmpty()) list
            else list.filter { it.name.contains(needle, ignoreCase = true) }
        }

    ScreenPanel("Files", onDismiss) {
        if (tree == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "Choose a folder to list its files",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = { folderLauncher.launch(null) }) { Text("Choose folder") }
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(onClick = onSystemPicker) { Text("Open system file picker") }
                }
            }
            return@ScreenPanel
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Search files") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { folderLauncher.launch(null) }) { Text("Folder") }
        }
        message?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        if (loading && files == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@ScreenPanel
        }
        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (files == null) "No files found" else "No matching files")
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(onClick = onSystemPicker) { Text("Open system file picker") }
                }
            }
            return@ScreenPanel
        }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(count = filtered.size, key = { index -> filtered[index].uri.toString() }) { index
                ->
                val file = filtered[index]
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .clickable { onPick(file.uri) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.size(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(file.name, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            readableFileSize(file.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
