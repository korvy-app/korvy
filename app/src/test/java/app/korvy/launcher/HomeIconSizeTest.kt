package app.korvy.launcher

import app.korvy.launcher.core.homeIconSizeDp
import org.junit.Assert.assertEquals
import org.junit.Test

/** Play reported a Compose crash drawing a folder with a negative corner: cells shorter than 30 dp gave a negative icon size. */
class HomeIconSizeTest {
    @Test fun tallCellsGetTheFullIcon() = assertEquals(52f, homeIconSizeDp(120f), 0f)
    @Test fun shortCellsShrinkTheIcon() = assertEquals(20f, homeIconSizeDp(50f), 0f)
    @Test fun veryShortCellsNeverGoBelowZero() {
        assertEquals(0f, homeIconSizeDp(30f), 0f)
        assertEquals(0f, homeIconSizeDp(12f), 0f)
        assertEquals(0f, homeIconSizeDp(0f), 0f)
    }
}
