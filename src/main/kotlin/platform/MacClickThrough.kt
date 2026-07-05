package platform

import com.sun.jna.Function
import com.sun.jna.NativeLong
import com.sun.jna.Pointer
import io.github.oshai.kotlinlogging.KotlinLogging

private val log = KotlinLogging.logger {}

/**
 * macOS native click-through via `-[NSWindow setIgnoresMouseEvents:]`.
 *
 * We reach the NSWindow through the Objective-C runtime (JNA) rather than JDK
 * internals: ask NSApp for its windows and match the one whose title equals our
 * unique [windowTitle]. This is module-safe (no `--add-opens`) and survives JDK
 * upgrades. ObjC methods can legitimately return `nil`, so every message result
 * is treated as nullable and guarded — if anything is missing we log once and
 * become a no-op, because native click-through is the Phase 3 stretch goal.
 */
class MacClickThrough(private val windowTitle: String) : ClickThroughController {

    private val objc = com.sun.jna.NativeLibrary.getInstance("objc")
    private val msgSend: Function = objc.getFunction("objc_msgSend")
    private val getClass: Function = objc.getFunction("objc_getClass")
    private val selReg: Function = objc.getFunction("sel_registerName")

    /** Cached NSWindow pointer once found, so we don't rescan every frame. */
    private var window: Pointer? = null
    private var resolved = false
    private var lastEnabled: Boolean? = null

    private fun sel(name: String): Pointer = selReg.invokePointer(arrayOf<Any>(name))
    private fun cls(name: String): Pointer? = getClass.invokePointer(arrayOf<Any>(name))

    /** Send a message returning an object/pointer (nullable — ObjC may return nil). */
    private fun send(receiver: Pointer?, selector: String, vararg args: Any): Pointer? {
        if (receiver == null) return null
        return msgSend.invokePointer(arrayOf(receiver, sel(selector), *args))
    }

    private fun findWindow(): Pointer? {
        val app = send(cls("NSApplication"), "sharedApplication") ?: return null
        val windows = send(app, "windows") ?: return null
        val count = msgSend.invokeLong(arrayOf(windows, sel("count")))
        for (i in 0 until count) {
            val win = msgSend.invokePointer(arrayOf(windows, sel("objectAtIndex:"), NativeLong(i)))
                ?: continue
            val title = send(win, "title") ?: continue
            val utf8 = send(title, "UTF8String") ?: continue
            if (utf8.getString(0) == windowTitle) return win
        }
        return null
    }

    override fun setClickThrough(enabled: Boolean) {
        try {
            if (!resolved) {
                window = findWindow()
                resolved = true
                if (window != null) log.info { "macOS native click-through active." }
                else log.warn { "NSWindow '$windowTitle' not found; native click-through disabled (Phase 1 baseline)." }
            }
            val win = window ?: return
            if (enabled == lastEnabled) return          // avoid redundant messages
            lastEnabled = enabled
            // setIgnoresMouseEvents: takes a BOOL; true => clicks pass through.
            send(win, "setIgnoresMouseEvents:", NativeLong(if (enabled) 1 else 0))
        } catch (t: Throwable) {
            if (window != null || !resolved) {
                log.warn { "Mac setClickThrough failed; disabling native click-through: ${t.message}" }
            }
            // Never strand the window ignoring the mouse: if we're giving up while
            // the last applied state was pass-through, force it interactive first.
            if (lastEnabled == true) {
                runCatching { window?.let { send(it, "setIgnoresMouseEvents:", NativeLong(0)) } }
                lastEnabled = false
            }
            window = null
            resolved = true
        }
    }
}
