package com.vani.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class LocalToolsPolicyTest {
    @Test
    fun calendarDraftHasExplicitWindowAndRejectsAmbiguousOrInvalidLocalTimes() {
        val zone = ZoneId.of("America/New_York")
        val start = Instant.parse("2027-01-08T21:30:00Z").toEpochMilli()
        assertEquals(EventDraft("Meeting", start, start + 1_800_000), LocalToolsPolicy.calendarDraft(" Meeting ", "2027-01-08", "16:30", zone))
        assertNull(LocalToolsPolicy.calendarDraft("Meeting", "2027-03-14", "02:30", zone))
        assertNull(LocalToolsPolicy.calendarDraft("Meeting", "2027-11-07", "01:30", zone))
        assertNull(LocalToolsPolicy.calendarDraft("Meeting", "2027-02-29", "09:00", zone))
    }

    @Test
    fun dialerRejectsServiceCodesAndNonNumberContent() {
        assertEquals("+919876543210", LocalToolsPolicy.dialNumber("+91 (98765) 43210"))
        assertNull(LocalToolsPolicy.dialNumber("*#06#"))
        assertNull(LocalToolsPolicy.dialNumber("123abc"))
        assertNull(LocalToolsPolicy.dialNumber("123+456"))
        assertEquals("New Delhi & Station", LocalToolsPolicy.destination(" New Delhi & Station "))
        assertNull(LocalToolsPolicy.destination("New\nDelhi"))
    }
}
