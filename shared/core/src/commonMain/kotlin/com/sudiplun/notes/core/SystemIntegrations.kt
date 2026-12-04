package com.sudiplun.notes.core

data class PickedFile(
    val path: String,
    val name: String,
    val mimeType: String? = null,
)

data class ShareContent(
    val text: String? = null,
    val files: List<String> = emptyList(),
) {
    val isEmpty: Boolean
        get() = text.isNullOrBlank() && files.isEmpty()
}

enum class MediaSource { Camera, Gallery }

enum class MediaKind { Image, Video }

data class GeoPosition(val latitude: Double, val longitude: Double)

enum class LocationPermission { Denied, DeniedForever, Granted }

data class ContactEntry(
    val id: String,
    val displayName: String?,
    val firstName: String? = null,
    val lastName: String? = null,
    val phones: List<String> = emptyList(),
    val emails: List<String> = emptyList(),
    val addresses: List<String> = emptyList(),
    val photoThumbnail: ByteArray? = null,
)

interface ShareService {
    suspend fun share(content: ShareContent): Boolean
}

interface UrlLauncher {
    suspend fun canLaunch(url: String): Boolean

    suspend fun launch(url: String): Boolean
}

interface AppFileOpener {
    suspend fun open(path: String): Boolean
}

interface FilePicker {
    suspend fun pickFiles(allowedExtensions: List<String> = emptyList()): List<PickedFile>

    suspend fun saveFile(fileName: String, bytes: ByteArray): Boolean
}

interface MediaPicker {
    suspend fun pick(kind: MediaKind, source: MediaSource): String?
}

interface ContactDirectory {
    suspend fun requestReadWrite(): Boolean

    suspend fun all(): List<ContactEntry>

    suspend fun openSettings()
}

interface LocationService {
    suspend fun isServiceEnabled(): Boolean

    suspend fun checkPermission(): LocationPermission

    suspend fun requestPermission(): LocationPermission

    suspend fun lastKnown(): GeoPosition?

    suspend fun current(): GeoPosition?

    suspend fun openAppSettings()
}

interface MicrophoneService {
    suspend fun requestAccess(): Boolean
}

object MapLinks {
    fun google(latitude: Double, longitude: Double): String =
        "https://www.google.com/maps/search/?api=1&query=$latitude,$longitude"

    fun apple(latitude: Double, longitude: Double): String =
        "https://maps.apple.com/?q=$latitude,$longitude"

    fun forSharing(latitude: Double, longitude: Double): List<String> =
        listOf(google(latitude, longitude), apple(latitude, longitude))

    suspend fun open(
        latitude: Double,
        longitude: Double,
        launcher: UrlLauncher,
    ): Boolean {
        val google = google(latitude, longitude)
        if (launcher.canLaunch(google)) return launcher.launch(google)
        val apple = apple(latitude, longitude)
        if (launcher.canLaunch(apple)) return launcher.launch(apple)
        return launcher.launch(google)
    }
}

sealed interface LocationResult {
    data class Position(val position: GeoPosition) : LocationResult
    data object ServiceDisabled : LocationResult
    data class PermissionDenied(val permanently: Boolean) : LocationResult
    data object Unavailable : LocationResult
}

class LocationAccess(private val service: LocationService) {

    suspend fun lastKnownIfPermitted(): GeoPosition? {
        if (!service.isServiceEnabled()) return null
        if (service.checkPermission() != LocationPermission.Granted) return null
        return service.lastKnown()
    }

    suspend fun current(): LocationResult {
        if (!service.isServiceEnabled()) return LocationResult.ServiceDisabled
        var permission = service.checkPermission()
        if (permission == LocationPermission.Denied) {
            permission = service.requestPermission()
        }
        if (permission != LocationPermission.Granted) {
            return LocationResult.PermissionDenied(
                permanently = permission == LocationPermission.DeniedForever,
            )
        }
        return service.current()
            ?.let { LocationResult.Position(it) }
            ?: LocationResult.Unavailable
    }
}

object UnsupportedShareService : ShareService {
    override suspend fun share(content: ShareContent): Boolean = false
}

object UnsupportedUrlLauncher : UrlLauncher {
    override suspend fun canLaunch(url: String): Boolean = false
    override suspend fun launch(url: String): Boolean = false
}

object UnsupportedFilePicker : FilePicker {
    override suspend fun pickFiles(allowedExtensions: List<String>): List<PickedFile> = emptyList()
    override suspend fun saveFile(fileName: String, bytes: ByteArray): Boolean = false
}

object UnsupportedMediaPicker : MediaPicker {
    override suspend fun pick(kind: MediaKind, source: MediaSource): String? = null
}

object UnsupportedContactDirectory : ContactDirectory {
    override suspend fun requestReadWrite(): Boolean = false
    override suspend fun all(): List<ContactEntry> = emptyList()
    override suspend fun openSettings() = Unit
}

object UnsupportedLocationService : LocationService {
    override suspend fun isServiceEnabled(): Boolean = false
    override suspend fun checkPermission(): LocationPermission = LocationPermission.Denied
    override suspend fun requestPermission(): LocationPermission = LocationPermission.Denied
    override suspend fun lastKnown(): GeoPosition? = null
    override suspend fun current(): GeoPosition? = null
    override suspend fun openAppSettings() = Unit
}

object UnsupportedFileOpener : AppFileOpener {
    override suspend fun open(path: String): Boolean = false
}

object UnsupportedMicrophoneService : MicrophoneService {
    override suspend fun requestAccess(): Boolean = false
}

class SystemIntegrations(
    val share: ShareService = UnsupportedShareService,
    val urlLauncher: UrlLauncher = UnsupportedUrlLauncher,
    val filePicker: FilePicker = UnsupportedFilePicker,
    val mediaPicker: MediaPicker = UnsupportedMediaPicker,
    val contacts: ContactDirectory = UnsupportedContactDirectory,
    val location: LocationService = UnsupportedLocationService,
    val fileOpener: AppFileOpener = UnsupportedFileOpener,
    val microphone: MicrophoneService = UnsupportedMicrophoneService,
) {
    suspend fun openLocation(latitude: Double, longitude: Double): Boolean =
        MapLinks.open(latitude, longitude, urlLauncher)
}
