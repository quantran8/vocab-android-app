package com.syll.features.auth

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.syll.R
import com.syll.designsystem.components.SyllieMood
import com.syll.designsystem.components.SyllieView
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors

/** iOS `LinearGradient.sky`, the sky of Welcome and log-in: Blue 200 → 100 → 50. */
internal val SkyGradient = Brush.verticalGradient(0f to SyllColors.blue200, 0.48f to SyllColors.blue100, 1f to SyllColors.blue50)

/** The `Syllie` artboard is 520 × 430 and his body takes about 79% of its width: 188 dp at this height. */
internal val MaxSkySyllieHeight = 197.dp

/**
 * iOS `LogInSky`: the top of the log-in screen, its clouds running into the canvas below, and Syllie hovering in it. It
 * takes the height it is given; at least [syllieHeight] and the room around him. [topInset] is the status bar's height:
 * the sky runs under it, Syllie stays below. TalkBack reads it as the screen's heading, which isn't written anywhere.
 */
@Composable
internal fun LogInSky(syllieHeight: Dp, topInset: Dp, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.log_in)
    Box(
        modifier
            .fillMaxWidth()
            .background(SkyGradient)
            .clearAndSetSemantics {
                contentDescription = label
                heading()
            },
    ) {
        SkyClouds(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(130.dp))
        HoveringSyllie(
            Modifier
                .align(Alignment.Center)
                .padding(top = topInset)
                .padding(vertical = Spacing.xl)
                .size(width = syllieHeight * (520f / 430f), height = syllieHeight),
        )
    }
}

@Composable
private fun HoveringSyllie(modifier: Modifier) {
    if (LocalMotion.current.reduceMotion) {
        SyllieView(SyllieMood.IDLE, modifier)
        return
    }
    val hover = rememberInfiniteTransition(label = "logInHover")
    val y by hover.animateFloat(
        initialValue = 5f,
        targetValue = -5f,
        animationSpec = infiniteRepeatable(
            tween(MotionTokens.logInHover.millis, easing = MotionTokens.logInHover.easing),
            RepeatMode.Reverse,
        ),
        label = "y",
    )
    SyllieView(SyllieMood.IDLE, modifier.graphicsLayer { translationY = y.dp.toPx() })
}

/** Centre and radii on a 390 × 130 strip. */
private data class Cloud(val x: Float, val y: Float, val rx: Float, val ry: Float)

private val farClouds = listOf(Cloud(60f, 78f, 76f, 34f), Cloud(196f, 88f, 86f, 28f), Cloud(330f, 72f, 84f, 38f))
private val nearClouds = listOf(Cloud(10f, 112f, 82f, 34f), Cloud(128f, 118f, 84f, 28f), Cloud(256f, 116f, 88f, 30f), Cloud(382f, 108f, 80f, 38f))

/**
 * Soft white clouds along the bottom edge. iOS blurs them by 7 pt; Compose's blur needs Android 12, so each cloud's edge
 * is a gradient of about that width instead.
 */
@Composable
private fun SkyClouds(modifier: Modifier) {
    Canvas(modifier) {
        scale(size.width / STRIP_WIDTH, size.height / STRIP_HEIGHT, pivot = Offset.Zero) {
            farClouds.forEach { cloud(it, 0.55f) }
            nearClouds.forEach { cloud(it, 1f) }
            drawRect(
                Brush.verticalGradient(
                    listOf(SyllColors.canvas.copy(alpha = 0f), SyllColors.canvas),
                    startY = BANK_TOP - CLOUD_BLUR,
                    endY = BANK_TOP + CLOUD_BLUR,
                ),
                topLeft = Offset(0f, BANK_TOP - CLOUD_BLUR),
                size = Size(STRIP_WIDTH, STRIP_HEIGHT - BANK_TOP + CLOUD_BLUR),
            )
        }
    }
}

private const val STRIP_WIDTH = 390f
private const val STRIP_HEIGHT = 130f
/** Below this line the strip is all cloud. */
private const val BANK_TOP = 116f
private const val CLOUD_BLUR = 7f

private fun DrawScope.cloud(cloud: Cloud, alpha: Float) {
    val color = SyllColors.canvas.copy(alpha = alpha)
    val center = Offset(cloud.x, cloud.y)
    val radius = cloud.ry + CLOUD_BLUR
    // A circle as tall as the cloud, stretched to its width.
    withTransform({ scale(cloud.rx / cloud.ry, 1f, pivot = center) }) {
        drawCircle(
            Brush.radialGradient(
                (cloud.ry - CLOUD_BLUR) / radius to color,
                1f to color.copy(alpha = 0f),
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
        )
    }
}
