package ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import state.PetCharacter
import state.PetState

/**
 * The pet-picker gallery as a console device (D9): a tile per character (idle
 * preview + name), the active one highlighted. Selecting a tile switches the
 * pet live via [onSelect]. Pure UI. Visual source of truth:
 * mockups/pet-settings-v2.html (open with #picker).
 */
@Composable
fun PetPicker(
    current: PetCharacter,
    characters: List<PetCharacter>,
    onSelect: (PetCharacter) -> Unit,
    onClose: () -> Unit,
) {
    Box(Modifier.fillMaxSize().deskBackdrop()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            ConsoleDevice(Modifier.fillMaxWidth()) {
                ConsoleTitlebar("Pip · Mascota", onClose)

                Text(
                    "Toca una para cambiar de compañero — cambia en vivo",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = InkSoft,
                    modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    characters.forEach { character ->
                        CharacterTile(character = character, selected = character == current) { onSelect(character) }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    MonoNote("Cambia en vivo ✓")
                    Spacer(Modifier.weight(1f))
                    PrimaryButton3D("Listo", onClose)
                }
            }
        }
    }
}

@Composable
private fun CharacterTile(character: PetCharacter, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    // Console-key feel: lift on hover, sink on press.
    val offsetY by animateDpAsState(
        targetValue = if (pressed) 2.dp else if (hovered) (-2).dp else 0.dp,
        animationSpec = tween(80),
        label = "tile",
    )
    val shape = RoundedCornerShape(16.dp)
    val borderColor = when {
        selected -> Grape
        hovered -> Tangerine
        else -> ShellEdge
    }
    Column(
        modifier = Modifier
            .width(128.dp)
            .offset(y = offsetY)
            .clip(shape)
            .background(if (selected) Color(0xFFF3F0FF) else Color.White)
            .border(if (selected) 2.5.dp else 1.5.dp, borderColor, shape)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(top = 14.dp, start = 12.dp, end = 12.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            bitmap = Sprites.imageBitmap(character, PetState.IDLE),
            contentDescription = character.displayName,
            modifier = Modifier.size(84.dp),
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selected) {
                Text("✓ ", fontSize = 13.sp, color = Mint, fontWeight = FontWeight.ExtraBold)
            }
            Text(
                character.displayName,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (selected) GrapeDeep else Ink,
            )
        }
    }
}
