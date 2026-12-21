package app.korvy.launcher.core

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicInteger

/**
 * Reloads something from an Android system service that can fail for a moment: the system process may be
 * restarting, or too busy to answer (DeadSystemException, BadParcelableException).
 *
 * - A failed [read] is tried again after each of [retryDelaysMs]. If every try fails, nothing is published, so
 *   whatever was loaded before stays, and [failed] is true until a later reload works.
 * - One read at a time. Requests that arrive while one is waiting share a single read (a batch of app updates
 *   announces every app, and overlapping reads only add to the load).
 */
class Reloader<T>(
    private val retryDelaysMs: List<Long> = listOf(300, 1_000, 3_000, 10_000),
    private val read: () -> T,
    private val publish: (T) -> Unit,
) {
    private val mutex = Mutex()
    private val requested = AtomicInteger()
    private var covered = 0 // guarded by mutex: the last request answered by a finished read

    @Volatile var failed = false
        private set

    suspend fun reload() {
        val ticket = requested.incrementAndGet()
        mutex.withLock {
            if (covered >= ticket) return
            var upTo = requested.get()
            var result = attempt()
            for (wait in retryDelaysMs) {
                if (result.isSuccess) break
                delay(wait)
                upTo = requested.get()
                result = attempt()
            }
            result.onSuccess(publish)
            failed = result.isFailure
            covered = upTo
        }
    }

    // [read] doesn't suspend, so this can't swallow a coroutine's cancellation. Errors (e.g. out of memory) still surface.
    private fun attempt(): Result<T> = try { Result.success(read()) } catch (e: RuntimeException) { Result.failure(e) }
}
