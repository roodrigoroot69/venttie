package ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * The human-in-the-loop approval surface, in the console identity: a cream
 * device on the dark desk asking exactly one question. The message renders
 * untruncated in a scrollable mono block (what you approve is what runs), and
 * a countdown shows the auto-deny deadline — no click within [timeoutSeconds]
 * means No (the ViewModel enforces that; the bar just makes it visible).
 */
@Composable
fun PermissionPrompt(
    message: String,
    onYes: () -> Unit,
    onNo: () -> Unit,
    /** Auto-No deadline in seconds, or null when the prompt waits indefinitely. */
    timeoutSeconds: Int? = 30,
) {
    Box(Modifier.fillMaxSize().deskBackdrop()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            ConsoleDevice(Modifier.fillMaxWidth()) {
                ConsoleTitlebar("Pip · Permiso", onClose = onNo)

                Text("🐾  Pip necesita tu permiso", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                Spacer(Modifier.height(3.dp))
                Text("¿Permitir esta acción?", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = InkSoft)
                Spacer(Modifier.height(10.dp))

                // The action, verbatim — scrollable, monospace, never truncated here.
                val msgShape = RoundedCornerShape(11.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp, max = 96.dp)
                        .clip(msgShape)
                        .background(Color.White)
                        .border(1.5.dp, ShellEdge, msgShape)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                ) {
                    Text(message, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Ink)
                }

                Spacer(Modifier.height(10.dp))
                if (timeoutSeconds != null) {
                    AutoDenyCountdown(timeoutSeconds)
                } else {
                    NoDeadlineNote()
                }
                Spacer(Modifier.height(12.dp))

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Press3D(
                        baseColor = Color(0xFFC24552),
                        shape = RoundedCornerShape(13.dp),
                        background = Brush.verticalGradient(listOf(Color.White, Color(0xFFFFE7E9))),
                        border = BorderStroke(1.5.dp, Danger),
                        onClick = onNo,
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            Text("No", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Danger)
                        }
                    }
                    Press3D(
                        baseColor = GrapeShadow,
                        shape = RoundedCornerShape(13.dp),
                        background = Brush.verticalGradient(listOf(Grape, GrapeDeep)),
                        onClick = onYes,
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            Text("Sí", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
            }
        }
    }
}

/** Shown instead of the countdown when Auto-No is disabled in Ajustes. */
@Composable
private fun NoDeadlineNote() {
    Row(Modifier.height(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "SIN LÍMITE — RESPONDE CUANDO QUIERAS",
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            letterSpacing = 1.2.sp,
            color = InkSoft,
        )
    }
}

/**
 * The visible deadline: a draining bar plus a mono readout. Purely informative —
 * the actual auto-deny lives in PermissionManager; this just ticks the same clock.
 */
@Composable
private fun AutoDenyCountdown(timeoutSeconds: Int) {
    val totalMs = timeoutSeconds * 1000L
    var remainingMs by remember { mutableLongStateOf(totalMs) }
    LaunchedEffect(Unit) {
        val startedAt = System.currentTimeMillis()
        while (remainingMs > 0) {
            delay(100)
            remainingMs = (totalMs - (System.currentTimeMillis() - startedAt)).coerceAtLeast(0)
        }
    }
    val fraction = remainingMs / totalMs.toFloat()
    val barColor = if (fraction < 0.25f) Danger else Tangerine

    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .weight(1f)
                .height(6.dp)
                .drawBehind {
                    val corner = CornerRadius(size.height / 2f)
                    drawRoundRect(TrackDim, cornerRadius = corner)
                    if (fraction > 0f) {
                        drawRoundRect(barColor, size = Size(size.width * fraction, size.height), cornerRadius = corner)
                    }
                },
        )
        Spacer(Modifier.width(10.dp))
        Text(
            "AUTO-NO EN ${(remainingMs / 1000) + if (remainingMs % 1000 > 0) 1 else 0} S",
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            letterSpacing = 1.2.sp,
            color = if (fraction < 0.25f) Danger else InkSoft,
        )
    }
}
