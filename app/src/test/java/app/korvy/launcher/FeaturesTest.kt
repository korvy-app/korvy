package app.korvy.launcher

import app.korvy.launcher.core.Feature
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeaturesTest {
    @Test fun wakeWordIsOffUntilSwitchedOn() {
        assertFalse(Feature.WAKE_WORD.default)
        assertFalse(Feature.WAKE_WORD.on(emptySet()))
        assertTrue(Feature.WAKE_WORD.on(setOf("wake_word")))
    }

    @Test fun debugOnlyFlagsAreOffInReleases() {
        assertTrue(Feature.PRO_LOCK_TEST.offered(debug = true))
        assertTrue(Feature.PRO_LOCK_TEST.on(setOf("pro_lock_test"), debug = true))
        assertFalse(Feature.PRO_LOCK_TEST.offered(debug = false))
        assertFalse(Feature.PRO_LOCK_TEST.on(setOf("pro_lock_test"), debug = false))
        assertTrue(Feature.WAKE_WORD.offered(debug = false))
    }
}
