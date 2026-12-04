package com.sudiplun.notes.core

/**
 * Platform services the Flutter app reached through plugins:
 *
 * | Flutter plugin | KMP contract |
 * | --- | --- |
 * | `share_plus` | [ShareService] |
 * | `url_launcher` | [UrlLauncher] |
 * | `open_filex` | [AppFileOpener] |
 * | `file_picker` | [FilePicker] |
 * | `image_picker` | [MediaPicker] |
 * | `flutter_contacts` | [ContactDirectory] |
 * | `geolocator` | [LocationService] |
 *
 * Android implementations use system intents; the desktop implementations are
 * limited to what the Flutter app supports on Linux (opening URLs and files,
 * picking files through zenity/kdialog). Sharing from the item UI, contacts and
 * location are mobile-only in the Flutter app.
 */

/** A file chosen through the document or media picker. */
data class PickedFile(
    /** Real filesystem path, not a content URI: pickers copy into app storage. */
    val path: String,
    val name: String,
    val mimeType: String? = null,
)

/** Port of `ShareParams`: text and/or files handed to the system share sheet. */
data class ShareContent(
    val text: String? = null,
    val files: List<String> = emptyList(),
) {
    val isEmpty: Boolean
        get() = text.isNullOrBlank() && files.isEmpty()
}

/** `image_picker` `ImageSource`. */
enum class MediaSource { Camera, Gallery }

/** `image_picker` image vs video capture. */
enum class MediaKind { Image, Video }

data class GeoPosition(val latitude: Double, val longitude: Double)

/** `geolocator`'s `LocationPermission`. */
enum class LocationPermission { Denied, DeniedForever, Granted }

/** A contact entry, mirroring the properties the Flutter picker reads. */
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
    /** Opens the system share sheet. Returns false when nothing was shared. */
    suspend fun share(content: ShareContent): Boolean
}

interface UrlLauncher {
    /** `url_launcher`'s `canLaunchUrl`. */
    suspend fun canLaunch(url: String): Boolean

    /** `url_launcher`'s `launchUrl`. */
    suspend fun launch(url: String): Boolean
}

interface AppFileOpener {
    /** `OpenFilex.open`: hands the file to the system's default handler. */
    suspend fun open(path: String): Boolean
}

interface FilePicker {
    /**
     * `FilePicker.pickFiles` with `allowedExtensions`; an empty list means any
     * file. Returns an empty list when the user cancels.
     */
    suspend fun pickFiles(allowedExtensions: List<String> = emptyList()): List<PickedFile>

    /**
     * `FilePicker.saveFile`: asks for a destination and writes [bytes] there.
     * Returns false when the user cancels or the write fails.
     */
    suspend fun saveFile(fileName: String, bytes: ByteArray): Boolean
}

interface MediaPicker {
    /**
     * `ImagePicker().pickImage` / `pickVideo`. Returns the local path of the
     * captured or selected media, or null when the user cancels.
     */
    suspend fun pick(kind: MediaKind, source: MediaSource): String?
}

interface ContactDirectory {
    /** `FlutterContacts.permissions.request(PermissionType.readWrite)`. */
    suspend fun requestReadWrite(): Boolean

    /** `FlutterContacts.getAll` with name, phone and thumbnail properties. */
    suspend fun all(): List<ContactEntry>

    /** `FlutterContacts.permissions.openSettings()`. */
    suspend fun openSettings()
}

interface LocationService {
    /** `Geolocator.isLocationServiceEnabled`. */
    suspend fun isServiceEnabled(): Boolean

    /** `Geolocator.checkPermission`. */
    suspend fun checkPermission(): LocationPermission

    /** `Geolocator.requestPermission`. */
    suspend fun requestPermission(): LocationPermission

    /** `Geolocator.getLastKnownPosition`. */
    suspend fun lastKnown(): GeoPosition?

    /** `Geolocator.getCurrentPosition` with high accuracy. */
    suspend fun current(): GeoPosition?

    /** `Geolocator.openAppSettings`. */
    suspend fun openAppSettings()
}

/**
 * The microphone permission behind `record`'s `AudioRecorder.hasPermission`.
 *
 * Desktop has no runtime permission, so the JVM implementation grants it.
 */
interface MicrophoneService {
    /** Requests `RECORD_AUDIO` and reports whether recording may start. */
    suspend fun requestAccess(): Boolean
}

/**
 * The map links the Flutter app builds in `getMapUrls`; they are also used in
 * shared notes, so the exact strings must not change.
 */
object MapLinks {
    fun google(latitude: Double, longitude: Double): String =
        "https://www.google.com/maps/search/?api=1&query=$latitude,$longitude"

    fun apple(latitude: Double, longitude: Double): String =
        "https://maps.apple.com/?q=$latitude,$longitude"

    /** Both links in share order: Google first, then Apple. */
    fun forSharing(latitude: Double, longitude: Double): List<String> =
        listOf(google(latitude, longitude), apple(latitude, longitude))

    /**
     * Port of `openLocationInMap`: Google Maps when launchable, then Apple
     * Maps, then the Google Maps URL in a browser.
     */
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

/** Outcome of [LocationAccess.current]. */
sealed interface LocationResult {
    data class Position(val position: GeoPosition) : LocationResult
    data object ServiceDisabled : LocationResult
    data class PermissionDenied(val permanently: Boolean) : LocationResult
    data object Unavailable : LocationResult
}

/**
 * The permission flow from `page_location_pick.dart`, kept out of the Compose
 * layer so it can be tested: check the service, then the permission, request
 * it once when still undecided, and only then read a fix.
 */
class LocationAccess(private val service: LocationService) {

    /** `_getLastLocation`: silent; no prompt, no position without permission. */
    suspend fun lastKnownIfPermitted(): GeoPosition? {
        if (!service.isServiceEnabled()) return null
        if (service.checkPermission() != LocationPermission.Granted) return null
        return service.lastKnown()
    }

    /** `_getCurrentLocation`, including the one-time permission request. */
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

// Desktop / unsupported fallbacks. Each mirrors what the Flutter app does on
// Linux: contacts and geolocation are unavailable, sharing lives in mobile UI.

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

/** Aggregate the app holds after platform construction. */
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
    /** Convenience for `openLocationInMap`. */
    suspend fun openLocation(latitude: Double, longitude: Double): Boolean =
        MapLinks.open(latitude, longitude, urlLauncher)
}
