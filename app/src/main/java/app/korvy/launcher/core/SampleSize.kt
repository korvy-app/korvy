package app.korvy.launcher.core

/**
 * BitmapFactory's inSampleSize for decoding an image no bigger than needed: the largest power of two that keeps the
 * long side at least [maxLongSide] (so it never ends up smaller than asked). 1 when the image is already small enough
 * or its size is unknown.
 */
object SampleSize {
    fun forLongSide(width: Int, height: Int, maxLongSide: Int): Int {
        val long = maxOf(width, height)
        if (long <= 0 || maxLongSide <= 0) return 1
        var sample = 1
        while (long / (sample * 2) >= maxLongSide) sample *= 2
        return sample
    }
}
