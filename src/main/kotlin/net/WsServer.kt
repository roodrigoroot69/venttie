package net

import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import platform.Platform
import state.PetViewModel
import java.io.File

private val log = KotlinLogging.logger {}

/**
 * Embedded local WebSocket server — the sole agent<->pet channel (design D1).
 * Bound to loopback only. The read loop just decodes and dispatches; each event
 * is handled in its own coroutine so a pending permission never stalls the stream
 * (design D2). Outbound frames go through one per-session writer to avoid
 * concurrent writes to a single WebSocket (also D2).
 */
class WsServer(
    private val vm: PetViewModel,
    private val preferredPort: Int = 8765,
    private val configDir: File = Platform.configDir(),
) {
    private var server: io.ktor.server.engine.EmbeddedServer<*, *>? = null

    /** Starts the server, binding [preferredPort] or an ephemeral port if taken. */
    suspend fun start() {
        val engine = try {
            embeddedServer(CIO, port = preferredPort, host = LOOPBACK) { petModule(vm) }.start(wait = false)
        } catch (t: Throwable) {
            log.warn { "Port $preferredPort unavailable (${t.message}); falling back to an ephemeral port." }
            embeddedServer(CIO, port = 0, host = LOOPBACK) { petModule(vm) }.start(wait = false)
        }
        server = engine
        advertisePort(engine)
        // Best-effort retraction even on SIGTERM/kill — exits that bypass stop()
        // are exactly how stale port files happen (S.1's attack surface).
        Runtime.getRuntime().addShutdownHook(
            Thread { runCatching { File(configDir, "port").delete() } },
        )
    }

    fun stop() {
        runCatching { server?.stop(gracePeriodMillis = 200, timeoutMillis = 1000) }
        server = null
        // Retract the advertisement: a stale port file makes bridges dial a dead
        // (or worse, reused-by-another-process) port on every hook (audit #14 / S.1).
        runCatching { File(configDir, "port").delete() }
    }

    /**
     * Write the effective port where the agent can discover it (design D8).
     * Suspends (instead of runBlocking) so the caller's coroutine — the Compose
     * UI in practice — is never blocked while the socket binds (audit #14).
     */
    private suspend fun advertisePort(engine: io.ktor.server.engine.EmbeddedServer<*, *>) {
        runCatching {
            val port = engine.engine.resolvedConnectors().first().port
            File(configDir, "port").writeText(port.toString())
            log.info { "Pet listening on ws://$LOOPBACK:$port$PATH" }
        }.onFailure { log.warn { "Could not advertise port: ${it.message}" } }
    }

    companion object {
        const val LOOPBACK = "127.0.0.1"
        const val PATH = "/pet"
    }
}

private fun io.ktor.server.application.Application.petModule(vm: PetViewModel) {
    install(WebSockets)
    routing {
        webSocket(WsServer.PATH) {
            // One scope per connection: cancelling it on disconnect unwinds every
            // in-flight handler (so pending permissions are discarded, no send on a
            // dead socket) and stops the writer.
            val sessionScope = CoroutineScope(coroutineContext + SupervisorJob(coroutineContext[Job]))

            // Single outbound writer (design D2): all pet->agent frames serialize here.
            val outbox = Channel<PetMessage>(Channel.BUFFERED)
            val writer = sessionScope.launch {
                for (msg in outbox) {
                    runCatching { send(Frame.Text(PetJson.encodeToString(PetMessage.serializer(), msg))) }
                        .onFailure { log.warn { "Send failed (session closing?): ${it.message}" } }
                }
            }
            val send: suspend (PetMessage) -> Unit = { outbox.send(it) }

            log.info { "Agent connected." }
            try {
                for (frame in incoming) {
                    val text = (frame as? Frame.Text)?.readText() ?: continue
                    val event = runCatching { PetJson.decodeFromString(AgentEvent.serializer(), text) }
                        .getOrElse {
                            log.warn { "Dropping malformed/unknown frame: ${it.message}" }
                            null
                        } ?: continue
                    // Do NOT await here — launch so the read loop keeps flowing (D2).
                    sessionScope.launch { vm.handle(event, send) }
                }
            } catch (t: Throwable) {
                log.info { "Session ended: ${t.message}" }
            } finally {
                writer.cancel()
                outbox.close()
                sessionScope.cancel()          // discards pending permissions, no dead-socket sends
                log.info { "Agent disconnected; session resources released." }
            }
        }
    }
}
