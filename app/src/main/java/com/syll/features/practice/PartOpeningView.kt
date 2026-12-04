package com.syll.features.practice

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syll.R
import com.syll.designsystem.components.PinnedActionBar
import com.syll.designsystem.components.PrimaryButton
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.tokens.Borders
import com.syll.designsystem.tokens.Radii
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.practice.PartOpening
import com.syll.domain.practice.SessionPart
import kotlinx.coroutines.delay

private val ART_SIZE = 136.dp
private val TILE_MIN_HEIGHT = 56.dp
private val FADE_HEIGHT = 56.dp

/**
 * iOS `PartOpeningView`: opens each daily part (review, new words, new meanings) with the same frame: what was just
 * finished, the part's name, one sentence, its Spot and its words, never their meanings (ios_app docs/DESIGN_SYSTEM.md
 * 6.1). Sits in the flow, which draws the header above it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PartOpeningView(opening: PartOpening, onStart: () -> Unit) {
    val motion = LocalMotion.current
    val scroll = rememberScrollState()
    val bottomPadding = with(LocalDensity.current) { Spacing.l.roundToPx() }
    val hidesWordsBelow by remember(bottomPadding) { derivedStateOf { scroll.maxValue - scroll.value > bottomPadding } }
    val fade by animateFloatAsState(if (hidesWordsBelow) 1f else 0f, motion.animation(MotionTokens.press), label = "wordsFade")
    val kind = opening.groups.first().kind
    val isMixed = opening.groups.size > 1

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = Spacing.practiceGutter)
                .padding(top = Spacing.m, bottom = Spacing.l),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FinishedLine(opening.finished)
            Text(
                stringResource(
                    when (kind) {
                        SessionPart.Kind.REVIEW, SessionPart.Kind.PRACTICE -> R.string.review_words
                        SessionPart.Kind.NEW_WORDS -> R.string.learn_new_words
                        SessionPart.Kind.NEW_MEANINGS -> R.string.learn_new_meanings
                    },
                ),
                style = Typography.stat.copy(letterSpacing = Typography.displayTracking.sp),
                color = SyllColors.ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = Spacing.xs).semantics { heading() },
            )
            Text(
                sentence(opening),
                style = Typography.body,
                color = SyllColors.bodyInk,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = Spacing.xs),
            )
            Image(
                painterResource(art(kind)),
                contentDescription = null,
                modifier = Modifier.padding(top = Spacing.m).size(ART_SIZE),
            )
            opening.groups.forEachIndexed { groupIndex, group ->
                if (isMixed) {
                    Text(
                        stringResource(
                            if (group.kind == SessionPart.Kind.NEW_MEANINGS) R.string.x_new_meanings_of_words_you_know else R.string.x_new_words,
                            group.words.size,
                        ),
                        style = Typography.wordClass.copy(fontWeight = FontWeight.Bold),
                        color = SyllColors.ink,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = Spacing.l).semantics { heading() },
                    )
                }
                FlowRow(
                    Modifier.fillMaxWidth().padding(top = if (isMixed) Spacing.m else Spacing.l),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    group.words.forEachIndexed { index, word ->
                        WordTile(word, Modifier.tileEntrance(tileDelay(opening, groupIndex, index)))
                    }
                }
            }
        }
        // A long list runs under the button.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(FADE_HEIGHT)
                .graphicsLayer { alpha = fade }
                .background(Brush.verticalGradient(listOf(SyllColors.canvas.copy(alpha = 0f), SyllColors.canvas))),
        )
    }
    StepActionBar {
        PinnedActionBar(gutter = Spacing.practiceGutter) {
            PrimaryButton(stringResource(R.string.start), onClick = onStart)
        }
    }
}

/** Seconds: tiles pop in one by one in reading order, across groups, once the screen has slid in. */
private fun tileDelay(opening: PartOpening, groupIndex: Int, index: Int): Double {
    val counts = opening.groups.map { it.words.size }
    val position = counts.take(groupIndex).sum() + index
    val gaps = maxOf(counts.sum() - 1, 1)
    val stagger = minOf(MotionTokens.partTileStagger, MotionTokens.partTileStaggerLimit / gaps)
    return MotionTokens.transitionDuration + position * stagger
}

/** Only drawn differently: the tile keeps its place from the first frame, so the layout never jumps. */
@Composable
private fun Modifier.tileEntrance(delaySeconds: Double): Modifier {
    if (LocalMotion.current.reduceMotion) return this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay((delaySeconds * 1000).toLong())
        progress.animateTo(1f, MotionTokens.partTile.spec())
    }
    return graphicsLayer {
        val t = progress.value
        val scale = MotionTokens.partTileScale + (1 - MotionTokens.partTileScale) * t
        scaleX = scale
        scaleY = scale
        translationY = (1 - t) * Spacing.xs.toPx()
        alpha = t.coerceIn(0f, 1f)
    }
}

/** Keeps its height when nothing came before, so the title never moves between parts. */
@Composable
private fun FinishedLine(finished: SessionPart.Kind?) {
    Row(
        Modifier.defaultMinSize(minHeight = Spacing.l),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (finished != null) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = SyllColors.successInk, modifier = Modifier.size(16.dp))
            Text(
                stringResource(if (finished == SessionPart.Kind.REVIEW) R.string.review_complete else R.string.new_words_complete),
                style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold),
                color = SyllColors.successInk,
            )
        }
    }
}

@Composable
private fun sentence(opening: PartOpening): String {
    val group = opening.groups.first()
    val count = group.words.size
    return when {
        opening.groups.size > 1 -> stringResource(R.string.x_new_words_x_new_meanings, count, opening.groups[1].words.size)
        group.kind == SessionPart.Kind.NEW_WORDS -> pluralStringResource(R.plurals.x_words_you_haven_t_learned_yet, count, count)
        group.kind == SessionPart.Kind.NEW_MEANINGS && count == 1 ->
            stringResource(R.string.you_already_know_this_word_now_learn_one_more_me)
        group.kind == SessionPart.Kind.NEW_MEANINGS ->
            pluralStringResource(R.plurals.you_already_know_these_x_words_now_learn_one_mor, count, count)
        else -> pluralStringResource(R.plurals.x_words_you_ve_learned_review_them_to_remember_t, count, count)
    }
}

@DrawableRes
private fun art(kind: SessionPart.Kind): Int = when (kind) {
    SessionPart.Kind.REVIEW, SessionPart.Kind.PRACTICE -> R.drawable.ringcards_spot
    SessionPart.Kind.NEW_WORDS -> R.drawable.box_card_spot
    SessionPart.Kind.NEW_MEANINGS -> R.drawable.newmeaning_spot
}

@Composable
private fun WordTile(word: PartOpening.Word, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(Radii.tile)
    Column(
        modifier
            .semantics(mergeDescendants = true) {}
            .padding(bottom = Spacing.tileDepth)
            .drawBehind {
                drawRoundRect(
                    SyllColors.tileDepth,
                    topLeft = Offset(0f, Spacing.tileDepth.toPx()),
                    size = size,
                    cornerRadius = CornerRadius(Radii.tile.toPx()),
                )
            }
            .background(SyllColors.surface, shape)
            .border(Borders.card, SyllColors.stroke, shape)
            .defaultMinSize(minHeight = TILE_MIN_HEIGHT)
            .padding(horizontal = Spacing.m, vertical = Spacing.xs),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(word.text, style = Typography.wordClass.copy(fontWeight = FontWeight.Bold), color = SyllColors.ink)
        word.topic?.let { Text(it, style = Typography.tab, color = SyllColors.mutedInk) }
    }
}
