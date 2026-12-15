package app.korvy.launcher.platform

import android.app.Activity

/** F-Droid / GitHub build: no store, so no rating prompt and no store code. */
object Review {
    val storeLink: String? = null
    val webLink: String? = null

    @Suppress("UNUSED_PARAMETER")
    fun maybeAsk(activity: Activity, isDefaultHome: Boolean) {}
}
