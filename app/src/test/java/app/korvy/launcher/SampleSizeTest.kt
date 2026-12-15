package app.korvy.launcher

import app.korvy.launcher.core.SampleSize
import org.junit.Assert.assertEquals
import org.junit.Test

class SampleSizeTest {
    @Test fun smallOrUnknownImagesStayFull() {
        assertEquals(1, SampleSize.forLongSide(96, 96, 256))
        assertEquals(1, SampleSize.forLongSide(256, 100, 256))
        assertEquals(1, SampleSize.forLongSide(0, 0, 256))
        assertEquals(1, SampleSize.forLongSide(-1, -1, 256))
    }

    @Test fun bigImagesShrinkButNotBelowTheTarget() {
        assertEquals(2, SampleSize.forLongSide(512, 300, 256))   // 512 → 256
        assertEquals(2, SampleSize.forLongSide(1000, 800, 256))  // 1000 → 500 (÷4 would be 250, too small)
        assertEquals(16, SampleSize.forLongSide(4000, 6000, 256)) // 6000 → 375
        assertEquals(2, SampleSize.forLongSide(9248, 6936, 2340)) // 50 MP photo, 2340-px screen → 4624 (÷4 = 2312, too small)
    }
}
