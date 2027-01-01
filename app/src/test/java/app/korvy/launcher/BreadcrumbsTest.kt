package app.korvy.launcher

import app.korvy.launcher.core.Breadcrumbs
import app.korvy.launcher.core.CrashText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import java.util.TimeZone

class BreadcrumbsTest {
    private val utc = TimeZone.getTimeZone("UTC")

    @Test fun keepsOnlyTheNewest() {
        var t = 0L
        val b = Breadcrumbs(max = 3) { t++ }
        listOf("a", "b", "c", "d", "e").forEach(b::add)
        assertEquals(listOf("c", "d", "e"), b.all().map { it.what })
    }

    @Test fun encodeDecodeRoundTrip() {
        var t = 1000L
        val b = Breadcrumbs { t += 5; t }
        b.add("opened\tthe\ndrawer"); b.add("home page 2 of 3")
        val back = Breadcrumbs.decode(Breadcrumbs.encode(b.all()))
        assertEquals(b.all(), back)
        assertEquals("opened the drawer", back[0].what)
    }

    @Test fun decodeSkipsJunk() {
        assertEquals(1, Breadcrumbs.decode("garbage\n12\tok\n\tno time\n").size)
    }

    @Test fun formatIsReadable() {
        val s = Breadcrumbs.format(listOf(Breadcrumbs.Crumb(3_723_004L, "held a widget")), utc)
        assertEquals("01:02:03.004  held a widget", s)
    }

    @Test fun summaryFitsAndIsNewestFirst() {
        val list = (1..40).map { Breadcrumbs.Crumb(it.toLong(), "crumb number $it") }
        val s = Breadcrumbs.summary(list)
        assertTrue(s.size <= 128)
        assertTrue(String(s).startsWith("crumb number 40|crumb number 39"))
    }

    @Test fun mainThreadIsCut() {
        val trace = """
            ----- pid 123 at 2026-12-30 -----
            Cmd line: app.korvy.launcher

            "Signal Catcher" tid=5 Runnable
              at x

            "main" tid=1 Blocked
              at android.app.ResourcesManager.getAdjustedDisplay
              at app.korvy.launcher.ui.LauncherViewModel.screenDp

            "DefaultDispatcher-worker-2" tid=19 Native
              at other
        """.trimIndent()
        val m = CrashText.mainThread(trace)
        assertTrue(m.contains("\"main\" tid=1 Blocked"))
        assertTrue(m.contains("screenDp"))
        assertTrue(m.contains("Cmd line"))
        assertFalse(m.contains("DefaultDispatcher"))
        assertFalse(m.contains("Signal Catcher"))
    }

    @Test fun reportHasTheParts() {
        val r = CrashText.report("Freeze", 0L, "0.19.14 (54)", "Pixel 4a, Android 13", "trace here",
            listOf(Breadcrumbs.Crumb(0L, "opened the app drawer")), utc)
        assertTrue(r.startsWith("Freeze at 1970-01-01 00:00:00 +0000"))
        assertTrue(r.contains("00:00:00.000  opened the app drawer"))
        assertTrue(r.endsWith("trace here\n"))
    }
}
