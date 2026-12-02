package com.sudiplun.notes.core

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SystemIntegrationsTest {

    private class FakeUrlLauncher(
        private val launchable: Set<String> = emptySet(),
    ) : UrlLauncher {
        val launched = mutableListOf<String>()

        override suspend fun canLaunch(url: String): Boolean = url in launchable

        override suspend fun launch(url: String): Boolean {
            launched += url
            return true
        }
    }

    private class FakeLocation(
        var serviceEnabled: Boolean = true,
        var permission: LocationPermission = LocationPermission.Granted,
        var requestResult: LocationPermission = LocationPermission.Granted,
        var lastKnownPosition: GeoPosition? = GeoPosition(1.0, 2.0),
        var currentPosition: GeoPosition? = GeoPosition(3.0, 4.0),
    ) : LocationService {
        var requests = 0

        override suspend fun isServiceEnabled(): Boolean = serviceEnabled
        override suspend fun checkPermission(): LocationPermission = permission
        override suspend fun requestPermission(): LocationPermission {
            requests++
            permission = requestResult
            return requestResult
        }

        override suspend fun lastKnown(): GeoPosition? = lastKnownPosition
        override suspend fun current(): GeoPosition? = currentPosition
        override suspend fun openAppSettings() = Unit
    }

    // ---- Map links ---------------------------------------------------------

    @Test
    fun mapLinksMatchTheFlutterUrls() {
        assertEquals(
            "https://www.google.com/maps/search/?api=1&query=20.5937,78.9629",
            MapLinks.google(20.5937, 78.9629),
        )
        assertEquals(
            "https://maps.apple.com/?q=20.5937,78.9629",
            MapLinks.apple(20.5937, 78.9629),
        )
        assertEquals(
            listOf(MapLinks.google(1.0, 2.0), MapLinks.apple(1.0, 2.0)),
            MapLinks.forSharing(1.0, 2.0),
        )
    }

    @Test
    fun openLocationPrefersGoogleMaps() = runTest {
        val launcher = FakeUrlLauncher(launchable = setOf(MapLinks.google(1.0, 2.0)))

        assertTrue(MapLinks.open(1.0, 2.0, launcher))
        assertEquals(listOf(MapLinks.google(1.0, 2.0)), launcher.launched)
    }

    @Test
    fun openLocationFallsBackToAppleMaps() = runTest {
        val launcher = FakeUrlLauncher(launchable = setOf(MapLinks.apple(1.0, 2.0)))

        assertTrue(MapLinks.open(1.0, 2.0, launcher))
        assertEquals(listOf(MapLinks.apple(1.0, 2.0)), launcher.launched)
    }

    @Test
    fun openLocationFallsBackToTheBrowser() = runTest {
        val launcher = FakeUrlLauncher()

        assertTrue(MapLinks.open(1.0, 2.0, launcher))
        assertEquals(listOf(MapLinks.google(1.0, 2.0)), launcher.launched)
    }

    // ---- Share content -----------------------------------------------------

    @Test
    fun shareContentIsEmptyWithoutTextOrFiles() {
        assertTrue(ShareContent().isEmpty)
        assertTrue(ShareContent(text = "   ").isEmpty)
        assertFalse(ShareContent(text = "hello").isEmpty)
        assertFalse(ShareContent(files = listOf("/tmp/a.zip")).isEmpty)
    }

    // ---- Location flow -----------------------------------------------------

    @Test
    fun lastKnownIsSilentWhenTheServiceIsDisabled() = runTest {
        val service = FakeLocation(serviceEnabled = false)
        val access = LocationAccess(service)

        assertNull(access.lastKnownIfPermitted())
        assertEquals(0, service.requests)
    }

    @Test
    fun lastKnownIsSilentWithoutPermission() = runTest {
        val service = FakeLocation(permission = LocationPermission.Denied)
        val access = LocationAccess(service)

        assertNull(access.lastKnownIfPermitted())
        assertEquals(0, service.requests, "the last-known lookup must not prompt")
    }

    @Test
    fun lastKnownReturnsTheCachedFixWhenGranted() = runTest {
        val access = LocationAccess(FakeLocation())

        assertEquals(GeoPosition(1.0, 2.0), access.lastKnownIfPermitted())
    }

    @Test
    fun currentReportsADisabledServiceBeforePrompting() = runTest {
        val service = FakeLocation(serviceEnabled = false)
        val access = LocationAccess(service)

        assertEquals(LocationResult.ServiceDisabled, access.current())
        assertEquals(0, service.requests)
    }

    @Test
    fun currentRequestsPermissionOnceThenReturnsTheFix() = runTest {
        val service = FakeLocation(
            permission = LocationPermission.Denied,
            requestResult = LocationPermission.Granted,
        )
        val access = LocationAccess(service)

        assertEquals(LocationResult.Position(GeoPosition(3.0, 4.0)), access.current())
        assertEquals(1, service.requests)
    }

    @Test
    fun currentDoesNotPromptAgainWhenAlreadyGranted() = runTest {
        val service = FakeLocation(permission = LocationPermission.Granted)
        val access = LocationAccess(service)

        assertTrue(access.current() is LocationResult.Position)
        assertEquals(0, service.requests)
    }

    @Test
    fun currentReportsPermanentDenial() = runTest {
        val service = FakeLocation(
            permission = LocationPermission.Denied,
            requestResult = LocationPermission.DeniedForever,
        )
        val access = LocationAccess(service)

        assertEquals(
            LocationResult.PermissionDenied(permanently = true),
            access.current(),
        )
    }

    @Test
    fun currentReportsUnavailableWhenThereIsNoFix() = runTest {
        val service = FakeLocation(currentPosition = null)
        val access = LocationAccess(service)

        assertEquals(LocationResult.Unavailable, access.current())
    }

    // ---- Defaults ----------------------------------------------------------

    @Test
    fun unsupportedDefaultsAreSafe() = runTest {
        val integrations = SystemIntegrations()

        assertFalse(integrations.share.share(ShareContent(text = "x")))
        assertFalse(integrations.urlLauncher.launch("https://example.com"))
        assertTrue(integrations.filePicker.pickFiles().isEmpty())
        assertNull(integrations.mediaPicker.pick(MediaKind.Image, MediaSource.Camera))
        assertFalse(integrations.contacts.requestReadWrite())
        assertTrue(integrations.contacts.all().isEmpty())
        assertNull(integrations.location.current())
        assertFalse(integrations.fileOpener.open("/tmp/a"))
        assertFalse(integrations.openLocation(1.0, 2.0))
    }
}
