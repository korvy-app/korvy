package app.korvy.launcher.platform

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import app.korvy.launcher.BuildConfig
import app.korvy.launcher.core.Breadcrumbs
import app.korvy.launcher.core.CrashText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Private crash and freeze reports. Everything stays in this app's own storage: nothing is sent anywhere unless the
 * user opens Settings → Crash reports and chooses to email one (they see the whole text first).
 *
 *  - Breadcrumbs ([log]) of the last few actions, saved every second or so, so they outlive a crash or freeze.
 *  - A crash writes a report with its stack trace and the breadcrumbs, then goes on to Android as before (so Google
 *    Play's crash reports are unchanged).
 *  - Android 11+: at the next start, freezes (ANRs) and native crashes Android recorded for this app are turned into
 *    reports, with the main thread's trace and the previous run's breadcrumbs.
 */
object CrashLog {
    private const val KEEP = 3
    private val crumbs = Breadcrumbs()
    private val io = Executors.newSingleThreadScheduledExecutor { Thread(it, "crashlog").apply { isDaemon = true } }
    private val saveQueued = AtomicBoolean(false)
    private var dir: File? = null
    private var am: ActivityManager? = null
    private val _reports = MutableStateFlow<List<File>>(emptyList())
    /** Saved reports, newest first. */
    val reports: StateFlow<List<File>> = _reports

    fun install(context: Context) {
        if (dir != null) return
        val d = File(context.filesDir, "crashlog").apply { mkdirs() }
        dir = d
        am = context.getSystemService(ActivityManager::class.java)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val detail = "Thread: ${t.name}\n" + e.stackTraceToString().take(24_000)
                write("Crash", System.currentTimeMillis(), detail, crumbs.all())
                File(d, "crumbs.txt").writeText(Breadcrumbs.encode(crumbs.all()))
            }
            previous?.uncaughtException(t, e)
        }
        io.execute {
            runCatching {
                val earlier = File(d, "crumbs.txt").takeIf { it.exists() }?.readText()?.let(Breadcrumbs::decode).orEmpty()
                if (Build.VERSION.SDK_INT >= 30) readExits(context, earlier)
            }
            refresh()
        }
        log("app started (${BuildConfig.VERSION_NAME})")
    }

    /** Adds a breadcrumb. Cheap; call from any thread. Never pass app names or anything the user typed. */
    fun log(what: String) {
        crumbs.add(what)
        if (dir != null && saveQueued.compareAndSet(false, true)) io.schedule({ saveQueued.set(false); save() }, 1, TimeUnit.SECONDS)
    }

    private fun save() {
        val d = dir ?: return
        runCatching {
            val all = crumbs.all()
            val tmp = File(d, "crumbs.tmp"); tmp.writeText(Breadcrumbs.encode(all)); tmp.renameTo(File(d, "crumbs.txt"))
            // Android keeps these 128 bytes with the process's exit record, in case the file write didn't happen.
            if (Build.VERSION.SDK_INT >= 30) am?.setProcessStateSummary(Breadcrumbs.summary(all))
        }
    }

    @androidx.annotation.RequiresApi(30)
    private fun readExits(context: Context, earlier: List<Breadcrumbs.Crumb>) {
        val d = dir ?: return
        val seenFile = File(d, "exits_seen")
        val seen = seenFile.takeIf { it.exists() }?.readText()?.trim()?.toLongOrNull()
        val exits = am?.getHistoricalProcessExitReasons(context.packageName, 0, 10).orEmpty()
        seenFile.writeText((exits.maxOfOrNull { it.timestamp } ?: seen ?: 0L).toString())
        if (seen == null) return // first run with reports: don't dig up problems from before the user had them
        val newest = exits.filter { it.timestamp > seen }.maxOfOrNull { it.timestamp }
        for (x in exits.filter { it.timestamp > seen }.sortedBy { it.timestamp }) {
            val kind = when (x.reason) {
                ApplicationExitInfo.REASON_ANR -> "Freeze (ANR)"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native crash"
                else -> continue // Java crashes are written by the handler above; other exits aren't problems
            }
            val trace = if (x.reason == ApplicationExitInfo.REASON_ANR)
                runCatching { x.traceInputStream?.use { s -> readUpTo(s, 2_000_000) } }.getOrNull()?.let(CrashText::mainThread)
            else null
            val summary = x.processStateSummary?.let { String(it) }?.takeIf { it.isNotBlank() }
            val detail = buildString {
                append("Process: ${x.processName}\nDescription: ${x.description ?: "-"}\n")
                if (summary != null) append("Last actions (newest first): $summary\n")
                append('\n').append(trace ?: "(Android kept no trace)")
            }
            // The saved breadcrumbs belong to the last run, so only the newest exit gets them.
            write(kind, x.timestamp, detail, if (x.timestamp == newest) earlier else emptyList())
        }
    }

    private fun readUpTo(s: java.io.InputStream, max: Int): String {
        val buf = java.io.ByteArrayOutputStream(); val b = ByteArray(16_384)
        while (buf.size() < max) { val n = s.read(b, 0, minOf(b.size, max - buf.size())); if (n < 0) break; buf.write(b, 0, n) }
        return buf.toString("UTF-8")
    }

    private fun write(kind: String, at: Long, detail: String, list: List<Breadcrumbs.Crumb>) {
        val d = dir ?: return
        val device = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        val text = CrashText.report(kind, at, "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", device, detail, list)
        File(d, "report-$at.txt").writeText(text)
        d.listFiles { f -> f.name.startsWith("report-") }.orEmpty().sortedByDescending { it.name }.drop(KEEP).forEach { it.delete() }
        refresh()
    }

    private fun refresh() {
        _reports.value = dir?.listFiles { f -> f.name.startsWith("report-") }.orEmpty()
            .sortedByDescending { it.name.removePrefix("report-").removeSuffix(".txt").toLongOrNull() ?: 0L }
    }

    fun deleteAll() { io.execute { dir?.listFiles { f -> f.name.startsWith("report-") }?.forEach { it.delete() }; refresh() } }

    /** All saved reports as one text, newest first. */
    fun text(): String = _reports.value.joinToString("\n\n-----\n\n") { runCatching { it.readText() }.getOrDefault("") }

    /** An email to support with the reports in the body; the user picks the mail app and can edit or cancel. */
    fun emailIntent(): Intent = Intent(Intent.ACTION_SEND).apply {
        type = "message/rfc822"
        putExtra(Intent.EXTRA_EMAIL, arrayOf("support@korvy.app"))
        putExtra(Intent.EXTRA_SUBJECT, "Korvy crash report (${BuildConfig.VERSION_NAME})")
        putExtra(Intent.EXTRA_TEXT, text().take(90_000))
    }
}
