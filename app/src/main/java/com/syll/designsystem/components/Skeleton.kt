package com.syll.designsystem.components

import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.syll.R
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.tokens.Radii
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography

// iOS `Skeleton.swift`: placeholders for content that is loading (ios_app docs/DESIGN_SYSTEM.md 5.7).

/**
 * One line of text. It takes the style's real line height, so the content replaces it without a jump. [width] is the
 * longest the line gets; null fills the row.
 */
@Composable
fun SkeletonLine(style: TextStyle, width: Dp? = null, modifier: Modifier = Modifier) {
    Text(
        " ",
        style = style,
        maxLines = 1,
        modifier = modifier
            .then(if (width != null) Modifier.widthIn(max = width) else Modifier)
            .fillMaxWidth()
            .drawBehind {
                val inset = Spacing.xxs.toPx()
                drawRoundRect(
                    SyllColors.ink100,
                    topLeft = Offset(0f, inset),
                    size = Size(size.width, size.height - 2 * inset),
                    cornerRadius = CornerRadius(Radii.highlight.toPx()),
                )
            },
    )
}

/** A picture, avatar, tile or control. A null [width] fills the row. */
@Composable
fun SkeletonBlock(height: Dp, modifier: Modifier = Modifier, width: Dp? = null, radius: Dp = Radii.chip) {
    Box(
        modifier
            .then(if (width != null) Modifier.width(width) else Modifier.fillMaxWidth())
            .height(height)
            .background(SyllColors.ink100, RoundedCornerShape(radius)),
    )
}

/** Share of the width the band of light covers. */
private const val SWEEP_BAND = 0.5f

/** The light crossing the placeholders. Goes right after `cardSurface()`, so the card's border stays still. */
fun Modifier.skeletonSweep(): Modifier = composed {
    if (LocalMotion.current.reduceMotion) return@composed Modifier
    // The frame clock is shared, which keeps every card on the screen in step.
    val time = remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) withInfiniteAnimationFrameMillis { time.longValue = it } }
    drawWithContent {
        drawContent()
        val elapsed = time.longValue % (MotionTokens.skeletonCycle * 1000).toLong()
        val progress = (elapsed / (MotionTokens.skeletonSweep * 1000).toFloat()).coerceAtMost(1f)
        val x = -SWEEP_BAND + progress * (1 + SWEEP_BAND)
        val clear = SyllColors.surface.copy(alpha = 0f)
        val brush = Brush.horizontalGradient(
            listOf(clear, SyllColors.surface.copy(alpha = 0.7f), clear),
            startX = x * size.width,
            endX = (x + SWEEP_BAND) * size.width,
        )
        scale(scaleX = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, scaleY = 1f) { drawRect(brush) }
    }
}

/** TalkBack reads a whole skeleton as one "Loading". */
@Composable
fun Modifier.skeletonAccessibility(): Modifier {
    val label = stringResource(R.string.loading)
    return clearAndSetSemantics { contentDescription = label }
}

private val WORD_WIDTHS = listOf(128.dp, 96.dp, 152.dp, 112.dp)

/** Word rows of My Words and "Words you added": the word, a line under it, a small mark at the end. */
@Composable
fun WordRowsSkeleton(count: Int, modifier: Modifier = Modifier, verticalPadding: Dp = Spacing.s) {
    Column(modifier.fillMaxWidth().skeletonSweep().skeletonAccessibility()) {
        repeat(count) { index ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = verticalPadding),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                    SkeletonLine(Typography.wordClass.copy(fontWeight = FontWeight.Bold), WORD_WIDTHS[index % WORD_WIDTHS.size])
                    SkeletonLine(Typography.secondary, 88.dp)
                }
                SkeletonBlock(Spacing.xs, width = 24.dp, radius = Spacing.xxs)
            }
            CardDivider()
        }
    }
}
