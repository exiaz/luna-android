package com.luna.android.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SocialPlatformTest {
    @Test
    fun detectsSessionCookiesPerPlatform() {
        assertTrue(SocialPlatform.Instagram.hasSession(listOf("a=b; sessionid=abc")))
        assertFalse(SocialPlatform.Instagram.hasSession(listOf("sessionid=; x=1", null, "xsessionid=abc")))
        assertTrue(SocialPlatform.Facebook.hasSession(listOf("c_user=1; xs=2")))
        assertFalse(SocialPlatform.Facebook.hasSession(listOf("c_user=1")))
        assertTrue(SocialPlatform.X.hasSession(listOf("auth_token=a", "ct0=b")))
        assertFalse(SocialPlatform.X.hasSession(listOf("auth_token=a")))
        assertTrue(SocialPlatform.TikTok.hasSession(listOf("sid_tt=z")))
        assertTrue(SocialPlatform.Pinterest.hasSession(listOf("_pinterest_sess=\"v\"")))
        assertFalse(SocialPlatform.Pinterest.hasSession(listOf("_pinterest_sess=\"\"")))
    }

    @Test
    fun hostMatchingIsStrict() {
        assertTrue(SocialPlatform.Instagram.ownsHost("i.instagram.com"))
        assertFalse(SocialPlatform.Instagram.ownsHost("evilinstagram.com"))
        assertFalse(SocialPlatform.Instagram.ownsHost("cdninstagram.com"))
        assertTrue(SocialPlatform.X.ownsHost("twitter.com"))
        assertEquals(
            listOf(SocialPlatform.Instagram, SocialPlatform.Threads),
            SocialPlatform.forHost("www.instagram.com"),
        )
        assertTrue(SocialPlatform.entries.all { it.loginUrl.startsWith("https://") })
    }

    @Test
    fun sessionPayloadRoundTripsAndReadsLegacy() {
        val byOrigin = mapOf("https://x.com" to "auth_token=a; ct0=b", "https://twitter.com" to "ct0=c")
        assertEquals(byOrigin, decodeSession(encodeSession(byOrigin), "https://x.com"))
        assertEquals(
            mapOf("https://www.instagram.com" to "sessionid=abc; a=b"),
            decodeSession("sessionid=abc; a=b", "https://www.instagram.com"),
        )
    }
}
