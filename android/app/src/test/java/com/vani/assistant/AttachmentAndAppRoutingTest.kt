package com.vani.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentAndAppRoutingTest {
    @Test
    fun exactOpenCommandGoesToTheAppDirectory() {
        val router = InformationRouter()
        assertEquals(InformationRequest.FindInstalledApp("F-Droid"), router.route("Open the F-Droid app."))
        assertTrue(router.route("Open contacts") is InformationRequest.UseAndroid)
        assertTrue(router.route("How do I open an app?") is InformationRequest.Explain)
    }

    @Test
    fun textReadingIsBoundedAndRejectsBinary() {
        assertEquals(AttachmentText("hello", false), readAttachmentText("hello".byteInputStream()))
        val excerpt = readAttachmentText("x".repeat(18_000).byteInputStream())
        assertTrue(excerpt.excerpt)
        assertEquals(1_800, excerpt.text.length)
        assertThrows(IllegalArgumentException::class.java) { readAttachmentText("x\u0000".byteInputStream()) }
    }
}
