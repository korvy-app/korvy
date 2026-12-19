package app.korvy.launcher.core

import app.korvy.launcher.BuildConfig

/**
 * Client-side feature flags for work in progress. A flag that is off hides the feature everywhere (Settings, Pro
 * list, background services) but keeps its code, so it can be tried in Developer options (About → tap the version
 * 7 times) and switched on for everyone later by changing [default]. Nothing is fetched from a server.
 */
enum class Feature(
    val id: String, val title: String, val note: String, val default: Boolean,
    /** A development aid that exists only in debug builds. */
    val debugOnly: Boolean = false,
) {
    WAKE_WORD("wake_word", "Wake word (“Hey Korvy”)",
        "Experimental: hands-free listening. Not reliable yet.", default = false),
    PRO_LOCK_TEST("pro_lock_test", "Test Pro locks",
        "Act as if Pro isn't bought (and the trial is available), to check the free version.", default = false, debugOnly = true),
    ;

    /** Whether this build has the flag at all. */
    fun offered(debug: Boolean = BuildConfig.DEBUG) = debug || !debugOnly

    /** On if switched on in Developer options, else its default. */
    fun on(enabled: Set<String>, disabled: Set<String> = emptySet(), debug: Boolean = BuildConfig.DEBUG) = when {
        !offered(debug) -> default
        id in enabled -> true
        id in disabled -> false
        else -> default
    }
}
