package state

/**
 * A selectable pet character. [BLOB] is the zero-asset default drawn
 * programmatically; the others are image-based packs bundled under
 * `resources/pets/<id>/<state>.png`. New built-ins are added here; the sprite
 * loader ([ui.Sprites]) decides how to source each one from [imageBased].
 */
enum class PetCharacter(val id: String, val displayName: String, val imageBased: Boolean) {
    BLOB("blob", "Blob", imageBased = false),
    CORGI("corgi", "Corgi", imageBased = true);

    companion object {
        /** Resolve a persisted id, defaulting to [BLOB] for unknown/legacy values. */
        fun fromId(id: String?): PetCharacter = entries.firstOrNull { it.id == id } ?: BLOB
    }
}
