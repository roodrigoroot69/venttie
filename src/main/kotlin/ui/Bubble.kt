package ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.remember
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import state.Bubble

/**
 * The notification / permission bubble. It's anchored inside the window above the
 * sprite, so it naturally follows the pet when the window is dragged (spec:
 * "bubble follows the sprite"). Info bubbles dismiss on click; permission bubbles
 * carry Yes/No that resolve the round-trip by requestId.
 */
@Composable
fun BubbleView(
    bubble: Bubble,
    onResolve: (requestId: String, granted: Boolean) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .widthIn(max = 220.dp)
            .border(1.5.dp, ShellEdge, androidx.compose.foundation.shape.RoundedCornerShape(12.dp)),
        color = Shell,
        shadowElevation = 6.dp,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    ) {
        when (bubble) {
            is Bubble.Info -> Text(
                text = bubble.text,
                modifier = Modifier
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .clickableNoRipple(onDismiss),
                color = Ink,
                fontSize = 13.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )

            is Bubble.Permission -> androidx.compose.foundation.layout.Column(
                modifier = Modifier.padding(12.dp),
            ) {
                Text(
                    text = bubble.text,
                    color = Color(0x22, 0x22, 0x22),
                    fontSize = 13.sp,
                )
                Row(
                    modifier = Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(onClick = { onResolve(bubble.requestId, true) }) { Text("Sí") }
                    OutlinedButton(onClick = { onResolve(bubble.requestId, false) }) { Text("No") }
                }
            }
        }
    }
}

/** Tap-to-dismiss without the Material ripple/indication plumbing. */
@Composable
private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    return this.clickable(interactionSource = interaction, indication = null, onClick = onClick)
}
