package app.korvy.launcher.platform

import android.content.Context
import android.os.Build
import app.korvy.launcher.core.RatePrompt

/**
 * The one-time "note from Korvy's maker" asking for a Google Play rating (see [RatePrompt]). Korvy's own card,
 * whose button opens Korvy's Play page: no Google library, and Korvy never learns whether or how anyone rated.
 * Only for copies installed by the Play Store.
 */
object Review {
    /** Where "Rate Korvy" goes (the Play app, or the web page if it can't open). */
    val storeLink: String? = "market://details?id=app.korvy.launcher"
    val webLink: String? = "https://play.google.com/store/apps/details?id=app.korvy.launcher"

    /** True once ever, when the card should show now; it's marked as shown before returning. */
    fun takeAsk(context: Context, isDefaultHome: Boolean): Boolean {
        if (!fromPlay(context)) return false
        val prefs = context.getSharedPreferences("rate", Context.MODE_PRIVATE)
        val installedAt = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime }.getOrDefault(0L)
        if (!RatePrompt.shouldAsk(installedAt, System.currentTimeMillis(), prefs.getBoolean(KEY, false), isDefaultHome)) return false
        prefs.edit().putBoolean(KEY, true).apply()
        return true
    }

    private const val KEY = "asked_note"

    private fun fromPlay(context: Context): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 30) context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        else @Suppress("DEPRECATION") context.packageManager.getInstallerPackageName(context.packageName)
    }.getOrNull() == "com.android.vending"
}
