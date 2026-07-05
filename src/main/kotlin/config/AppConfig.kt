package config

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import platform.Platform
import state.CueEvent
import state.SoundChoice
import state.defaultChoice
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.io.File

private val log = KotlinLogging.logger {}

/**
 * The persisted slice of state (design D7). Position is nullable → "center me".
 * The per-event sound choices default to presets, so a config written before
 * sound customization existed loads unchanged (missing keys → these defaults).
 */
@Serializable
data class PersistedConfig(
    val x: Int? = null,
    val y: Int? = null,
    val scale: Float = 1.0f,
    val volume: Float = 0.7f,
    val permissionSound: SoundChoice = CueEvent.PERMISSION.defaultChoice(),
    val doneSound: SoundChoice = CueEvent.DONE.defaultChoice(),
    val errorSound: SoundChoice = CueEvent.ERROR.defaultChoice(),
    /** Active pet character id; defaults to the Blob so old configs load unchanged. */
    val character: String = "blob",
    /**
     * Whether an unanswered permission prompt auto-denies after the timeout.
     * Defaults ON (fail-closed) so old configs keep the secure behavior.
     */
    val autoDenyEnabled: Boolean = true,
) {
    /** The three choices keyed by event, for the UI/VM. */
    fun sounds(): Map<CueEvent, SoundChoice> = mapOf(
        CueEvent.PERMISSION to permissionSound,
        CueEvent.DONE to doneSound,
        CueEvent.ERROR to errorSound,
    )

    /** Copy of this config with [sounds] applied over the per-event fields. */
    fun withSounds(sounds: Map<CueEvent, SoundChoice>): PersistedConfig = copy(
        permissionSound = sounds[CueEvent.PERMISSION] ?: permissionSound,
        doneSound = sounds[CueEvent.DONE] ?: doneSound,
        errorSound = sounds[CueEvent.ERROR] ?: errorSound,
    )
}

/**
 * Loads/saves [PersistedConfig] as JSON in the user config dir. Writes are
 * debounced so a drag doesn't hammer the disk, and a restored position is
 * clamped onto a currently-connected display so a changed monitor layout can't
 * strand the pet off-screen.
 */
class AppConfig(
    scope: CoroutineScope,
    private val file: File = File(Platform.configDir(), "config.json"),
    private val debounceMs: Long = 350,
) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private val saveRequests = Channel<PersistedConfig>(Channel.CONFLATED)

    init {
        scope.launch {
            for (first in saveRequests) {
                delay(debounceMs)
                // Coalesce: take the most recent request that piled up during the wait.
                var latest = first
                while (true) latest = saveRequests.tryReceive().getOrNull() ?: break
                writeNow(latest)
            }
        }
    }

    /** Read config at startup; defaults on missing/corrupt (spec: graceful). */
    fun load(): PersistedConfig {
        if (!file.exists()) return PersistedConfig()
        return try {
            json.decodeFromString(PersistedConfig.serializer(), file.readText())
        } catch (t: Throwable) {
            log.warn { "Config unreadable (${t.message}); using defaults and rewriting." }
            PersistedConfig()
        }
    }

    /** Request a debounced save. Safe to call on every change. */
    fun save(config: PersistedConfig) {
        saveRequests.trySend(config)
    }

    /**
     * Import an already-validated audio file for [event]: copy it into
     * `configDir/sounds/` under an event-namespaced name and return the copy.
     * Copying (not referencing) means the choice survives the original moving or
     * being deleted (design D6). Any prior import for the same event is replaced.
     */
    fun importSound(event: CueEvent, source: File): File {
        val soundsDir = File(file.parentFile ?: Platform.configDir(), "sounds").apply { mkdirs() }
        val prefix = event.name.lowercase()
        // Drop any previous import for this event (possibly a different extension).
        soundsDir.listFiles { f -> f.name.startsWith("$prefix.") }?.forEach { it.delete() }
        val ext = source.extension.ifBlank { "wav" }
        val dest = File(soundsDir, "$prefix.$ext")
        source.copyTo(dest, overwrite = true)
        return dest
    }

    private fun writeNow(config: PersistedConfig) {
        try {
            file.writeText(json.encodeToString(PersistedConfig.serializer(), config))
        } catch (t: Throwable) {
            log.warn { "Failed to write config: ${t.message}" }
        }
    }

    companion object {
        /**
         * Clamp a window origin so a [width]x[height] window is visible on some
         * connected display. Returns a safe origin; falls back to primary-screen
         * origin if the saved point lands on no screen.
         */
        fun clampToVisible(x: Int, y: Int, width: Int, height: Int): Pair<Int, Int> {
            val screens = try {
                GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices
                    .map { it.defaultConfiguration.bounds }
            } catch (_: Throwable) {
                emptyList<Rectangle>()
            }
            if (screens.isEmpty()) return x to y

            val onScreen = screens.any { it.intersects(Rectangle(x, y, width, height)) }
            if (onScreen) return x to y

            val primary = screens.first()
            val cx = primary.x + (primary.width - width).coerceAtLeast(0) / 2
            val cy = primary.y + (primary.height - height).coerceAtLeast(0) / 2
            return cx to cy
        }
    }
}
