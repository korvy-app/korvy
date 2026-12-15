package app.korvy.launcher.platform

import android.app.Activity
import android.content.Context
import android.os.Build
import app.korvy.launcher.core.RatePrompt
import com.google.android.play.core.review.ReviewManagerFactory

/**
 * Google Play's in-app rating card, asked for once ever (see [RatePrompt]). Only for copies installed by the
 * Play Store. Play decides whether the card actually shows; nothing about the answer comes back to Korvy.
 */
object Review {
    /** Where "Rate Korvy" in About goes. */
    val storeLink: String? = "market://details?id=app.korvy.launcher"
    val webLink: String? = "https://play.google.com/store/apps/details?id=app.korvy.launcher"

    fun maybeAsk(activity: Activity, isDefaultHome: Boolean) {
        val prefs = activity.getSharedPreferences("rate", Context.MODE_PRIVATE)
        val installedAt = runCatching { activity.packageManager.getPackageInfo(activity.packageName, 0).firstInstallTime }.getOrDefault(0L)
        if (!fromPlay(activity)) return
        if (!RatePrompt.shouldAsk(installedAt, System.currentTimeMillis(), prefs.getBoolean("asked", false), isDefaultHome)) return
        prefs.edit().putBoolean("asked", true).apply() // once, even if Play chooses not to show it
        runCatching {
            val manager = ReviewManagerFactory.create(activity)
            manager.requestReviewFlow().addOnCompleteListener { task ->
                if (task.isSuccessful && !activity.isFinishing) runCatching { manager.launchReviewFlow(activity, task.result) }
            }
        }
    }

    private fun fromPlay(context: Context): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 30) context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        else @Suppress("DEPRECATION") context.packageManager.getInstallerPackageName(context.packageName)
    }.getOrNull() == "com.android.vending"
}
