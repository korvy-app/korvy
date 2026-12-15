package app.korvy.launcher.platform

import android.content.Context

/** F-Droid / GitHub build: no store, so no rating note and no store code. */
object Review {
    val storeLink: String? = null
    val webLink: String? = null

    @Suppress("UNUSED_PARAMETER")
    fun takeAsk(context: Context, isDefaultHome: Boolean): Boolean = false
}
