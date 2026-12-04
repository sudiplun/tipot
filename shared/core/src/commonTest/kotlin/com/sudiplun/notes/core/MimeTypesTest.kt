package com.sudiplun.notes.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class MimeTypesTest {
    @Test
    fun mapsCommonExtensionsCaseInsensitively() {
        assertEquals("image/png", MimeTypes.fromName("cat.PNG"))
        assertEquals("image/jpeg", MimeTypes.fromName("a.jpeg"))
        assertEquals("application/pdf", MimeTypes.fromName("report.pdf"))
        assertNull(MimeTypes.fromName("no-extension"))
    }

    @Test
    fun splitsTheMimeDirectoryAndExtension() {
        assertEquals("image", MimeTypes.directory("image/png"))
        assertEquals("png", MimeTypes.extension("dir/cat.png"))
        assertEquals("", MimeTypes.extension("no-extension"))
        assertEquals("", MimeTypes.extension("trailing."))
    }

    @Test
    fun parsesStoredMediaData() {
        val info = MediaData.parse(
            """{"path":"/docs/image/abc.png","mime":"image/png",""" +
                """"name":"abc.png","size":42}""",
        )
        assertEquals("/docs/image/abc.png", info?.path)
        assertEquals("image/png", info?.mime)
        assertEquals("abc.png", info?.name)
        assertEquals(42L, info?.size)
        assertNull(info?.title)

        val document = MediaData.parse(
            """{"path":"/docs/application/x","title":"report.pdf"}""",
        )
        assertEquals("report.pdf", document?.title)
        assertNull(document?.size)

        assertNull(MediaData.parse(null))
        assertNull(MediaData.parse("not json"))
    }

    @Test
    fun parsesVideoAndAudioData() {
        val video = MediaData.parse(
            """{"path":"/docs/video/v.mp4","mime":"video/mp4",""" +
                """"name":"v.mp4","size":10,"aspect":1.5,"duration":"00:12"}""",
        )
        assertEquals(1.5, video?.aspect)
        assertEquals("00:12", video?.duration)

        val audio = MediaData.parse(
            """{"path":"/docs/audio/a.mp3","duration":"01:05"}""",
        )
        assertNull(audio?.aspect)
        assertEquals("01:05", audio?.duration)
    }

    @Test
    fun formatsMediaDurationsLikeFlutter() {
        assertEquals("00:05", MediaDurations.format(5))
        assertEquals("01:05", MediaDurations.format(65))
        assertEquals("01:00:00", MediaDurations.format(3600))
        assertEquals("02:03:04", MediaDurations.format(7384))
    }

    @Test
    fun parsesStoredContactData() {
        val contact = ContactData.parse(
            """{"name":"Ada","first":"Ada","last":"Lovelace",""" +
                """"phones":["555-0100"],"emails":["a@b.c"],"addresses":["12 St James's Square"]}""",
        )
        assertEquals("Ada", contact?.name)
        assertEquals("Ada", contact?.firstName)
        assertEquals("Lovelace", contact?.lastName)
        assertEquals(listOf("555-0100"), contact?.phones)
        assertEquals(listOf("a@b.c"), contact?.emails)
        assertEquals(listOf("12 St James's Square"), contact?.addresses)

        assertNull(ContactData.parse(null))
        assertNull(ContactData.parse("not json"))
    }

    @Test
    fun parsesStoredLocationData() {
        assertEquals(
            GeoPosition(51.5, -0.12),
            LocationData.parse("{\"lat\":51.5,\"lng\":-0.12}"),
        )
        assertNull(LocationData.parse("{\"lat\":51.5}"))
        assertNull(LocationData.parse(null))
        assertNull(LocationData.parse("not json"))
    }
}
