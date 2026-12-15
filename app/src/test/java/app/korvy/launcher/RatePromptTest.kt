package app.korvy.launcher

import app.korvy.launcher.core.RatePrompt
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RatePromptTest {
    private val day = 24L * 60 * 60 * 1000
    private val t0 = 1_800_000_000_000L

    @Test fun afterSevenDaysAsHomeApp() {
        assertFalse(RatePrompt.shouldAsk(t0, t0, alreadyAsked = false, isDefaultHome = true))
        assertFalse(RatePrompt.shouldAsk(t0, t0 + 7 * day - 1, alreadyAsked = false, isDefaultHome = true))
        assertTrue(RatePrompt.shouldAsk(t0, t0 + 7 * day, alreadyAsked = false, isDefaultHome = true))
        assertTrue(RatePrompt.shouldAsk(t0, t0 + 90 * day, alreadyAsked = false, isDefaultHome = true))
    }

    @Test fun onlyOnceAndOnlyWhenUsed() {
        assertFalse(RatePrompt.shouldAsk(t0, t0 + 30 * day, alreadyAsked = true, isDefaultHome = true))
        assertFalse(RatePrompt.shouldAsk(t0, t0 + 30 * day, alreadyAsked = false, isDefaultHome = false))
        assertFalse(RatePrompt.shouldAsk(0, t0, alreadyAsked = false, isDefaultHome = true)) // unknown install time
    }
}
