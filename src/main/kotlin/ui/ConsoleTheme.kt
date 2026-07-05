package ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------------------------------------------------------------------
// The "handheld virtual-pet console" identity, shared by the Settings and
// Mascota windows. Visual source of truth: mockups/pet-settings-v2.html.
// ---------------------------------------------------------------------------

// --- Palette (D0) ---------------------------------------------------------
internal val Desk = Color(0xFF211E2E)
internal val DeskGlowTR = Color(0xFF34304A)
internal val DeskGlowBL = Color(0xFF2F2842)
internal val ShellHi = Color(0xFFFFF7E7)
internal val Shell = Color(0xFFFBEFD8)
internal val ShellLo = Color(0xFFF4E6C9)
internal val ShellEdge = Color(0xFFE7C79C)
internal val ShellLine = Color(0xFFECDCBC)
internal val ScreenHi = Color(0xFFF1F8EF)
internal val ScreenBg = Color(0xFFE7F1E6)
internal val ScreenEdge = Color(0xFFC6DCC7)
internal val Ink = Color(0xFF40374A)
internal val InkSoft = Color(0xFF8A7F97)
internal val Tangerine = Color(0xFFFF784E)
internal val TangerineDeep = Color(0xFFE85F36)
internal val Grape = Color(0xFF6C5CE7)
internal val GrapeDeep = Color(0xFF574BC2)
internal val GrapeShadow = Color(0xFF453A9E)
internal val Mint = Color(0xFF37C98B)
internal val Amber = Color(0xFFFFC24B)
internal val Danger = Color(0xFFFF5D6C)
internal val TrackDim = Color(0xFFEBDFC4)

/** The dark dotted desk the console devices sit on (D1). */
internal fun Modifier.deskBackdrop(): Modifier = drawBehind {
    drawRect(Desk)
    drawRect(
        Brush.radialGradient(
            colors = listOf(DeskGlowTR, Color.Transparent),
            center = Offset(size.width * 0.82f, -size.height * 0.06f),
            radius = size.width * 0.95f,
        ),
    )
    drawRect(
        Brush.radialGradient(
            colors = listOf(DeskGlowBL, Color.Transparent),
            center = Offset(size.width * 0.06f, size.height * 1.06f),
            radius = size.width * 0.8f,
        ),
    )
    val dot = Color(0x0BFFFFFF)
    val step = 26.dp.toPx()
    val r = 1.4.dp.toPx()
    var y = step / 2
    while (y < size.height) {
        var x = step / 2
        while (x < size.width) {
            drawCircle(dot, r, Offset(x, y))
            x += step
        }
        y += step
    }
}

/** The cream gradient device shell with warm edge (D2). */
@Composable
internal fun ConsoleDevice(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = modifier
            .shadow(20.dp, shape, clip = false)
            .clip(shape)
            .background(Brush.verticalGradient(0f to ShellHi, 0.42f to Shell, 1f to ShellLo))
            .border(2.dp, ShellEdge, shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        content = content,
    )
}

/** Status dots + mono letter-spaced wordmark + hover-reactive close. */
@Composable
internal fun ConsoleTitlebar(wordmark: String, onClose: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 2.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(Danger)
        Spacer(Modifier.width(6.dp))
        StatusDot(Amber)
        Spacer(Modifier.width(6.dp))
        StatusDot(Mint)
        Spacer(Modifier.width(14.dp))
        Text(
            wordmark.uppercase(),
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            letterSpacing = 2.6.sp,
            fontWeight = FontWeight.Medium,
            color = InkSoft,
        )
        Spacer(Modifier.weight(1f))
        CloseButton(onClose)
    }
}

@Composable
private fun StatusDot(color: Color) {
    Box(Modifier.size(11.dp).clip(CircleShape).background(color))
}

@Composable
private fun CloseButton(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(shape)
            .background(if (hovered) Color.White else Color.Transparent)
            .border(1.5.dp, if (hovered) ShellLine else Color.Transparent, shape)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text("✕", fontSize = 15.sp, color = if (hovered) Ink else InkSoft)
    }
}

/** Mono uppercase field label, optionally with the bold value at the right (D10). */
@Composable
internal fun MonoLabel(text: String, modifier: Modifier = Modifier, value: String? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text.uppercase(),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            letterSpacing = 1.8.sp,
            fontWeight = FontWeight.Medium,
            color = InkSoft,
        )
        if (value != null) {
            Spacer(Modifier.weight(1f))
            Text(value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
        }
    }
}

/** Mono footnote used in device footers (`SE GUARDA SOLO ✓`). */
@Composable
internal fun MonoNote(text: String) {
    Text(
        text.uppercase(),
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        letterSpacing = 1.5.sp,
        color = InkSoft,
    )
}

/**
 * A button standing on a hard 4dp base that visibly depresses on press (D6):
 * the base stays put while the face slides down over it, like a console key.
 */
@Composable
internal fun Press3D(
    baseColor: Color,
    shape: RoundedCornerShape,
    background: Brush,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    border: BorderStroke? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val lift by animateDpAsState(if (pressed) 4.dp else 0.dp, tween(60), label = "press3d")
    Box(modifier) {
        Box(Modifier.matchParentSize().padding(top = 4.dp).background(baseColor, shape))
        Box(
            modifier = Modifier
                .padding(bottom = 4.dp)
                .offset(y = lift)
                .clip(shape)
                .background(background)
                .then(if (border != null) Modifier.border(border, shape) else Modifier)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}

/** The grape primary action (`Listo`) shared by both windows. */
@Composable
internal fun PrimaryButton3D(label: String, onClick: () -> Unit) {
    Press3D(
        baseColor = GrapeShadow,
        shape = RoundedCornerShape(13.dp),
        background = Brush.verticalGradient(listOf(Grape, GrapeDeep)),
        onClick = onClick,
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 26.dp, vertical = 12.dp),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}

/** The context-menu shell: cream gradient card with the warm console edge. */
@Composable
internal fun ConsoleMenu(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .shadow(12.dp, shape, clip = false)
            .clip(shape)
            .background(Brush.verticalGradient(0f to ShellHi, 1f to Shell))
            .border(1.5.dp, ShellEdge, shape)
            .padding(vertical = 7.dp),
        content = content,
    )
}

/**
 * Context-menu row in the console identity: icon + bold label, tangerine on
 * hover (danger items hover red — the "this one is different" signal).
 */
@Composable
internal fun ConsoleMenuItem(
    icon: String,
    label: String,
    onClick: () -> Unit,
    danger: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val bg = when {
        hovered && danger -> Danger
        hovered -> Tangerine
        else -> Color.Transparent
    }
    Row(
        modifier = Modifier
            .padding(horizontal = 7.dp)
            .widthIn(min = 182.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(icon, fontSize = 14.sp, modifier = Modifier.width(20.dp))
        Spacer(Modifier.width(9.dp))
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (hovered) Color.White else Ink)
    }
}

/** Thin warm separator between menu groups. */
@Composable
internal fun ConsoleMenuDivider() {
    Box(
        Modifier
            .padding(horizontal = 11.dp, vertical = 5.dp)
            .fillMaxWidth()
            .height(1.5.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(ShellLine),
    )
}

/**
 * Console pill switch: grape track when on, dim cream when off, with the same
 * tangerine orb as the slider thumb sliding between ends.
 */
@Composable
internal fun ConsoleToggle(checked: Boolean, onToggle: (Boolean) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val thumbX by animateDpAsState(if (checked) 22.dp else 2.dp, tween(120), label = "toggle")
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .size(width = 46.dp, height = 26.dp)
            .clip(shape)
            .background(if (checked) Grape else TrackDim)
            .border(1.5.dp, if (hovered) Tangerine else ShellEdge, shape)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null) { onToggle(!checked) },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .offset(x = thumbX)
                .size(20.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        0f to Color.White,
                        0.2f to Color.White,
                        0.55f to Tangerine,
                        1f to TangerineDeep,
                        center = Offset(7f, 6f),
                        radius = 26f,
                    ),
                )
                .border(2.dp, Color.White, CircleShape),
        )
    }
}

/**
 * White trigger control (selects, the Mascota control): hover/active tangerine
 * border with a warm inset-bottom hint (D7).
 */
@Composable
internal fun ConsoleTrigger(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(11.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White)
            .drawBehind {
                drawRect(
                    Color(0x33D2B478),
                    topLeft = Offset(0f, size.height - 2.dp.toPx()),
                    size = Size(size.width, 2.dp.toPx()),
                )
            }
            .border(1.5.dp, if (active || hovered) Tangerine else ShellEdge, shape)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}
