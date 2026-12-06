package com.syll.features.practice

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syll.designsystem.motion.Curves
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.tokens.Borders
import com.syll.designsystem.tokens.Radii
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import kotlin.random.Random

// iOS `LetterSurgeryPieces`: the letters of a misspelled word and their flight. Shared by the surgery task and the
// Puzzle Challenge.

internal val LETTER_TEXT = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 22.sp)

/** iOS `LetterBox` metrics: 38 × 50 at most. */
object LetterBoxMetrics {
    val width = 38.dp
    val height = 50.dp
    val gap = Spacing.xxs
}

enum class LetterTone { PLAIN, TINTED, CORRECT, WRONG }

/**
 * iOS `LetterBox`: one letter of a misspelled word. Only the look: the caller adds the click, its semantics and the
 * width (38 dp at most; a long word narrows the boxes to fit one line).
 */
@Composable
fun LetterBox(
    text: String,
    modifier: Modifier = Modifier,
    tone: LetterTone = LetterTone.PLAIN,
    isSelected: Boolean = false,
    /** A grey stand-in, like the reorder drop preview: the letter is deleted, or one is about to land. */
    isPlaceholder: Boolean = false,
) {
    val shape = RoundedCornerShape(Radii.chip)
    val (ink, face, border) = when (tone) {
        LetterTone.PLAIN -> Triple(SyllColors.ink, SyllColors.surface, SyllColors.stroke)
        LetterTone.TINTED -> Triple(SyllColors.selectedInk, SyllColors.selectedSurface, SyllColors.selectedDepth)
        LetterTone.CORRECT -> Triple(SyllColors.successInk, SyllColors.successSurface, SyllColors.success)
        LetterTone.WRONG -> Triple(SyllColors.errorInk, SyllColors.errorSurface, SyllColors.error)
    }
    Box(
        modifier
            .height(LetterBoxMetrics.height)
            // The selected box gets a 4 dp Blue 100 halo, like a focused field.
            .drawBehind {
                if (isSelected) {
                    val inset = Borders.focusHalo.toPx()
                    drawRoundRect(
                        SyllColors.focusHalo,
                        topLeft = Offset(-inset, -inset),
                        size = Size(size.width + inset * 2, size.height + inset * 2),
                        cornerRadius = CornerRadius(Radii.chip.toPx() + inset),
                    )
                }
            }
            .background(if (isPlaceholder) SyllColors.neutralSurface else face, shape)
            .then(
                when {
                    isSelected -> Modifier.border(Borders.card, SyllColors.interactive, shape)
                    !isPlaceholder -> Modifier.border(Borders.card, border, shape)
                    else -> Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (isPlaceholder) " " else text, style = LETTER_TEXT, color = ink, maxLines = 1, overflow = TextOverflow.Clip)
    }
}

/** iOS `LetterFrameID`. */
sealed interface LetterFrameId {
    data class Letter(val index: Int) : LetterFrameId
    data class Key(val letter: String) : LetterFrameId
}

/** iOS `LetterFlyer`: a letter in flight, in the coordinates of the box that overlays the flyers. */
class LetterFlyer(
    val letter: String,
    val from: Offset,
    val control: Offset,
    val to: Offset,
    val size: Size,
    val spin: Float,
    /** True for the discarded letter (flies off screen); false for the key's letter flying into the slot. */
    val isThrown: Boolean,
) {
    val id = nextId++

    companion object {
        private var nextId = 0L
        const val THROW_DURATION_MS = 700L
        /** The new letter leaves just after the old one is thrown, so the two don't overlap in the slot. */
        const val INCOMING_DELAY_MS = 120L
        /** `snap` mostly settles in this time; the slot then shows the letter for real. */
        const val INCOMING_FLIGHT_MS = 420L

        /** Lobbed up in a parabola: the apex sits well above the box, then it drops away off one side. */
        fun thrown(letter: String, box: Rect, density: Density): LetterFlyer {
            val center = box.center
            val side = if (Random.nextBoolean()) 1f else -1f
            val reach = density.density
            val lift = Random.nextInt(420, 561).toFloat() * reach
            return LetterFlyer(
                letter = letter,
                from = center,
                control = Offset(center.x + side * 260 * reach, center.y - lift * 2),
                to = Offset(center.x + side * 640 * reach, center.y + 80 * reach),
                size = box.size,
                spin = side * Random.nextInt(120, 241),
                isThrown = true,
            )
        }

        /** Rises from the key and arcs over into the slot. */
        fun incoming(letter: String, key: Rect, box: Rect, density: Density): LetterFlyer {
            val start = key.center
            val center = box.center
            return LetterFlyer(
                letter = letter,
                from = start,
                control = Offset((start.x + center.x) / 2, minOf(start.y, center.y) - 60 * density.density),
                to = center,
                size = box.size,
                spin = 0f,
                isThrown = false,
            )
        }
    }
}

/** iOS `FlyingLetter` + `ArcEffect`: a letter moving along a quadratic Bézier, centred on the curve. */
@Composable
fun FlyingLetter(flyer: LetterFlyer) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, if (flyer.isThrown) tween(650, easing = Curves.easeIn) else MotionTokens.snap.spec())
    }
    val shape = RoundedCornerShape(Radii.chip)
    val density = LocalDensity.current
    // Both pieces wear the selected look: the slot they leave or land in is the selected one.
    Box(
        Modifier
            .size(with(density) { flyer.size.width.toDp() }, with(density) { flyer.size.height.toDp() })
            .graphicsLayer {
                val t = progress.value
                val u = 1 - t
                val x = u * u * flyer.from.x + 2 * u * t * flyer.control.x + t * t * flyer.to.x
                val y = u * u * flyer.from.y + 2 * u * t * flyer.control.y + t * t * flyer.to.y
                translationX = x - flyer.size.width / 2
                translationY = y - flyer.size.height / 2
                val scale = if (flyer.isThrown) 1.3f + 0.1f * t else 0.8f + 0.2f * t
                scaleX = scale
                scaleY = scale
                rotationZ = flyer.spin * t
                alpha = if (flyer.isThrown) 1 - t else 1f
            }
            .background(SyllColors.selectedSurface, shape)
            .border(Borders.card, SyllColors.interactive, shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(flyer.letter, style = LETTER_TEXT, color = SyllColors.selectedInk, maxLines = 1)
    }
}
