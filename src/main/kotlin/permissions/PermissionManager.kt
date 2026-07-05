package permissions

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Tracks in-flight permission requests keyed by requestId (design D3).
 *
 * [CompletableDeferred] is single-completion, so a second resolve for the same
 * id is a no-op — that gives us duplicate-resolution safety for free. The
 * awaiting coroutine lives in the session scope, so if the agent disconnects the
 * scope is cancelled and `await()` unwinds without anyone sending on a dead socket.
 */
class PermissionManager(private val timeout: Duration = DEFAULT_TIMEOUT_SECONDS.seconds) {

    private val pending = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()

    /**
     * Suspends until the user decides or [timeout] elapses (default deny). A null
     * [timeout] waits indefinitely — the "Auto-No off" mode; session cancellation
     * still unwinds the wait, so a dead agent never leaves a zombie prompt.
     * Always removes its own registry entry.
     */
    suspend fun await(requestId: String, timeout: Duration? = this.timeout): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        pending[requestId] = deferred
        return try {
            if (timeout == null) {
                deferred.await()
            } else {
                withTimeoutOrNull(timeout) { deferred.await() } ?: false
            }
        } finally {
            pending.remove(requestId)
        }
    }

    /** Called from a UI button. Resolves the awaiting handler; no-op if unknown/done. */
    fun resolve(requestId: String, granted: Boolean) {
        pending[requestId]?.complete(granted)
    }

    /** True while at least one request is outstanding (used by tests/diagnostics). */
    fun hasPending(): Boolean = pending.isNotEmpty()

    companion object {
        /** Single source of truth for the Auto-No deadline (UI countdown reads it too). */
        const val DEFAULT_TIMEOUT_SECONDS = 30
    }
}
