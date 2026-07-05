package state

import audio.SoundPlayer
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random
import net.AgentEvent
import net.PetMessage
import permissions.PermissionManager
import kotlin.time.Duration.Companion.seconds

private val log = KotlinLogging.logger {}

/**
 * Single source of UI truth (design D4). The WebSocket layer calls [handle] for
 * each decoded event; Compose observes [uiState]. Task reactions are fire-and-
 * forget; permission requests round-trip through [PermissionManager] and reply
 * via the [send] callback the caller provides (which funnels to one writer, D2).
 */
class PetViewModel(
    private val scope: CoroutineScope,
    private val sound: SoundPlayer,
    private val permissions: PermissionManager = PermissionManager(),
    initialScale: Float = 1.0f,
    initialVolume: Float = 0.7f,
    initialSounds: Map<CueEvent, SoundChoice> = CueEvent.entries.associateWith { it.defaultChoice() },
    initialCharacter: PetCharacter = PetCharacter.BLOB,
    initialAutoDeny: Boolean = true,
    /** Which idle activities a character has art for (injected so state/ stays UI-free). */
    private val activitiesFor: (PetCharacter) -> Set<IdleActivity> = { emptySet() },
) {
    private val _uiState = MutableStateFlow(
        UiState(
            scale = initialScale,
            volume = initialVolume,
            sounds = initialSounds,
            character = initialCharacter,
            autoDenyEnabled = initialAutoDeny,
        ),
    )
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    /** Auto-return-to-idle timer for one-shot states (HAPPY/ERROR) and Info bubbles. */
    private var transientJob: Job? = null

    /** Bumped to restart the idle scheduler mid-cycle (e.g. the user grabbed the pet). */
    private val idleInterrupts = MutableStateFlow(0)

    init {
        // Idle-activity scheduler (add-idle-animations D1). Deliberately its own
        // coroutine — NOT transientJob. Runs only while the pet is plainly idle:
        // any state/bubble/character change (or an interrupt bump) cancels the
        // cycle via collectLatest, so an agent event is never masked or delayed.
        scope.launch {
            combine(
                uiState.map { IdleKey(it.state, it.bubble == null, it.character) }.distinctUntilChanged(),
                idleInterrupts,
            ) { key, nonce -> key to nonce }
                .distinctUntilChanged()
                .collectLatest { (key, _) ->
                    if (key.state != PetState.IDLE || !key.noBubble) return@collectLatest
                    val pool = activitiesFor(key.character)
                    if (pool.isEmpty()) return@collectLatest
                    while (true) {
                        delay(Random.nextLong(IDLE_GAP_MIN_MS, IDLE_GAP_MAX_MS))
                        _uiState.update { it.copy(idleActivity = pool.random()) }
                        delay(Random.nextLong(ACTIVITY_MIN_MS, ACTIVITY_MAX_MS))
                        _uiState.update { it.copy(idleActivity = null) }
                    }
                }
        }
    }

    private data class IdleKey(val state: PetState, val noBubble: Boolean, val character: PetCharacter)

    /**
     * Handle one agent event. [send] delivers a pet->agent message (permission
     * response) through the single outbound writer. Suspends only while a
     * permission is pending — and because the caller launches this per event, the
     * read loop keeps flowing (design D2).
     */
    suspend fun handle(event: AgentEvent, send: suspend (PetMessage) -> Unit) {
        when (event) {
            is AgentEvent.TaskStarted -> enter(PetState.WORKING, info = event.message)
            is AgentEvent.TaskProgress -> enter(PetState.WORKING, info = event.message)
            is AgentEvent.TaskDone -> enterTransient(PetState.HAPPY, info = event.message, holdMs = 1500)
            is AgentEvent.TaskError -> enterTransient(PetState.ERROR, info = event.message, holdMs = 2200)
            is AgentEvent.PermissionRequest -> handlePermission(event, send)
        }
    }

    private suspend fun handlePermission(req: AgentEvent.PermissionRequest, send: suspend (PetMessage) -> Unit) {
        transientJob?.cancel()
        _uiState.update {
            it.copy(state = PetState.ALERT, bubble = Bubble.Permission(req.message, req.requestId), idleActivity = null)
        }
        playSound(PetState.ALERT)

        // Suspends until the user clicks or — with Auto-No enabled — the timeout
        // denies (fail-closed). Auto-No off waits for the human indefinitely.
        val timeout = if (_uiState.value.autoDenyEnabled) {
            PermissionManager.DEFAULT_TIMEOUT_SECONDS.seconds
        } else {
            null
        }
        val granted = permissions.await(req.requestId, timeout)

        try {
            send(PetMessage.PermissionResponse(req.requestId, granted))
        } catch (t: Throwable) {
            // Session likely died mid-decision; nothing to do but log (spec: no crash).
            log.warn { "Could not deliver permission_response for ${req.requestId}: ${t.message}" }
        }
        // Clear only if this request still owns the bubble (avoid clobbering a newer one).
        _uiState.update { s ->
            val ours = (s.bubble as? Bubble.Permission)?.requestId == req.requestId
            if (ours) s.copy(state = PetState.IDLE, bubble = null) else s
        }
    }

    /** Called from a Yes/No button. */
    fun resolvePermission(requestId: String, granted: Boolean) =
        permissions.resolve(requestId, granted)

    /**
     * End the current idle activity right now and restart the scheduler's quiet
     * gap — called when the user grabs the pet, so a walk never fights the hand.
     */
    fun interruptIdleActivity() {
        idleInterrupts.update { it + 1 }
        _uiState.update { if (it.idleActivity != null) it.copy(idleActivity = null) else it }
    }

    /** Called when the user dismisses an informational bubble. */
    fun dismissBubble() = _uiState.update {
        if (it.bubble is Bubble.Info) it.copy(bubble = null) else it
    }

    fun setScale(scale: Float) = _uiState.update { it.copy(scale = scale.coerceIn(0.3f, 4.0f)) }
    fun setVolume(volume: Float) = _uiState.update { it.copy(volume = volume.coerceIn(0f, 1f)) }

    /** Toggle the fail-closed Auto-No on unanswered permission prompts. */
    fun setAutoDeny(enabled: Boolean) = _uiState.update { it.copy(autoDenyEnabled = enabled) }
    fun setVisible(visible: Boolean) = _uiState.update { it.copy(visible = visible) }

    fun openSettings() = _uiState.update { it.copy(settingsOpen = true, notice = null) }
    fun closeSettings() = _uiState.update { it.copy(settingsOpen = false, notice = null) }

    fun openPicker() = _uiState.update { it.copy(petPickerOpen = true) }
    fun closePicker() = _uiState.update { it.copy(petPickerOpen = false) }

    /** Select the active pet character (drives rendering; persisted by the caller). */
    fun setCharacter(character: PetCharacter) = _uiState.update { it.copy(character = character) }

    /** Assign a sound to an event; clears any invalid flag and stale notice for it. */
    fun setEventSound(event: CueEvent, choice: SoundChoice) = _uiState.update {
        it.copy(
            sounds = it.sounds + (event to choice),
            invalidSounds = it.invalidSounds - event,
            notice = null,
        )
    }

    /** Revert an event to its default preset. */
    fun clearEventSound(event: CueEvent) = setEventSound(event, event.defaultChoice())

    /** Show a transient message in the panel (e.g. an unsupported file). */
    fun setNotice(message: String?) = _uiState.update { it.copy(notice = message) }

    /** Preview the sound currently assigned to [event] (panel ▶ button). */
    fun preview(event: CueEvent) = playEvent(event)

    // --- internals -----------------------------------------------------------

    private fun enter(newState: PetState, info: String?) {
        transientJob?.cancel()
        _uiState.update { it.copy(state = newState, bubble = info?.let(Bubble::Info) ?: it.bubble, idleActivity = null) }
        playSound(newState)
        if (info != null) scheduleBubbleDismiss()
    }

    /** Enter a one-shot state, then fall back to IDLE after [holdMs]. */
    private fun enterTransient(newState: PetState, info: String?, holdMs: Long) {
        transientJob?.cancel()
        _uiState.update { it.copy(state = newState, bubble = info?.let(Bubble::Info) ?: it.bubble, idleActivity = null) }
        playSound(newState)
        transientJob = scope.launch {
            delay(holdMs)
            _uiState.update { it.copy(state = PetState.IDLE, bubble = if (it.bubble is Bubble.Info) null else it.bubble) }
        }
    }

    private fun scheduleBubbleDismiss(afterMs: Long = 4000) {
        transientJob?.cancel()
        transientJob = scope.launch {
            delay(afterMs)
            _uiState.update { if (it.bubble is Bubble.Info) it.copy(bubble = null) else it }
        }
    }

    private fun playSound(s: PetState) {
        s.cueEvent()?.let { playEvent(it) }
    }

    /**
     * Resolve the user's choice for [event] and play it. If a custom *file* can't
     * be played (deleted/corrupt), fall back to the event's default preset and
     * flag the choice so the panel can prompt a re-pick — never crash (design D9).
     */
    private fun playEvent(event: CueEvent) {
        val choice = _uiState.value.sounds[event] ?: event.defaultChoice()
        sound.play(choice, _uiState.value.volume, onError = {
            _uiState.update { it.copy(invalidSounds = it.invalidSounds + event) }
            sound.play(event.defaultChoice(), _uiState.value.volume)
        })
    }

    private companion object {
        // Idle-activity timing (add-idle-animations D2) — "occasional" cadence.
        const val IDLE_GAP_MIN_MS = 30_000L
        const val IDLE_GAP_MAX_MS = 90_000L
        const val ACTIVITY_MIN_MS = 6_000L
        const val ACTIVITY_MAX_MS = 12_000L
    }
}
