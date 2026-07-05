package ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import io.github.oshai.kotlinlogging.KotlinLogging
import state.IdleActivity
import state.PetCharacter
import state.PetState
import java.awt.BasicStroke
import java.awt.Color
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.image.BufferedImage
import java.util.concurrent.ConcurrentHashMap
import javax.imageio.ImageIO

private val log = KotlinLogging.logger {}

/**
 * Resolves the sprite for a `(character, state)`. The [PetCharacter.BLOB] is drawn
 * programmatically (task 1.5 / §12 — no bundled binaries); image-based characters
 * load `resources/pets/<id>/<state>.png`. Bitmaps are memoized per pair; a missing
 * or undecodable image falls back to the Blob for that state (design D7) so the pet
 * never crashes over bad art.
 */
object Sprites {
    const val SIZE = 256

    /** Programmatic Blob, one image per state — also the fallback for other characters. */
    private val blob: Map<PetState, BufferedImage> =
        PetState.entries.associateWith { renderBlob(it) }

    private val cache = ConcurrentHashMap<Pair<PetCharacter, PetState>, ImageBitmap>()
    private val frameCache = ConcurrentHashMap<Pair<PetCharacter, IdleActivity>, List<ImageBitmap>>()

    fun imageBitmap(character: PetCharacter, state: PetState): ImageBitmap =
        cache.getOrPut(character to state) { load(character, state) }

    /**
     * Flipbook frames for an idle activity: `pets/<id>/idle/<activity>_<n>.png`,
     * n = 1, 2, … consecutive (capped). Empty list = the character has no art
     * for this activity, so it never plays (add-idle-animations D3).
     */
    fun activityFrames(character: PetCharacter, activity: IdleActivity): List<ImageBitmap> =
        frameCache.getOrPut(character to activity) { loadFrames(character, activity) }

    /** The activities a character can perform = those with bundled frames. */
    fun availableActivities(character: PetCharacter): Set<IdleActivity> =
        IdleActivity.entries.filterTo(mutableSetOf()) { activityFrames(character, it).isNotEmpty() }

    private fun loadFrames(character: PetCharacter, activity: IdleActivity): List<ImageBitmap> {
        if (!character.imageBased) return emptyList()
        val frames = mutableListOf<ImageBitmap>()
        for (n in 1..MAX_ACTIVITY_FRAMES) {
            val path = "/pets/${character.id}/idle/${activity.id}_$n.png"
            val img = runCatching {
                Sprites::class.java.getResourceAsStream(path)?.use { ImageIO.read(it) }
            }.getOrNull() ?: break
            frames += img.toComposeImageBitmap()
        }
        return frames
    }

    private const val MAX_ACTIVITY_FRAMES = 8

    private fun load(character: PetCharacter, state: PetState): ImageBitmap {
        if (!character.imageBased) return blob.getValue(state).toComposeImageBitmap()

        val path = "/pets/${character.id}/${state.name.lowercase()}.png"
        val img = runCatching {
            Sprites::class.java.getResourceAsStream(path)?.use { ImageIO.read(it) }
        }.getOrNull()

        if (img == null) {
            log.warn { "Sprite '$path' missing/undecodable; falling back to Blob for $state." }
            return blob.getValue(state).toComposeImageBitmap()
        }
        return img.toComposeImageBitmap()
    }

    private fun bodyColor(state: PetState) = when (state) {
        PetState.IDLE -> Color(0x5B, 0x84, 0xB1)
        PetState.WORKING -> Color(0x3A, 0x86, 0xFF)
        PetState.HAPPY -> Color(0x3D, 0xC0, 0x6C)
        PetState.ERROR -> Color(0xE0, 0x4F, 0x4F)
        PetState.ALERT -> Color(0xF2, 0xA6, 0x2E)
    }

    private fun renderBlob(state: PetState): BufferedImage {
        val img = BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.composite = java.awt.AlphaComposite.Clear
        g.fillRect(0, 0, SIZE, SIZE)
        g.composite = java.awt.AlphaComposite.SrcOver

        // Body: a circle inset from the edges so corners stay transparent.
        val inset = 24.0
        val d = SIZE - 2 * inset
        g.color = bodyColor(state)
        g.fill(Ellipse2D.Double(inset, inset, d, d))

        // Eyes.
        g.color = Color.WHITE
        val eyeY = SIZE * 0.42
        val eyeR = SIZE * 0.07
        val eyeDx = SIZE * 0.16
        g.fill(Ellipse2D.Double(SIZE / 2.0 - eyeDx - eyeR, eyeY - eyeR, eyeR * 2, eyeR * 2))
        g.fill(Ellipse2D.Double(SIZE / 2.0 + eyeDx - eyeR, eyeY - eyeR, eyeR * 2, eyeR * 2))
        g.color = Color(0x22, 0x22, 0x22)
        val pupil = eyeR * 0.5
        g.fill(Ellipse2D.Double(SIZE / 2.0 - eyeDx - pupil, eyeY - pupil, pupil * 2, pupil * 2))
        g.fill(Ellipse2D.Double(SIZE / 2.0 + eyeDx - pupil, eyeY - pupil, pupil * 2, pupil * 2))

        // Mouth varies with mood.
        g.color = Color(0x22, 0x22, 0x22)
        g.stroke = BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        val mx = SIZE / 2.0
        val my = SIZE * 0.62
        val mw = SIZE * 0.22
        when (state) {
            PetState.HAPPY -> g.drawArc((mx - mw / 2).toInt(), (my - mw / 4).toInt(), mw.toInt(), (mw / 2).toInt(), 200, 140)
            PetState.ERROR -> g.drawArc((mx - mw / 2).toInt(), (my).toInt(), mw.toInt(), (mw / 2).toInt(), 20, 140)
            PetState.ALERT -> g.drawOval((mx - mw / 6).toInt(), (my - mw / 6).toInt(), (mw / 3).toInt(), (mw / 3).toInt())
            else -> g.drawLine((mx - mw / 2).toInt(), my.toInt(), (mx + mw / 2).toInt(), my.toInt())
        }
        g.dispose()
        return img
    }
}
