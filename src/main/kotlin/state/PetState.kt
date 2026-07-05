package state

/**
 * The finite set of visible pet states. Each maps to an animation asset path
 * and an optional sound cue. Asset paths are the *intended* replaceable assets
 * (task 1.5 / §12 of the brief); the renderer falls back to a programmatic
 * placeholder when the resource is absent, so the POC runs with no binary assets.
 */
enum class PetState {
    IDLE,
    WORKING,
    HAPPY,
    ERROR,
    ALERT;

    /** Classpath resource path for this state's animation. Replaceable later. */
    fun animationAsset(): String = when (this) {
        IDLE -> "sprites/idle.gif"
        WORKING -> "sprites/working.gif"
        HAPPY -> "sprites/happy.gif"
        ERROR -> "sprites/error.gif"
        ALERT -> "sprites/alert.gif"
    }

    /**
     * The customizable cue event this state fires on *entry*, or null for
     * silence. The concrete sound is resolved from the user's [SoundChoice] for
     * that event (see [PetViewModel]), not hardcoded here.
     */
    fun cueEvent(): CueEvent? = when (this) {
        IDLE -> null
        WORKING -> null
        HAPPY -> CueEvent.DONE
        ERROR -> CueEvent.ERROR
        ALERT -> CueEvent.PERMISSION
    }
}
