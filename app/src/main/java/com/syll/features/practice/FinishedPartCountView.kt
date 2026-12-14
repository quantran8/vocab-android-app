package com.syll.features.practice

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.practice.FinishedPart
import com.syll.domain.practice.PartOpening
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The finished line in [PartOpeningView]: its centre below the top, and its 15 sp text against the count's 30. */
private val LINE_CENTER = Spacing.m + Spacing.l / 2
private const val LINE_SCALE = 0.5f
/** Half of the line's check mark and gap, which push its text off centre. */
private val LINE_TEXT_SHIFT = 10.dp

/**
 * iOS `FinishedPartCountView`, between two daily parts: the words just finished fly one by one into their count, which
 * then shrinks into the finished line [PartOpeningView] keeps at the top (ios_app design/DESIGN_SYSTEM.md 6.1). The
 * tiles stay white: the count says the words were done, not that they were right. Moves on by itself; a tap skips it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FinishedPartCountView(finished: FinishedPart, onCounted: () -> Unit, onEnd: () -> Unit) {
    val words = finished.words
    val stagger = minOf(MotionTokens.partCountStagger, MotionTokens.partCountStaggerLimit / maxOf(words.size - 1, 1))
    val scroll = rememberScrollState()
    var count by remember { mutableIntStateOf(0) }
    val flights = remember(finished) { words.map { Animatable(0f) } }
    val bump = remember { Animatable(1f) }
    val shrink = remember { Animatable(0f) }
    var container by remember { mutableStateOf<LayoutCoordinates?>(null) }
    /** The count's centre, where the tiles land. */
    var target by remember { mutableStateOf(Offset.Zero) }
    val centers = remember(finished) { words.map { mutableStateOf(Offset.Zero) } }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val latestOnCounted by rememberUpdatedState(onCounted)
    val latestOnEnd by rememberUpdatedState(onEnd)

    fun centerOf(coordinates: LayoutCoordinates): Offset? =
        container?.takeIf { it.isAttached }?.localBoundingBoxOf(coordinates, clipBounds = false)?.center

    LaunchedEffect(finished) {
        delay(millis(MotionTokens.transitionDuration + MotionTokens.partCountRest))
        val start = SystemClock.uptimeMillis()
        suspend fun until(seconds: Double) = delay(maxOf(0L, start + millis(seconds) - SystemClock.uptimeMillis()))
        flights.forEachIndexed { index, flight ->
            launch {
                until(index * stagger)
                flight.animateTo(1f, tween(millis(MotionTokens.partCountFlightDuration).toInt(), easing = LinearEasing))
            }
        }
        // Fixed times, so a late frame doesn't push the later words back.
        for (index in words.indices) {
            until(index * stagger + MotionTokens.partCountFlightDuration)
            count = index + 1
        }
        latestOnCounted()
        val counted = (words.size - 1) * stagger + MotionTokens.partCountFlightDuration
        until(maxOf(counted + MotionTokens.partCountSettle, MotionTokens.partCountLeast))
        shrink.animateTo(1f, MotionTokens.partCountShrink.spec())
        latestOnEnd()
    }
    LaunchedEffect(count) {
        if (count == 0) return@LaunchedEffect
        bump.animateTo(MotionTokens.partCountBumpScale, MotionTokens.partCountBumpUp.spec())
        bump.animateTo(1f, MotionTokens.partCountBumpDown.spec())
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { container = it }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onEnd),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(scroll, enabled = false)
                // Few words sit in the middle; many start at the top and run under the bar.
                .heightIn(min = maxHeight)
                .padding(horizontal = Spacing.practiceGutter, vertical = Spacing.m),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.l, Alignment.CenterVertically),
        ) {
            Text(
                finished.text(maxOf(count, 1)),
                style = Typography.stat.copy(letterSpacing = Typography.displayTracking.sp, fontFeatureSettings = "tnum"),
                color = lerp(SyllColors.ink, SyllColors.successInk, shrink.value),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .onGloballyPositioned { coordinates -> centerOf(coordinates)?.let { target = it } }
                    .graphicsLayer {
                        val scale = bump.value * (1 - (1 - LINE_SCALE) * shrink.value)
                        scaleX = scale
                        scaleY = scale
                        translationX = direction * LINE_TEXT_SHIFT.toPx() * shrink.value
                        translationY = (LINE_CENTER.toPx() - target.y) * shrink.value
                        alpha = if (count > 0) 1f else 0f
                    },
            )
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                words.forEachIndexed { index, word ->
                    PartWordTile(
                        PartOpening.Word(word),
                        Modifier
                            .onGloballyPositioned { coordinates -> centerOf(coordinates)?.let { centers[index].value = it } }
                            .graphicsLayer {
                                val time = flights[index].value
                                val t = MotionTokens.partCountFlight.transform(time)
                                val scale = 1 - (1 - MotionTokens.partCountTileScale) * t
                                scaleX = scale
                                scaleY = scale
                                translationX = (target.x - centers[index].value.x) * t
                                translationY = (target.y - centers[index].value.y) * t
                                // Gone over the last quarter of the flight.
                                alpha = ((1 - time) / 0.25f).coerceIn(0f, 1f)
                            },
                    )
                }
            }
        }
        Box(Modifier.matchParentSize()) { WordsFade(scroll, bottomPadding = Spacing.m, Modifier.align(Alignment.BottomCenter)) }
    }
}

private fun millis(seconds: Double): Long = (seconds * 1000).toLong()
