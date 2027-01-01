package app.korvy.launcher.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * The last few things the app did ("opened the app drawer", "home page 5 of 6", "held a widget"), kept on the phone
 * only, to explain a crash or freeze in a report the user chooses to send. Crumbs never hold app names, search text,
 * contacts or anything the user typed: only which screen or action, and counts.
 */
class Breadcrumbs(private val max: Int = 60, private val clock: () -> Long = System::currentTimeMillis) {
    data class Crumb(val at: Long, val what: String)

    private val items = ArrayDeque<Crumb>()

    @Synchronized fun add(what: String) {
        items.addLast(Crumb(clock(), clean(what)))
        while (items.size > max) items.removeFirst()
    }

    @Synchronized fun all(): List<Crumb> = items.toList()

    companion object {
        private fun clean(s: String) = s.replace('\n', ' ').replace('\t', ' ').take(80)

        /** One crumb per line: time in ms, a tab, what happened. */
        fun encode(list: List<Crumb>): String = list.joinToString("\n") { "${it.at}\t${it.what}" }

        fun decode(text: String): List<Crumb> = text.lineSequence().mapNotNull { line ->
            val tab = line.indexOf('\t')
            if (tab <= 0) null else line.substring(0, tab).toLongOrNull()?.let { Crumb(it, line.substring(tab + 1)) }
        }.toList()

        /** Readable lines for a report, oldest first: "14:03:07.120  opened the app drawer". */
        fun format(list: List<Crumb>, zone: TimeZone = TimeZone.getDefault()): String {
            val f = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).apply { timeZone = zone }
            return list.joinToString("\n") { "${f.format(Date(it.at))}  ${it.what}" }
        }

        /** The newest crumbs, newest first, that fit in [bytes] of UTF-8: what Android keeps with a process when it
         *  exits (ActivityManager.setProcessStateSummary allows 128 bytes). */
        fun summary(list: List<Crumb>, bytes: Int = 128): ByteArray {
            val sb = StringBuilder()
            for (c in list.asReversed()) {
                val next = if (sb.isEmpty()) c.what else "$sb|${c.what}"
                if (next.toByteArray().size > bytes) break
                sb.setLength(0); sb.append(next)
            }
            return sb.toString().toByteArray()
        }
    }
}

/** Builds the text of a crash or freeze report (plain text, shown to the user before they choose to send it). */
object CrashText {
    /** From a full ANR trace (every thread), the header and the main thread, which is where a freeze is; capped. */
    fun mainThread(trace: String, cap: Int = 24_000): String {
        val lines = trace.lines()
        val start = lines.indexOfFirst { it.startsWith("\"main\"") }
        if (start < 0) return trace.take(cap)
        var end = start + 1
        while (end < lines.size && lines[end].isNotBlank()) end++
        // The lines before the first thread (process, time, command line), without the other threads.
        val header = lines.takeWhile { !it.startsWith("\"") }.take(12).filter { it.isNotBlank() }
        return (header + "" + lines.subList(start, end)).joinToString("\n").take(cap)
    }

    fun report(kind: String, at: Long, app: String, device: String, detail: String, crumbs: List<Breadcrumbs.Crumb>,
               zone: TimeZone = TimeZone.getDefault()): String {
        val f = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).apply { timeZone = zone }
        return buildString {
            append("$kind at ${f.format(Date(at))}\n")
            append("Korvy $app\n$device\n\n")
            if (crumbs.isNotEmpty()) append("Recent actions (oldest first):\n${Breadcrumbs.format(crumbs, zone)}\n\n")
            append(detail.trimEnd()).append('\n')
        }
    }
}
