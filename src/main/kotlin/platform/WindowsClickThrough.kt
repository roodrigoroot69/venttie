package platform

import java.awt.Window

/**
 * TODO Phase 3 (Windows): toggle the extended window style
 * `WS_EX_LAYERED | WS_EX_TRANSPARENT` via `SetWindowLongPtr` (User32, JNA),
 * flipping only the TRANSPARENT bit so clicks over transparent pixels fall
 * through. Until implemented this is a no-op so the app runs on Windows with the
 * Phase 1 baseline (whole window clickable).
 */
class WindowsClickThrough(@Suppress("unused") private val window: Window) : ClickThroughController {
    override fun setClickThrough(enabled: Boolean) { /* TODO: User32 WS_EX_TRANSPARENT */ }
}
