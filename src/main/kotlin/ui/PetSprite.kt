package ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import state.IdleActivity
import state.PetCharacter
import state.PetState

/**
 * Renders the current state's sprite, filling the window. "Animation" is
 * lightweight motion over the static per-state bitmap (idle bob, working
 * pulse) — plus, while an idle activity is playing, a small flipbook cycled
 * from that activity's bundled frames (add-idle-animations D4). [mirrored]
 * flips the art horizontally (walks heading left reuse right-facing art).
 */
@Composable
fun PetSprite(
    character: PetCharacter,
    state: PetState,
    idleActivity: IdleActivity? = null,
    mirrored: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "pet")

    val bob by transition.animateFloat(
        initialValue = -3f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Reverse),
        label = "bob",
    )
    val pulse by transition.animateFloat(
        initialValue = 0.97f,
        targetValue = 1.03f,
        animationSpec = infiniteRepeatable(tween(500), RepeatMode.Reverse),
        label = "pulse",
    )

    // Activity flipbook: only in IDLE with an active activity that has art.
    val frames = remember(character, state, idleActivity) {
        if (state == PetState.IDLE && idleActivity != null) {
            Sprites.activityFrames(character, idleActivity)
        } else {
            emptyList()
        }
    }
    var frameIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(frames) {
        frameIndex = 0
        if (frames.size > 1 && idleActivity != null) {
            while (true) {
                delay(idleActivity.frameMs)
                frameIndex = (frameIndex + 1) % frames.size
            }
        }
    }

    val bitmap = if (frames.isNotEmpty()) {
        frames[frameIndex % frames.size]
    } else {
        Sprites.imageBitmap(character, state)
    }
    val scale = if (state == PetState.WORKING) pulse else 1f

    Image(
        bitmap = bitmap,
        contentDescription = "pet",
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = bob
                scaleX = if (mirrored) -1f else 1f
            }
            .scale(scale),
    )
}
