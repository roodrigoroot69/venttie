package platform

import io.github.oshai.kotlinlogging.KotlinLogging
import java.awt.Window

private val log = KotlinLogging.logger {}

/**
 * Toggles whether clicks pass *through* the pet window to whatever is behind it.
 * `enabled = true` means clicks pass through (the window is transparent to the
 * mouse). This is the one genuinely platform-specific seam (design D5), so it
 * lives behind this single-method interface and nothing else in the app knows
 * how it's implemented per OS.
 */
interface ClickThroughController {
    fun setClickThrough(enabled: Boolean)
}

/** Phase 1 baseline / unimplemented platforms: the whole window stays clickable. */
object NoOpClickThrough : ClickThroughController {
    override fun setClickThrough(enabled: Boolean) { /* window captures all clicks */ }
}

object ClickThrough {
    /**
     * Pick the implementation for the current OS. Only the developer's OS (macOS)
     * has a native implementation today; the rest are explicit no-ops with a TODO
     * (tasks 7.1) so the app runs everywhere and Phase 3 can be filled in per OS.
     *
     * @param windowTitle the unique title of the pet window, used to locate the
     *        native window handle without reaching into JDK internals.
     */
    fun forWindow(window: Window, windowTitle: String): ClickThroughController =
        when (Platform.current) {
            Os.MAC -> runCatching { MacClickThrough(windowTitle) }
                .getOrElse {
                    log.warn { "Mac click-through unavailable (${it.message}); using no-op." }
                    NoOpClickThrough
                }
            Os.WINDOWS -> WindowsClickThrough(window)   // TODO Phase 3: WS_EX_TRANSPARENT
            Os.LINUX -> LinuxClickThrough(window)        // TODO Phase 3: X11 input shape
            Os.OTHER -> NoOpClickThrough
        }
}
