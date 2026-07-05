package platform

import java.awt.Window

/**
 * TODO Phase 3 (Linux/X11): set an empty input shape on the window via
 * `XShapeCombineRectangles` (libXext, JNA) so pointer events pass through the
 * transparent region. Wayland has no equivalent and would need a compositor
 * protocol. Until implemented this is a no-op (Phase 1 baseline).
 */
class LinuxClickThrough(@Suppress("unused") private val window: Window) : ClickThroughController {
    override fun setClickThrough(enabled: Boolean) { /* TODO: X11 input shape */ }
}
