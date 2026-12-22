package app.korvy.launcher.core

/**
 * The icon size, in dp, for a home cell [cellHeightDp] tall: 52, smaller when the label needs the room. Never below
 * zero: split screen or a large display size can make a cell shorter than 30 dp, and a negative size gives the folder
 * icon a negative corner, which crashes Compose.
 */
fun homeIconSizeDp(cellHeightDp: Float): Float = minOf(52f, cellHeightDp - 30f).coerceAtLeast(0f)
