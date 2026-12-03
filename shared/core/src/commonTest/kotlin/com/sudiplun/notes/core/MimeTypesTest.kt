package com.sudiplun.notes.core

import kotlin.test.Test
import kotlin.test.assertEquals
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
}
