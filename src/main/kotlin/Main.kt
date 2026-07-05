import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import audio.AudioSupport
import audio.SoundPlayer
import config.AppConfig
import config.PersistedConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import io.github.oshai.kotlinlogging.KotlinLogging
import net.WsServer
import permissions.PermissionManager
import state.Bubble
import state.CueEvent
import state.IdleActivity
import state.PetCharacter
import state.PetViewModel
import state.SoundChoice
import state.UiState
import ui.BubbleView
import ui.PermissionPrompt
import ui.PetPicker
import ui.PetSprite
import ui.SettingsPanel
import ui.Sprites
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Point
import java.io.File
import kotlin.math.roundToInt
import kotlin.random.Random

private const val WINDOW_TITLE = "Pet Assistant"
private val BASE_SIZE = 220.dp
/** Idle-walk stepping interval; speed is ~40 px/s (add-idle-animations D2). */
private const val WALK_TICK_MS = 16L
private val log = KotlinLogging.logger {}

fun main() = application {
    // App-lifetime scope for non-UI work (VM timers, config writes, WS handlers).
    val appScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    val sound = remember { SoundPlayer() }
    val appConfig = remember { AppConfig(appScope) }
    val loaded = remember { appConfig.load() }

    val vm = remember {
        PetViewModel(
            scope = appScope,
            sound = sound,
            permissions = PermissionManager(),
            initialScale = loaded.scale,
            initialVolume = loaded.volume,
            initialSounds = loaded.sounds(),
            initialCharacter = PetCharacter.fromId(loaded.character),
            activitiesFor = Sprites::availableActivities,
        )
    }
    val server = remember { WsServer(vm) }
    LaunchedEffect(Unit) { server.start() }

    val ui by vm.uiState.collectAsState()

    val windowState = rememberWindowState(
        size = DpSize(BASE_SIZE * loaded.scale, BASE_SIZE * loaded.scale),
        position = WindowPosition.PlatformDefault,
    )

    // Keep window size in sync with the configured scale (sprite fills the window).
    LaunchedEffect(ui.scale) {
        windowState.size = DpSize(BASE_SIZE * ui.scale, BASE_SIZE * ui.scale)
    }

    // Open a native file picker, validate, import, and assign the chosen sound.
    val chooseFile: (CueEvent) -> Unit = { event ->
        val dialog = FileDialog(null as Frame?, "Elige un sonido (.wav)", FileDialog.LOAD)
        dialog.isVisible = true
        val dir = dialog.directory
        val name = dialog.file
        if (name != null && dir != null) {
            val src = File(dir, name)
            if (AudioSupport.isSupported(src)) {
                val imported = appConfig.importSound(event, src)
                vm.setEventSound(event, SoundChoice.File(imported.absolutePath))
            } else {
                vm.setNotice("Formato no compatible: usa WAV/AIFF/AU.")
            }
        }
    }

    Window(
        onCloseRequest = { server.stop(); exitApplication() },
        state = windowState,
        title = WINDOW_TITLE,
        undecorated = true,      // required for transparency
        transparent = true,      // only the sprite pixels show
        alwaysOnTop = true,
        resizable = false,
        visible = ui.visible,
    ) {
        var menuOpen by remember { mutableStateOf(false) }
        var walkMirrored by remember { mutableStateOf(false) }

        // When every auxiliary window (settings, picker, permission prompt) has
        // closed, bring the pet window back to front and re-focus it — macOS does
        // not re-activate an undecorated transparent window on its own, which left
        // drag and the context-menu popup dead after closing Ajustes.
        LaunchedEffect(ui.settingsOpen, ui.petPickerOpen, ui.bubble) {
            val auxOpen = ui.settingsOpen || ui.petPickerOpen || ui.bubble is Bubble.Permission
            if (!auxOpen && window.isShowing) {
                window.toFront()
                window.requestFocus()
            }
        }

        // Drag-to-move via AWT listeners with grab-offset (design D6): the offset
        // between cursor and window origin is captured on press and held constant,
        // so the pet tracks the cursor 1:1 with no drift and no feedback loop
        // (Compose drag deltas measured against the moving window oscillate).
        // Coordinates come from each native event (`xOnScreen`), NOT the global
        // MouseInfo poll, which goes stale on this JDK after aux-window cycles.
        androidx.compose.runtime.DisposableEffect(Unit) {
            var grab: Point? = null
            val dragListener = object : java.awt.event.MouseAdapter() {
                override fun mousePressed(e: java.awt.event.MouseEvent) {
                    if (e.button == java.awt.event.MouseEvent.BUTTON1) {
                        // A grab always wins over an idle activity (esp. a walk).
                        vm.interruptIdleActivity()
                        grab = Point(e.xOnScreen - window.x, e.yOnScreen - window.y)
                    }
                }
                override fun mouseDragged(e: java.awt.event.MouseEvent) {
                    grab?.let { window.setLocation(e.xOnScreen - it.x, e.yOnScreen - it.y) }
                }
                override fun mouseReleased(e: java.awt.event.MouseEvent) {
                    if (grab != null) {
                        grab = null
                        appConfig.save(currentConfig(window.location, vm.uiState.value))
                    }
                }
            }
            window.addMouseListener(dragListener)
            window.addMouseMotionListener(dragListener)
            onDispose {
                window.removeMouseListener(dragListener)
                window.removeMouseMotionListener(dragListener)
            }
        }

        // Idle walk (add-idle-animations D5): while WALKING, slide the window a
        // short random distance at a gentle pace. The VM owns the timing (it set
        // and will clear the activity); this effect owns the pixels. Cancelled
        // the instant idleActivity changes — an agent event or a grab — and the
        // final spot persists exactly like a drag end.
        LaunchedEffect(ui.idleActivity) {
            if (ui.idleActivity != IdleActivity.WALKING) {
                walkMirrored = false
                return@LaunchedEffect
            }
            try {
                while (!window.isShowing) delay(16)
                val startX = window.x
                val y = window.y
                val bounds = window.graphicsConfiguration?.bounds
                val minX = bounds?.x ?: (startX - 300)
                val maxX = ((bounds?.let { it.x + it.width } ?: (startX + window.width + 300)) - window.width)
                val delta = (100..300).random() * (if (Random.nextBoolean()) 1 else -1)
                val targetX = (startX + delta).coerceIn(minX, maxX.coerceAtLeast(minX))
                walkMirrored = targetX < startX
                val dir = if (targetX >= startX) 1 else -1
                val stepPx = 40.0 * WALK_TICK_MS / 1000.0
                var x = startX.toDouble()
                while (dir * (targetX - x) > stepPx) {
                    delay(WALK_TICK_MS)
                    x += dir * stepPx
                    window.setLocation(x.roundToInt(), y)
                }
                window.setLocation(targetX, y)
            } finally {
                walkMirrored = false
                appConfig.save(currentConfig(window.location, ui))
            }
        }

        // Restore persisted position (AWT pixels), clamped onto a visible display.
        LaunchedEffect(Unit) {
            val x = loaded.x
            val y = loaded.y
            if (x != null && y != null) {
                // Wait until the window is realized so width/height are known.
                while (!window.isShowing) delay(16)
                val (cx, cy) = AppConfig.clampToVisible(x, y, window.width, window.height)
                window.setLocation(cx, cy)
            }
        }

        // Persist scale/volume/sound changes (position is saved on drag end).
        LaunchedEffect(Unit) {
            snapshotFlow { listOf(ui.scale, ui.volume, ui.sounds, ui.character) }.collect {
                appConfig.save(currentConfig(window.location, ui))
            }
        }

        // The pet window is permanently interactive — no click-through sampling.
        // The cursor-polling sampler depended on MouseInfo/locationOnScreen, which
        // go silently stale on this JDK after an auxiliary window opens and closes
        // (evidence: sampler stopped seeing the cursor and stranded the window in
        // ignoresMouseEvents=true → all input dead). The window is sprite-sized,
        // so whole-window interactivity is the correct, dependency-free behavior;
        // macOS routes clicks outside the window bounds to whatever is behind.
        LaunchedEffect(Unit) {
            platform.ClickThrough.forWindow(window, WINDOW_TITLE).setClickThrough(false)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .petContextMenu {
                    // Focus the pet window first so the menu popup (focusable)
                    // doesn't dismiss itself on open when another window was key.
                    window.requestFocus()
                    menuOpen = true
                },
            contentAlignment = Alignment.Center,
        ) {
            PetSprite(
                character = ui.character,
                state = ui.state,
                idleActivity = ui.idleActivity,
                mirrored = walkMirrored,
            )

            // Only short Info bubbles ride on the tiny pet window. Permission
            // prompts (which can carry long file paths + need clickable buttons)
            // get their own readable window below.
            (ui.bubble as? Bubble.Info)?.let { info ->
                BubbleView(
                    bubble = info,
                    onResolve = { _, _ -> },
                    onDismiss = { vm.dismissBubble() },
                    modifier = Modifier.align(Alignment.TopCenter).padding(4.dp),
                )
            }

            // Right-click context menu, anchored near the sprite.
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Ajustes…") },
                    onClick = { menuOpen = false; vm.openSettings() },
                )
                DropdownMenuItem(
                    text = { Text(if (ui.visible) "Ocultar" else "Mostrar") },
                    onClick = { menuOpen = false; vm.setVisible(!ui.visible) },
                )
                DropdownMenuItem(
                    text = { Text("Salir") },
                    onClick = { menuOpen = false; server.stop(); exitApplication() },
                )
            }
        }
    }

    // Settings panel — a separate opaque window (design D3), shown on demand.
    // NEVER disposed, only hidden: destroying a secondary window kills mouse
    // delivery to the transparent pet window on macOS (observed on Temurin 26 —
    // evidence: AWT mousePressed stops arriving the instant the window is
    // disposed while ignoresMouseEvents=false). Toggling visibility avoids the
    // native teardown entirely.
    run {
        val settingsState = rememberWindowState(size = DpSize(440.dp, 720.dp))
        Window(
            onCloseRequest = { vm.closeSettings() },
            state = settingsState,
            visible = ui.settingsOpen,
            title = "Ajustes — $WINDOW_TITLE",
            alwaysOnTop = true,
            resizable = false,
        ) {
            SettingsPanel(
                ui = ui,
                onScale = vm::setScale,
                onVolume = vm::setVolume,
                onSelectPreset = { e, id -> vm.setEventSound(e, SoundChoice.Preset(id)) },
                onChooseFile = chooseFile,
                onClearToPreset = vm::clearEventSound,
                onPreview = vm::preview,
                onDismissNotice = { vm.setNotice(null) },
                onOpenPicker = { vm.openPicker() },
                onClose = { vm.closeSettings() },
            )
        }
    }

    // Pet picker — a gallery window to choose the active character (design D4).
    // Hidden, never disposed (same macOS teardown bug as the settings window).
    run {
        val pickerState = rememberWindowState(size = DpSize(440.dp, 380.dp))
        Window(
            onCloseRequest = { vm.closePicker() },
            state = pickerState,
            visible = ui.petPickerOpen,
            title = "Pip · Mascota",
            alwaysOnTop = true,
            resizable = false,
        ) {
            PetPicker(
                current = ui.character,
                characters = PetCharacter.entries,
                onSelect = { vm.setCharacter(it) },
                onClose = { vm.closePicker() },
            )
        }
    }

    // Permission prompt — its own readable, clickable window (the pet window is
    // far too small to hold a long request plus hit-able Sí/No buttons).
    // Hidden, never disposed (same macOS teardown bug as the settings window).
    run {
        val perm = ui.bubble as? Bubble.Permission
        val permState = rememberWindowState(
            size = DpSize(420.dp, 250.dp),
            position = WindowPosition(Alignment.Center),
        )
        Window(
            onCloseRequest = { perm?.let { vm.resolvePermission(it.requestId, false) } },
            state = permState,
            visible = perm != null,
            title = "Pip · Permiso",
            alwaysOnTop = true,
            resizable = false,
        ) {
            if (perm != null) {
                PermissionPrompt(
                    message = perm.text,
                    onYes = { vm.resolvePermission(perm.requestId, true) },
                    onNo = { vm.resolvePermission(perm.requestId, false) },
                )
            }
        }
    }

    Tray(
        icon = BitmapPainter(Sprites.imageBitmap(ui.character, state.PetState.IDLE)),
        tooltip = WINDOW_TITLE,
        menu = {
            Item(if (ui.visible) "Ocultar" else "Mostrar") { vm.setVisible(!ui.visible) }
            Item("Ajustes…") { vm.openSettings() }
            Item("Salir") { server.stop(); exitApplication() }
        },
    )
}

private fun currentConfig(pos: Point, ui: UiState) =
    PersistedConfig(x = pos.x, y = pos.y, scale = ui.scale, volume = ui.volume, character = ui.character.id)
        .withSounds(ui.sounds)

/**
 * Open the context menu on a secondary (right) button press, independent of the
 * primary-button drag (handled by AWT listeners in the window scope). Uses the
 * raw pointer stream so it coexists with drag without consuming its button.
 */
private fun Modifier.petContextMenu(onOpen: () -> Unit): Modifier = this.then(
    Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                // A context-menu request is the secondary button OR, on macOS, a
                // Ctrl+primary click (which the platform reports as primary).
                val isContextClick = event.type == PointerEventType.Press &&
                    (event.buttons.isSecondaryPressed ||
                        (event.buttons.isPrimaryPressed && event.keyboardModifiers.isCtrlPressed))
                if (isContextClick) onOpen()
            }
        }
    }
)

