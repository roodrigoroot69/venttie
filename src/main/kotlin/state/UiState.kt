package state

/** A speech bubble anchored beside the sprite. */
sealed interface Bubble {
    /** Informational, auto-dismissing text. */
    data class Info(val text: String) : Bubble

    /** A permission prompt with Yes/No, tied to the agent's requestId. */
    data class Permission(val text: String, val requestId: String) : Bubble
}

/**
 * The single source of truth the Compose UI observes (design D4).
 * Everything the window needs to render is here.
 */
data class UiState(
    val state: PetState = PetState.IDLE,
    val bubble: Bubble? = null,
    val scale: Float = 1.0f,
    val volume: Float = 0.7f,
    val visible: Boolean = true,
    /** The active pet character (drives all sprite rendering). */
    val character: PetCharacter = PetCharacter.BLOB,
    /** The idle-time activity currently playing, or null (only ever set in IDLE). */
    val idleActivity: IdleActivity? = null,
    /** Auto-deny unanswered permission prompts after the timeout (fail-closed). */
    val autoDenyEnabled: Boolean = true,
    /** Whether the settings panel window is open. */
    val settingsOpen: Boolean = false,
    /** Whether the pet-picker (character gallery) window is open. */
    val petPickerOpen: Boolean = false,
    /** The sound assigned to each cue event. */
    val sounds: Map<CueEvent, SoundChoice> = CueEvent.entries.associateWith { it.defaultChoice() },
    /** Events whose assigned file failed at playback and need re-picking (D9). */
    val invalidSounds: Set<CueEvent> = emptySet(),
    /** A transient message for the settings panel (e.g. an unsupported file). */
    val notice: String? = null,
)
