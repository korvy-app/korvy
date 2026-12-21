package app.korvy.launcher

import app.korvy.launcher.core.Reloader
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReloaderTest {
    private var reads = 0
    private var failures = 0
    private val published = ArrayList<Int>()
    private val reloader = Reloader(listOf(100L, 200L), read = {
        reads++
        if (failures > 0) { failures--; throw RuntimeException("system is restarting") }
        reads
    }, publish = { published += it })

    @Test fun `a working read publishes at once`() = runTest {
        reloader.reload()
        assertEquals(listOf(1), published)
        assertEquals(0L, currentTime)
    }

    @Test fun `a failed read is tried again`() = runTest {
        failures = 2
        reloader.reload()
        assertEquals(listOf(3), published)
        assertEquals(300L, currentTime)
        assertFalse(reloader.failed)
    }

    @Test fun `when every try fails the old value stays, and a later reload recovers`() = runTest {
        reloader.reload()
        failures = 3
        reloader.reload()
        assertEquals(listOf(1), published)
        assertTrue(reloader.failed)
        reloader.reload()
        assertEquals(2, published.size)
        assertFalse(reloader.failed)
    }

    @Test fun `requests made during a retry share one read`() = runTest {
        failures = 1
        launch { reloader.reload() }
        runCurrent()
        repeat(20) { launch { reloader.reload() } }
        testScheduler.advanceUntilIdle()
        assertEquals(2, reads) // the failed one and the one that answered all 21
        assertEquals(1, published.size)
    }

    @Test fun `a request after a finished read reads again`() = runTest {
        reloader.reload(); reloader.reload()
        assertEquals(2, reads)
    }
}
