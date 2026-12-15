package app.korvy.launcher

import app.korvy.launcher.core.ShareLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareLinkTest {
    @Test fun playSharesTheStorePageWithAShareTagOnly() {
        val l = ShareLink.forFlavor("play")
        assertTrue(l.startsWith("https://play.google.com/store/apps/details?id=app.korvy.launcher&referrer="))
        assertEquals("utm_source=korvy&utm_medium=share", java.net.URLDecoder.decode(l.substringAfter("referrer="), "UTF-8"))
    }

    @Test fun fossSharesTheSiteWithNoGoogleLink() {
        val l = ShareLink.forFlavor("foss")
        assertEquals("https://korvy.app", l)
        assertFalse(l.contains("google"))
    }
}
