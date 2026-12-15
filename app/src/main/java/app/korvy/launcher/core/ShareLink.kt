package app.korvy.launcher.core

/**
 * The link in "Share Korvy". The Play build shares its Play Store page, tagged only as coming from a share
 * (utm_source=korvy, utm_medium=share) so Play Console can count installs from shares; the tag is the same for
 * everyone and says nothing about who shared. Other builds share korvy.app, which links to every way to get Korvy.
 */
object ShareLink {
    const val PLAY = "https://play.google.com/store/apps/details?id=app.korvy.launcher&referrer=utm_source%3Dkorvy%26utm_medium%3Dshare"
    const val SITE = "https://korvy.app"

    fun forFlavor(flavor: String): String = if (flavor == "play") PLAY else SITE
}
