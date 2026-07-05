package state

/**
 * Random activities the pet performs while idle (a presentation sub-layer under
 * [PetState.IDLE] — never part of the agent protocol). [id] is the resource
 * name segment: frames live at `pets/<character>/idle/<id>_<n>.png`, and an
 * activity exists for a character only if that art exists (see
 * [ui.Sprites.availableActivities]). [frameMs] is the flipbook interval —
 * per-activity because a walk cycle needs pace while sleeping should breathe
 * slowly.
 */
enum class IdleActivity(val id: String, val frameMs: Long) {
    COMPUTER("computer", 300),
    PLAYING("play", 280),
    SLEEPING("sleep", 650),
    WALKING("walk", 220),
}
