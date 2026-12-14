package com.bud.ai.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppMatcherTest {
    private fun app(label: String, pkg: String = label.lowercase()) = AppEntry(label, pkg, "$pkg.Main")

    private val apps = listOf(
        app("WhatsApp", "com.whatsapp"),
        app("WhatsApp Business", "com.whatsapp.w4b"),
        app("YouTube", "com.google.android.youtube"),
        app("YouTube Music", "com.google.android.apps.youtube.music"),
        app("Calculator"),
        app("Google Maps", "com.google.android.apps.maps"),
        app("Settings", "com.android.settings"),
    )

    @Test
    fun `exact name wins over longer names`() {
        assertEquals(AppMatch.One(apps[0]), AppMatcher.match("WhatsApp", apps))
        assertEquals(AppMatch.One(apps[2]), AppMatcher.match("youtube", apps))
    }

    @Test
    fun `speech spacing and punctuation are ignored`() {
        assertEquals(AppMatch.One(apps[0]), AppMatcher.match("what's app", apps))
        assertEquals(AppMatch.One(apps[2]), AppMatcher.match("You Tube", apps))
    }

    @Test
    fun `word prefix and small typos match`() {
        assertEquals(AppMatch.One(apps[5]), AppMatcher.match("maps", apps))
        assertEquals(AppMatch.One(apps[4]), AppMatcher.match("calculater", apps))
    }

    @Test
    fun `ambiguous prefix asks`() {
        val m = AppMatcher.match("whats", apps)
        assertTrue(m is AppMatch.Several && m.apps.size == 2)
    }

    @Test
    fun `missing app is reported`() {
        assertEquals(AppMatch.None, AppMatcher.match("Instagram", apps))
        assertEquals(AppMatch.None, AppMatcher.match("", apps))
    }
}

class PhoneNumbersTest {
    @Test
    fun `recognises numbers but not names`() {
        assertTrue(PhoneNumbers.looksLikeNumber("98765 43210"))
        assertTrue(PhoneNumbers.looksLikeNumber("+91-98765-43210"))
        assertFalse(PhoneNumbers.looksLikeNumber("Mom"))
        assertFalse(PhoneNumbers.looksLikeNumber("12"))
    }

    @Test
    fun `dialable keeps plus and digits`() {
        assertEquals("+919876543210", PhoneNumbers.dialable("+91 (98765) 43210"))
        assertEquals("09876543210", PhoneNumbers.dialable("098765-43210"))
    }

    @Test
    fun `international form for WhatsApp`() {
        assertEquals("919876543210", PhoneNumbers.international("98765 43210", "91"))
        assertEquals("919876543210", PhoneNumbers.international("098765 43210", "91"))
        assertEquals("919876543210", PhoneNumbers.international("+91 98765 43210", null))
        assertEquals("919876543210", PhoneNumbers.international("0091 98765 43210", null))
        assertEquals("919876543210", PhoneNumbers.international("919876543210", "91"))
        // Unknown country and no country code: refuse rather than guess.
        assertNull(PhoneNumbers.international("98765 43210", null))
        assertNull(PhoneNumbers.international("12345", "91"))
    }

    @Test
    fun `calling codes`() {
        assertEquals("91", PhoneNumbers.callingCode("IN"))
        assertNull(PhoneNumbers.callingCode("zz"))
        assertNull(PhoneNumbers.callingCode(null))
    }
}
