package com.sudiplun.tipot.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.location.LocationManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.provider.ContactsContract
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.sudiplun.tipot.core.NoteItem
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun fileUri(context: Context, path: String): Uri =
    FileProvider.getUriForFile(context, context.packageName + ".files", File(path))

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
                                ?: if (item.type == ITEM_LOCATION) "Location" else typeLabel(item.type),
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
                        ITEM_AUDIO -> AudioItem(info?.path)
                        ITEM_LOCATION -> {
                            if (location == null) {
                                Text("Location is not available")
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("${location.latitude}, ${location.longitude}")
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Button(
                                        onClick = {
                                            openLocation(context, location.latitude, location.longitude)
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
                                    Button(
                                        onClick = {
                                            openDocument(context, path, info.mime)
                                        }
                                    ) {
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
            mutableStateOf(
                path?.let { runCatching { BitmapFactory.decodeFile(it) }.getOrNull() }
            )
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

@Composable
private fun AudioItem(path: String?) {
    if (path == null) {
        Text("File is not available yet")
        return
    }
    var playing by remember(path) { mutableStateOf(false) }
    var position by remember(path) { mutableLongStateOf(0L) }
    var duration by remember(path) { mutableLongStateOf(0L) }
    val player =
        remember(path) {
            runCatching {
                    MediaPlayer().apply {
                        setDataSource(path)
                        prepare()
                        duration.let { duration = it.toLong() }
                    }
                }
                .getOrNull()
        }
    DisposableEffect(path) {
        onDispose {
            runCatching { player?.release() }
        }
    }
    LaunchedEffect(playing, player) {
        while (playing && player != null) {
            position = runCatching { player.currentPosition.toLong() }.getOrDefault(0L)
            if (!player.isPlaying) playing = false
            delay(300)
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("${formatTime(position, "H24")} / ${formatTime(duration, "H24")}")
        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = {
                if (player == null) return@Button
                if (playing) {
                    player.pause()
                    playing = false
                } else {
                    if (player.currentPosition >= player.duration - 200) player.seekTo(0)
                    player.start()
                    playing = true
                }
            }
        ) {
            Text(if (playing) "Pause" else "Play")
        }
    }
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

@Composable
fun AudioRecorderDialog(onDismiss: () -> Unit, onSaved: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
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
                error = null
            }
            .onFailure { error = it.message ?: "cannot start recording" }
    }

    fun stop(save: Boolean) {
        val current = recorder
        recorder = null
        recording = false
        runCatching {
                current?.stop()
                current?.release()
            }
            .onFailure { error = it.message ?: "cannot stop recording" }
        if (save) {
            if (file.exists() && file.length() > 0) onSaved(file.absolutePath)
            else error = "recording is empty"
        } else {
            file.delete()
            onDismiss()
        }
    }

    LaunchedEffect(recording) {
        while (recording) {
            elapsed += 1000L
            delay(1000)
        }
    }
    LaunchedEffect(Unit) {
        start()
    }

    AlertDialog(
        onDismissRequest = { stop(false) },
        title = { Text("Record audio") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Recording ${elapsed / 1000}s")
                error?.let {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { stop(true) }, enabled = recording) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = { stop(false) }) { Text("Cancel") }
        },
    )
}

private fun currentLocation(context: Context): Pair<Double, Double>? {
    val hasPermission =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
    if (!hasPermission) return null
    val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
    for (provider in providers) {
        val location =
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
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
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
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
                        TextButton(
                            onClick = { openLocation(context, lat, lng) }
                        ) {
                            Text("Open map")
                        }
                    }
                }
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (lat != null && lng != null) onPick(lat, lng)
                },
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

private fun loadContactInfo(context: Context, uri: Uri): ContactInfo? {
    val resolver = context.contentResolver
    val projection =
        arrayOf(
            ContactsContract.Data.CONTACT_ID,
            ContactsContract.Data.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Email.ADDRESS,
            ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS,
        )
    val id =
        runCatching {
                resolver
                    .query(uri, arrayOf(ContactsContract.Contacts._ID), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    }
            }
            .getOrNull()
    val selectedId =
        id
            ?: runCatching { uri.lastPathSegment?.substringAfterLast('/') }.getOrNull()
            ?: return null
    val name = StringBuilder()
    val phones = mutableListOf<String>()
    val emails = mutableListOf<String>()
    val addresses = mutableListOf<String>()
    runCatching {
        resolver
            .query(
                ContactsContract.Data.CONTENT_URI,
                projection,
                ContactsContract.Data.CONTACT_ID + " = ?",
                arrayOf(selectedId),
                null,
            )
            ?.use { cursor ->
                while (cursor.moveToNext()) {
                    val display = cursor.getString(1)
                    if (!display.isNullOrEmpty()) {
                        name.setLength(0)
                        name.append(display)
                    }
                    cursor.getString(2)?.takeIf { it.isNotBlank() }?.let { phones.add(it) }
                    cursor.getString(3)?.takeIf { it.isNotBlank() }?.let { emails.add(it) }
                    cursor.getString(4)?.takeIf { it.isNotBlank() }?.let { addresses.add(it) }
                }
            }
    }
    val displayName = name.toString().trim()
    if (displayName.isEmpty() && phones.isEmpty() && emails.isEmpty()) return null
    val parts = displayName.split(" ", limit = 2)
    return ContactInfo(
        name = displayName,
        firstName = parts.firstOrNull().orEmpty(),
        lastName = parts.getOrNull(1).orEmpty(),
        phones = phones.distinct(),
        emails = emails.distinct(),
        addresses = addresses.distinct(),
    )
}

@Composable
fun ContactEditorDialog(
    initial: ContactInfo?,
    onDismiss: () -> Unit,
    onSave: (ContactInfo) -> Unit,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var first by remember { mutableStateOf(initial?.firstName.orEmpty()) }
    var last by remember { mutableStateOf(initial?.lastName.orEmpty()) }
    var phones by remember { mutableStateOf(initial?.phones.orEmpty().joinToString("\n")) }
    var emails by remember { mutableStateOf(initial?.emails.orEmpty().joinToString("\n")) }
    var addresses by remember { mutableStateOf(initial?.addresses.orEmpty().joinToString("\n")) }
    var message by remember { mutableStateOf<String?>(null) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
            if (uri != null) {
                val loaded = loadContactInfo(context, uri)
                if (loaded != null) {
                    name = loaded.name.orEmpty()
                    first = loaded.firstName.orEmpty()
                    last = loaded.lastName.orEmpty()
                    phones = loaded.phones.joinToString("\n")
                    emails = loaded.emails.joinToString("\n")
                    addresses = loaded.addresses.joinToString("\n")
                    message = null
                } else {
                    message = "Cannot read this contact"
                }
            }
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New contact" else "Edit contact") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { picker.launch(null) }) { Text("Pick contact") }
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
