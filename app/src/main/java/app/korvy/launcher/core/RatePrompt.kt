package app.korvy.launcher.core

/**
 * When to ask for a store rating: once, ever, after [MIN_DAYS] days of real use (Korvy is the home app),
 * at a pause the user chose (leaving Settings or the assistant), never at startup or while they're busy.
 * Google Play may still decide not to show its card; it's never asked for again either way.
 */
object RatePrompt {
    const val MIN_DAYS = 7
    private const val DAY_MS = 24L * 60 * 60 * 1000

    fun shouldAsk(installedAt: Long, now: Long, alreadyAsked: Boolean, isDefaultHome: Boolean): Boolean =
        !alreadyAsked && isDefaultHome && installedAt > 0 && now - installedAt >= MIN_DAYS * DAY_MS
}
