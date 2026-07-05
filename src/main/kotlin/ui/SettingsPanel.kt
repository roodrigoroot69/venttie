package ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import state.CueEvent
import state.PetCharacter
import state.PetState
import state.SoundChoice
import state.SoundPresets
import state.UiState
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * The settings panel as the handheld console: the cream device on the dark
 * desk, with the live pet screen up top and console controls below. Pure UI —
 * every action is a callback so the host owns the file dialog, imports, and
 * the ViewModel. Visual source of truth: mockups/pet-settings-v2.html.
 */
@Composable
fun SettingsPanel(
    ui: UiState,
    onScale: (Float) -> Unit,
    onVolume: (Float) -> Unit,
    onSelectPreset: (CueEvent, String) -> Unit,
    onChooseFile: (CueEvent) -> Unit,
    onClearToPreset: (CueEvent) -> Unit,
    onPreview: (CueEvent) -> Unit,
    onDismissNotice: () -> Unit,
    onOpenPicker: () -> Unit,
    onAutoDeny: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    // Preview reactions (D4): remember which event was tested, bump a nonce so
    // repeated tests of the same event replay the animation.
    var reactEvent by remember { mutableStateOf<CueEvent?>(null) }
    var reactNonce by remember { mutableIntStateOf(0) }
    val preview: (CueEvent) -> Unit = { event ->
        reactEvent = event
        reactNonce++
        onPreview(event)
    }

    Box(Modifier.fillMaxSize().deskBackdrop()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            ConsoleDevice(Modifier.fillMaxWidth()) {
                ConsoleTitlebar("Pip · Ajustes", onClose)

                PetScreen(scale = ui.scale, character = ui.character, reactEvent = reactEvent, reactNonce = reactNonce)
                Spacer(Modifier.height(12.dp))

                // Mascota (D8)
                MonoLabel("Mascota")
                Spacer(Modifier.height(7.dp))
                MascotaTrigger(name = ui.character.displayName, onClick = onOpenPicker)
                Spacer(Modifier.height(12.dp))

                // Tamaño
                MonoLabel("Tamaño", value = "${round1(ui.scale)}×")
                Spacer(Modifier.height(6.dp))
                SliderRow("🐣", "🦖") {
                    ConsoleSlider(ui.scale, 0.3f..4.0f, onScale, Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))

                // Volumen — the cap tracks the level: muted / low / high.
                val volCap = when {
                    ui.volume <= 0f -> "🔇"
                    ui.volume < 0.45f -> "🔉"
                    else -> "🔊"
                }
                MonoLabel("Volumen", value = "${(ui.volume * 100).roundToInt()}%")
                Spacer(Modifier.height(6.dp))
                SliderRow(volCap, "📢") {
                    ConsoleSlider(ui.volume, 0f..1f, onVolume, Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))

                HorizontalDivider(thickness = 2.dp, color = ShellLine)
                Spacer(Modifier.height(10.dp))
                MonoLabel("Permisos")
                Spacer(Modifier.height(8.dp))
                AutoDenyRow(enabled = ui.autoDenyEnabled, onToggle = onAutoDeny)
                Spacer(Modifier.height(12.dp))

                HorizontalDivider(thickness = 2.dp, color = ShellLine)
                Spacer(Modifier.height(10.dp))
                MonoLabel("Sonidos")
                Spacer(Modifier.height(10.dp))

                ui.notice?.let { msg ->
                    NoticeBanner(msg, onDismissNotice)
                    Spacer(Modifier.height(10.dp))
                }

                SoundRow("Permiso", Tangerine, CueEvent.PERMISSION, ui, onSelectPreset, onChooseFile, onClearToPreset, preview)
                Spacer(Modifier.height(10.dp))
                SoundRow("Tarea lista", Mint, CueEvent.DONE, ui, onSelectPreset, onChooseFile, onClearToPreset, preview)
                Spacer(Modifier.height(10.dp))
                SoundRow("Error", Danger, CueEvent.ERROR, ui, onSelectPreset, onChooseFile, onClearToPreset, preview)

                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    MonoNote("Se guarda solo ✓")
                    Spacer(Modifier.weight(1f))
                    PrimaryButton3D("Listo", onClose)
                }
            }
        }
    }
}

/**
 * The signature element (D3/D4): the pet in a recessed scanlined screen,
 * idling with an ambient bob, scaling live with size, and reacting to sound
 * tests — a happy pop for DONE, an alert shake for PERMISSION/ERROR.
 */
@Composable
private fun PetScreen(scale: Float, character: PetCharacter, reactEvent: CueEvent?, reactNonce: Int) {
    val bitmap = remember(character) { Sprites.imageBitmap(character, PetState.IDLE) }
    // Log-map the true 0.3×–4.0× range onto a gentle preview scale that stays framed.
    val norm = ((ln(scale) - ln(0.3f)) / (ln(4f) - ln(0.3f))).coerceIn(0f, 1f)
    val previewScale = 0.55f + norm * 0.95f

    val bob = rememberInfiniteTransition(label = "bob")
    val bobY by bob.animateFloat(
        initialValue = 0f,
        targetValue = -8f,
        animationSpec = infiniteRepeatable(tween(1700, easing = EaseInOutSine), RepeatMode.Reverse),
        label = "bobY",
    )
    val bobRot by bob.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1700, easing = EaseInOutSine), RepeatMode.Reverse),
        label = "bobRot",
    )

    val pop = remember { Animatable(1f) }
    val shakeX = remember { Animatable(0f) }
    LaunchedEffect(reactNonce) {
        if (reactNonce == 0) return@LaunchedEffect
        when (reactEvent) {
            CueEvent.DONE -> {
                shakeX.snapTo(0f)
                pop.snapTo(1f)
                pop.animateTo(1.18f, tween(160))
                pop.animateTo(0.94f, tween(150))
                pop.animateTo(1f, tween(140))
            }
            CueEvent.PERMISSION, CueEvent.ERROR -> {
                pop.snapTo(1f)
                shakeX.snapTo(0f)
                shakeX.animateTo(
                    0f,
                    keyframes {
                        durationMillis = 500
                        -6f at 100
                        6f at 200
                        -4f at 300
                        4f at 400
                        0f at 500
                    },
                )
            }
            null -> Unit
        }
    }

    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(148.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(ScreenHi, ScreenBg)))
            .drawBehind {
                // Scanlines.
                val line = Color(0x1A8CB48C)
                val step = 4.dp.toPx()
                val stroke = 1.dp.toPx()
                var y = 3.dp.toPx()
                while (y < size.height) {
                    drawRect(line, topLeft = Offset(0f, y), size = Size(size.width, stroke))
                    y += step
                }
                // Recessed top inner shadow.
                val inset = 12.dp.toPx()
                drawRect(
                    Brush.verticalGradient(listOf(Color(0x385A825A), Color.Transparent), endY = inset),
                    size = Size(size.width, inset),
                )
            }
            .border(2.dp, ScreenEdge, shape),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            bitmap = bitmap,
            contentDescription = "Vista previa de la mascota",
            modifier = Modifier.size(96.dp).graphicsLayer {
                scaleX = previewScale * pop.value
                scaleY = previewScale * pop.value
                translationY = bobY.dp.toPx()
                translationX = shakeX.value.dp.toPx()
                rotationZ = bobRot
            },
        )
        // Glossy sheen over everything, like the mockup's ::after.
        Box(
            Modifier.matchParentSize().drawBehind {
                drawRect(
                    Brush.linearGradient(
                        colors = listOf(Color(0x59FFFFFF), Color.Transparent),
                        start = Offset.Zero,
                        end = Offset(size.width * 0.7f, size.height),
                    ),
                )
            },
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0x8CFFFFFF))
                .padding(horizontal = 12.dp, vertical = 3.dp),
        ) {
            Text(
                "TAMAÑO ${round1(scale)}×",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                letterSpacing = 1.6.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF3F6B3F),
            )
        }
    }
}

/** The Auto-No switch: deny unanswered permission prompts after 30 s (fail-closed). */
@Composable
private fun AutoDenyRow(enabled: Boolean, onToggle: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("🛡", fontSize = 15.sp)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text("Auto-No (30 s)", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            Text(
                "Si está apagado, la pregunta espera hasta que respondas.",
                fontSize = 11.sp,
                color = InkSoft,
            )
        }
        Spacer(Modifier.width(10.dp))
        ConsoleToggle(checked = enabled, onToggle = onToggle)
    }
}

@Composable
private fun MascotaTrigger(name: String, onClick: () -> Unit) {
    ConsoleTrigger(onClick = onClick) {
        Text("🐾", fontSize = 14.sp)
        Spacer(Modifier.width(9.dp))
        Text(name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GrapeDeep, modifier = Modifier.weight(1f))
        Text("▸", fontSize = 13.sp, color = InkSoft)
    }
}

@Composable
private fun SliderRow(capStart: String, capEnd: String, slider: @Composable RowScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(capStart, fontSize = 15.sp)
        Spacer(Modifier.width(10.dp))
        slider()
        Spacer(Modifier.width(10.dp))
        Text(capEnd, fontSize = 15.sp)
    }
}

/**
 * Custom console slider (D5): grape fill over a dim cream track, big tangerine
 * orb thumb with a white ring. Fully drawn — Material's slider can't match the
 * mockup's proportions.
 */
@Composable
private fun ConsoleSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val fraction = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    Box(
        modifier
            .height(28.dp)
            .pointerInput(range) {
                val thumbR = 13.dp.toPx()
                fun set(x: Float) {
                    val f = ((x - thumbR) / (size.width - 2 * thumbR)).coerceIn(0f, 1f)
                    onChange(range.start + f * (range.endInclusive - range.start))
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    set(down.position.x)
                    drag(down.id) { change ->
                        set(change.position.x)
                        change.consume()
                    }
                }
            }
            .drawBehind {
                val trackH = 12.dp.toPx()
                val top = (size.height - trackH) / 2f
                val corner = CornerRadius(trackH / 2f)
                val thumbR = 13.dp.toPx()
                val cx = thumbR + fraction * (size.width - 2 * thumbR)
                val cy = size.height / 2f

                drawRoundRect(TrackDim, topLeft = Offset(0f, top), size = Size(size.width, trackH), cornerRadius = corner)
                drawRoundRect(Grape, topLeft = Offset(0f, top), size = Size(cx.coerceAtLeast(trackH), trackH), cornerRadius = corner)
                drawRoundRect(
                    color = ShellEdge,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, trackH),
                    cornerRadius = corner,
                    style = Stroke(1.5.dp.toPx()),
                )

                drawCircle(Color(0x59C85028), thumbR, Offset(cx, cy + 3.dp.toPx()))
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to Color.White,
                        0.2f to Color.White,
                        0.55f to Tangerine,
                        1f to TangerineDeep,
                        center = Offset(cx - 3.dp.toPx(), cy - 4.dp.toPx()),
                        radius = thumbR * 1.6f,
                    ),
                    radius = thumbR,
                    center = Offset(cx, cy),
                )
                drawCircle(Color.White, thumbR, Offset(cx, cy), style = Stroke(2.dp.toPx()))
            },
    )
}

@Composable
private fun SoundRow(
    label: String,
    dot: Color,
    event: CueEvent,
    ui: UiState,
    onSelectPreset: (CueEvent, String) -> Unit,
    onChooseFile: (CueEvent) -> Unit,
    onClearToPreset: (CueEvent) -> Unit,
    onPreview: (CueEvent) -> Unit,
) {
    val choice = ui.sounds[event] ?: SoundChoice.Preset(SoundPresets.NONE)
    val invalid = event in ui.invalidSounds

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(8.dp))
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.width(86.dp))
            Spacer(Modifier.width(8.dp))
            Selector(choice, event, onSelectPreset, onChooseFile, onClearToPreset, Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            TestButton3D { onPreview(event) }
        }
        if (invalid) {
            Spacer(Modifier.height(6.dp))
            Text(
                "No se pudo reproducir — vuelve a elegir un sonido.",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = Danger,
                modifier = Modifier.padding(start = 17.dp),
            )
        }
    }
}

/** The ▶ test key: a Press3D face on a tangerine base. */
@Composable
private fun TestButton3D(onClick: () -> Unit) {
    Press3D(
        baseColor = TangerineDeep,
        shape = RoundedCornerShape(13.dp),
        background = Brush.verticalGradient(listOf(Color.White, Color(0xFFFFE9DC))),
        border = androidx.compose.foundation.BorderStroke(1.5.dp, Tangerine),
        onClick = onClick,
    ) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Text("▶", fontSize = 15.sp, color = TangerineDeep, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Selector(
    choice: SoundChoice,
    event: CueEvent,
    onSelectPreset: (CueEvent, String) -> Unit,
    onChooseFile: (CueEvent) -> Unit,
    onClearToPreset: (CueEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val isFile = choice is SoundChoice.File
    val caret by animateFloatAsState(if (expanded) 180f else 0f, tween(150), label = "caret")

    Box(modifier) {
        ConsoleTrigger(active = expanded, onClick = { expanded = true }) {
            Text(
                choiceLabel(choice),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (isFile) GrapeDeep else Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (isFile) {
                // In-trigger clear: back to this event's default preset.
                Text(
                    "✕",
                    fontSize = 13.sp,
                    color = InkSoft,
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .clickable { onClearToPreset(event) }
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Text("▼", fontSize = 10.sp, color = InkSoft, modifier = Modifier.graphicsLayer { rotationZ = caret })
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SoundPresets.all.forEach { (id, name) ->
                val selected = choice is SoundChoice.Preset && choice.id == id
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(name, fontWeight = FontWeight.Bold, color = Ink)
                            if (selected) {
                                Spacer(Modifier.width(10.dp))
                                Text("✓", color = Mint, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    },
                    onClick = { expanded = false; onSelectPreset(event, id) },
                )
            }
            HorizontalDivider(color = ShellLine)
            DropdownMenuItem(
                text = { Text("⬆  Elegir archivo… (.wav)", color = GrapeDeep, fontWeight = FontWeight.Bold) },
                onClick = { expanded = false; onChooseFile(event) },
            )
        }
    }
}

@Composable
private fun NoticeBanner(message: String, onDismiss: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFFFFE7E9))
            .border(1.dp, Color(0xFFF3B7BE), shape)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("⚠", fontSize = 14.sp, color = Color(0xFFB02A37))
        Spacer(Modifier.width(8.dp))
        Text(message, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFB02A37), modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(
            "✕",
            fontSize = 13.sp,
            color = Color(0xFFB02A37),
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onDismiss)
                .padding(4.dp),
        )
    }
}

private fun choiceLabel(choice: SoundChoice): String = when (choice) {
    is SoundChoice.Preset -> SoundPresets.label(choice.id)
    is SoundChoice.File -> "🎵 " + choice.path.substringAfterLast('/').substringAfterLast('\\')
}

private fun round1(v: Float): String = (Math.round(v * 10f) / 10f).toString()
