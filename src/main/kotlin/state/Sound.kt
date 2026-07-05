package state

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The cue events the pet sounds off for — the *customizable* set. A visible
 * [PetState] maps to at most one of these (see [PetState.cueEvent]); each event
 * maps to a user-chosen [SoundChoice].
 */
enum class CueEvent { PERMISSION, DONE, ERROR }

/**
 * What a cue event plays: either a built-in synthesized [Preset] or a
 * user-supplied audio [File] the app imported into its sounds dir. Serialized
 * polymorphically with a `type` discriminator, the same style as
 * [net.AgentEvent] (kotlinx auto-registers the sealed subtypes).
 */
@Serializable
sealed interface SoundChoice {
    @Serializable
    @SerialName("preset")
    data class Preset(val id: String) : SoundChoice

    @Serializable
    @SerialName("file")
    data class File(val path: String) : SoundChoice
}

/**
 * The built-in preset library (ids + display labels, in menu order). Presets are
 * synthesized by [audio.SoundPlayer]; `NONE` is the silent option. Bundled sample
 * clips are a deliberate future step — see the change's design.md.
 */
object SoundPresets {
    const val DING = "ding"
    const val CHIME = "chime"
    const val BEEP = "beep"
    const val COIN = "coin"
    const val BUZZ = "buzz"
    const val NONE = "none"

    /** id -> label, in the order shown in the settings panel. */
    val all: List<Pair<String, String>> = listOf(
        DING to "Ding",
        CHIME to "Chime",
        BEEP to "Beep",
        COIN to "Coin",
        BUZZ to "Buzz",
        NONE to "None",
    )

    fun label(id: String): String = all.firstOrNull { it.first == id }?.second ?: id
}

/** The default sound assigned to an event before the user customizes it. */
fun CueEvent.defaultChoice(): SoundChoice.Preset = when (this) {
    CueEvent.PERMISSION -> SoundChoice.Preset(SoundPresets.CHIME)
    CueEvent.DONE -> SoundChoice.Preset(SoundPresets.DING)
    CueEvent.ERROR -> SoundChoice.Preset(SoundPresets.BUZZ)
}
