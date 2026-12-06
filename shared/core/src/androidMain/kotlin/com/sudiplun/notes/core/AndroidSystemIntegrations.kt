package com.sudiplun.notes.core

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.OpenableColumns
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

class AndroidSystemIntegrations(private val activity: ComponentActivity) :
    ShareService,
    UrlLauncher,
    AppFileOpener,
    FilePicker,
    MediaPicker,
    ContactDirectory,
    LocationService,
    MicrophoneService {
    private val context: Context
        get() = activity.applicationContext

    private var pendingShare: CompletableDeferred<Boolean>? = null
    private var pendingPicked: CompletableDeferred<List<Uri>>? = null
    private var pendingSave: CompletableDeferred<Boolean>? = null
    private var pendingSaveBytes: ByteArray? = null
    private var pendingContent: CompletableDeferred<Uri?>? = null
    private var pendingPicture: CompletableDeferred<String?>? = null
    private var pendingVideo: CompletableDeferred<String?>? = null
    private var pendingVideoTarget: File? = null
    private var pendingPermission: CompletableDeferred<Boolean>? = null
    private var locationPermissionRequested = false

    private val shareLauncher: ActivityResultLauncher<Intent> =
        activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            result ->
            pendingShare?.complete(result.resultCode != Activity.RESULT_CANCELED)
            pendingShare = null
        }

    private val openDocumentLauncher: ActivityResultLauncher<Array<String>> =
        activity.registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris
            ->
            pendingPicked?.complete(uris)
            pendingPicked = null
        }

    private val saveDocumentLauncher: ActivityResultLauncher<String> =
        activity.registerForActivityResult(
            ActivityResultContracts.CreateDocument("application/octet-stream")
        ) { uri ->
            val deferred = pendingSave
            val bytes = pendingSaveBytes
            pendingSave = null
            pendingSaveBytes = null
            if (uri == null || bytes == null) {
                deferred?.complete(false)
                return@registerForActivityResult
            }
            val written =
                runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                            ?: error("no output stream")
                    }
                    .isSuccess
            deferred?.complete(written)
        }

    private val contentLauncher: ActivityResultLauncher<String> =
        activity.registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            pendingContent?.complete(uri)
            pendingContent = null
        }

    private val takePictureLauncher: ActivityResultLauncher<Void?> =
        activity.registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
            val deferred = pendingPicture
            pendingPicture = null
            if (bitmap == null) {
                deferred?.complete(null)
                return@registerForActivityResult
            }
            deferred?.complete(runCatching { saveBitmap(bitmap) }.getOrNull())
        }

    private val takeVideoLauncher: ActivityResultLauncher<Uri> =
        activity.registerForActivityResult(ActivityResultContracts.TakeVideo()) { _ ->
            val deferred = pendingVideo
            val target = pendingVideoTarget
            pendingVideo = null
            pendingVideoTarget = null
            deferred?.complete(target?.takeIf { it.length() > 0 }?.absolutePath)
        }

    private val permissionLauncher: ActivityResultLauncher<String> =
        activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            pendingPermission?.complete(granted)
            pendingPermission = null
        }

    override suspend fun share(content: ShareContent): Boolean {
        if (content.isEmpty) return false
        val intent = runCatching { buildShareIntent(content) }.getOrNull() ?: return false
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val chooser = Intent.createChooser(intent, null)
        return withContext(Dispatchers.Main) {
            await<Boolean>({ pendingShare = it }) { shareLauncher.launch(chooser) }
        }
    }

    private fun buildShareIntent(content: ShareContent): Intent {
        val text = content.text
        return when (content.files.size) {
            0 -> Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            1 -> {
                val file = File(content.files.first())
                Intent(Intent.ACTION_SEND)
                    .setType(mimeTypeOf(file))
                    .putExtra(Intent.EXTRA_STREAM, fileUri(file))
                    .apply { if (text != null) putExtra(Intent.EXTRA_TEXT, text) }
            }
            else -> {
                val uris = content.files.map { fileUri(File(it)) }
                Intent(Intent.ACTION_SEND_MULTIPLE)
                    .setType(mimeTypeOf(File(content.files.first())))
                    .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                    .apply { if (text != null) putExtra(Intent.EXTRA_TEXT, text) }
            }
        }
    }

    override suspend fun canLaunch(url: String): Boolean =
        runCatching {
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .resolveActivity(context.packageManager) != null
            }
            .getOrDefault(false)

    override suspend fun launch(url: String): Boolean =
        runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                true
            }
            .getOrDefault(false)

    override suspend fun open(path: String): Boolean =
        runCatching {
                val file = File(path)
                context.startActivity(
                    Intent(Intent.ACTION_VIEW)
                        .setDataAndType(fileUri(file), mimeTypeOf(file))
                        .addFlags(
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK
                        )
                )
                true
            }
            .getOrDefault(false)

    override suspend fun pickFiles(allowedExtensions: List<String>): List<PickedFile> {
        val mimeTypes = mimeTypesFor(allowedExtensions)
        val uris =
            withContext(Dispatchers.Main) {
                await<List<Uri>>({ pendingPicked = it }) { openDocumentLauncher.launch(mimeTypes) }
            }
        return withContext(Dispatchers.IO) {
            uris.mapNotNull { runCatching { copyToCache(it, null) }.getOrNull() }
        }
    }

    override suspend fun saveFile(fileName: String, bytes: ByteArray): Boolean =
        withContext(Dispatchers.Main) {
            await<Boolean>({ pendingSave = it }, before = { pendingSaveBytes = bytes }) {
                saveDocumentLauncher.launch(fileName)
            }
        }

    override suspend fun pick(kind: MediaKind, source: MediaSource): String? =
        when (source) {
            MediaSource.Gallery ->
                withContext(Dispatchers.Main) {
                    val uri =
                        await<Uri?>({ pendingContent = it }) {
                            contentLauncher.launch(
                                if (kind == MediaKind.Image) "image/*" else "video/*"
                            )
                        } ?: return@withContext null
                    withContext(Dispatchers.IO) {
                        copyToCache(uri, if (kind == MediaKind.Image) "jpg" else "mp4").path
                    }
                }
            MediaSource.Camera ->
                withContext(Dispatchers.Main) {
                    if (kind == MediaKind.Image) {
                        await<String?>({ pendingPicture = it }) { takePictureLauncher.launch(null) }
                    } else {
                        await<String?>(
                            install = { pendingVideo = it },
                            before = { pendingVideoTarget = newCaptureFile("mp4") },
                        ) {
                            takeVideoLauncher.launch(fileUri(pendingVideoTarget!!))
                        }
                    }
                }
        }

    override suspend fun requestReadWrite(): Boolean =
        ensurePermission(Manifest.permission.READ_CONTACTS)

    override suspend fun all(): List<ContactEntry> =
        withContext(Dispatchers.IO) {
            val contacts = mutableListOf<ContactEntry>()
            val projection =
                arrayOf(
                    ContactsContract.Contacts._ID,
                    ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                    ContactsContract.Contacts.PHOTO_THUMBNAIL_URI,
                    ContactsContract.Contacts.HAS_PHONE_NUMBER,
                )
            context.contentResolver
                .query(
                    ContactsContract.Contacts.CONTENT_URI,
                    projection,
                    null,
                    null,
                    "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} ASC",
                )
                ?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val id = cursor.getString(0) ?: continue
                        val phones = if (cursor.getInt(3) > 0) phonesOf(id) else emptyList()
                        val thumbnail = cursor.getString(2)?.let { loadBytes(Uri.parse(it)) }
                        contacts +=
                            ContactEntry(
                                id = id,
                                displayName = cursor.getString(1),
                                firstName = nameOf(id, StructuredName.GIVEN_NAME),
                                lastName = nameOf(id, StructuredName.FAMILY_NAME),
                                phones = phones,
                                emails = valuesOf(Email.CONTENT_URI, Email.ADDRESS, id),
                                addresses =
                                    valuesOf(
                                        StructuredPostal.CONTENT_URI,
                                        StructuredPostal.FORMATTED_ADDRESS,
                                        id,
                                    ),
                                photoThumbnail = thumbnail,
                            )
                    }
                }
            contacts
        }

    override suspend fun openSettings() {
        val intent =
            Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null),
                )
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    private fun phonesOf(contactId: String): List<String> =
        valuesOf(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            contactId,
        )

    private fun nameOf(contactId: String, column: String): String? {
        var name: String? = null
        context.contentResolver
            .query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(column),
                "${ContactsContract.Data.CONTACT_ID} = ? AND " +
                    "${ContactsContract.Data.MIMETYPE} = ?",
                arrayOf(contactId, StructuredName.CONTENT_ITEM_TYPE),
                null,
            )
            ?.use { cursor -> if (cursor.moveToFirst()) name = cursor.getString(0) }
        return name
    }

    private fun valuesOf(uri: Uri, column: String, contactId: String): List<String> {
        val values = mutableListOf<String>()
        context.contentResolver
            .query(
                uri,
                arrayOf(column),
                "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                arrayOf(contactId),
                null,
            )
            ?.use { cursor ->
                while (cursor.moveToNext()) {
                    cursor.getString(0)?.takeIf { it.isNotEmpty() }?.let(values::add)
                }
            }
        return values
    }

    private fun loadBytes(uri: Uri): ByteArray? =
        runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
            .getOrNull()

    override suspend fun isServiceEnabled(): Boolean =
        withContext(Dispatchers.Main) {
            val manager = locationManager() ?: return@withContext false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                manager.isLocationEnabled
            } else {
                manager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                    manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            }
        }

    override suspend fun checkPermission(): LocationPermission =
        when {
            hasFineLocation() -> LocationPermission.Granted
            locationPermissionRequested &&
                !activity.shouldShowRequestPermissionRationale(
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) -> LocationPermission.DeniedForever
            else -> LocationPermission.Denied
        }

    override suspend fun requestPermission(): LocationPermission {
        locationPermissionRequested = true
        return if (ensurePermission(Manifest.permission.ACCESS_FINE_LOCATION)) {
            LocationPermission.Granted
        } else {
            checkPermission()
        }
    }

    override suspend fun lastKnown(): GeoPosition? =
        withContext(Dispatchers.Main) {
            val manager = locationManager() ?: return@withContext null
            runCatching {
                    manager
                        .getProviders(true)
                        .mapNotNull { manager.getLastKnownLocation(it) }
                        .maxByOrNull { it.time }
                        ?.toGeoPosition()
                }
                .getOrNull()
        }

    @Suppress("DEPRECATION")
    override suspend fun current(): GeoPosition? =
        withContext(Dispatchers.Main) {
            val manager = locationManager() ?: return@withContext null
            val provider =
                when {
                    manager.isProviderEnabled(LocationManager.GPS_PROVIDER) ->
                        LocationManager.GPS_PROVIDER
                    manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ->
                        LocationManager.NETWORK_PROVIDER
                    else -> return@withContext null
                }
            suspendCancellableCoroutine { continuation ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val signal = CancellationSignal()
                    continuation.invokeOnCancellation { signal.cancel() }
                    manager.getCurrentLocation(provider, signal, context.mainExecutor) { location ->
                        if (continuation.isActive) continuation.resume(location?.toGeoPosition())
                    }
                } else {
                    val listener =
                        object : LocationListener {
                            override fun onLocationChanged(location: Location) {
                                manager.removeUpdates(this)
                                if (continuation.isActive)
                                    continuation.resume(location.toGeoPosition())
                            }

                            override fun onProviderEnabled(provider: String) = Unit

                            override fun onProviderDisabled(provider: String) = Unit

                            override fun onStatusChanged(
                                provider: String?,
                                status: Int,
                                extras: Bundle?,
                            ) = Unit
                        }
                    continuation.invokeOnCancellation { manager.removeUpdates(listener) }
                    manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                }
            }
        }

    override suspend fun openAppSettings() {
        val intent =
            Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    private fun locationManager(): LocationManager? =
        context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    override suspend fun requestAccess(): Boolean =
        ensurePermission(Manifest.permission.RECORD_AUDIO)

    private fun hasFineLocation(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private suspend fun ensurePermission(permission: String): Boolean {
        if (
            ContextCompat.checkSelfPermission(context, permission) ==
                PackageManager.PERMISSION_GRANTED
        ) {
            return true
        }
        return withContext(Dispatchers.Main) {
            await<Boolean>({ pendingPermission = it }) { permissionLauncher.launch(permission) }
        }
    }

    private suspend fun <T> await(
        install: (CompletableDeferred<T>) -> Unit,
        before: () -> Unit = {},
        block: () -> Unit,
    ): T {
        val deferred = CompletableDeferred<T>()
        install(deferred)
        before()
        block()
        return deferred.await()
    }

    private fun fileUri(file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    private fun mimeTypeOf(file: File): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"

    private fun mimeTypesFor(extensions: List<String>): Array<String> {
        if (extensions.isEmpty()) return arrayOf("*/*")
        return extensions
            .mapNotNull { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.lowercase()) }
            .ifEmpty { listOf("*/*") }
            .toTypedArray()
    }

    private fun copyToCache(uri: Uri, fallbackExtension: String?): PickedFile {
        val name = displayName(uri) ?: "picked-${UUID.randomUUID()}.${fallbackExtension ?: "bin"}"
        val directory = File(context.cacheDir, PICKED_DIRECTORY).apply { mkdirs() }
        val target = File(directory, safeName(name))
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { input.copyTo(it) }
        } ?: error("cannot read $uri")
        return PickedFile(path = target.absolutePath, name = target.name)
    }

    private fun displayName(uri: Uri): String? =
        runCatching {
                context.contentResolver
                    .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            }
            .getOrNull()

    private fun saveBitmap(bitmap: Bitmap): String {
        val target = newCaptureFile("jpg")
        target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return target.absolutePath
    }

    private fun newCaptureFile(extension: String): File {
        val directory = File(context.cacheDir, PICKED_DIRECTORY).apply { mkdirs() }
        return File(directory, "capture-${UUID.randomUUID()}.$extension")
    }

    private fun safeName(name: String): String =
        name.substringAfterLast('/').substringAfterLast('\\').ifBlank {
            "picked-${UUID.randomUUID()}"
        }

    private fun Location.toGeoPosition() = GeoPosition(latitude, longitude)

    private companion object {
        const val PICKED_DIRECTORY = "picked"
    }
}
