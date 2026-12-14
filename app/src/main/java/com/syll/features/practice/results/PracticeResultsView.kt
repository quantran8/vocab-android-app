package com.syll.features.practice.results

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.syll.R
import com.syll.domain.ranking.SessionEffort
import com.syll.designsystem.components.ActionButtonKind
import com.syll.designsystem.components.PrimaryButton
import com.syll.designsystem.components.SecondaryButton
import com.syll.designsystem.components.SkeletonBlock
import com.syll.designsystem.components.skeletonAccessibility
import com.syll.designsystem.components.skeletonSweep
import com.syll.designsystem.components.cardSurface
import com.syll.designsystem.components.pressScaleClickable
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.tokens.Radii
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.practice.CelebrationMilestone
import com.syll.domain.practice.CelebrationVariant
import com.syll.domain.practice.CommitSummary
import com.syll.domain.practice.PracticeResult
import com.syll.domain.practice.ResultSection
import com.syll.domain.practice.ResultTile
import com.syll.domain.practice.ScopeEvents
import com.syll.domain.practice.WordMilestone
import com.syll.designsystem.components.Illustration
import com.syll.domain.ranking.TierKey
import com.syll.features.ranking.nameRes
import com.syll.features.ranking.tierBadge
import com.syll.features.ranking.storyRes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * iOS `PracticeResultsView`: the end of a session, one screen. [SessionCelebrationView] with the result tiles that have
 * something to show under Syllie, and a card for each milestone the celebration left out (it plays only the rarest). LP
 * is only the pill; there is no LP card. Takes plain data so a lab can show it from fixtures.
 */
@Composable
fun PracticeResultsView(
    result: PracticeResult,
    scopeEvents: ScopeEvents?,
    onChooseTopics: (() -> Unit)?,
    /** Only for the fallback grid of a session saved before the result groups existed. */
    firstTryCount: Int,
    /** Random, Weak and Speaking: plan the same practice again. */
    onPracticeAgain: (() -> Unit)?,
    onDone: () -> Unit,
    /** LP and Tier across the session; null from a backend without ranking. */
    effort: SessionEffort? = null,
    /** The collection this session finished, for the title; null otherwise. */
    finishedScopeName: String? = null,
    wordMilestone: WordMilestone? = null,
    /** Settings' "End of session" demo picks what Syllie does and says; a session leaves both null. */
    fixedVariant: CelebrationVariant? = null,
    sampleCelebration: SessionCelebration? = null,
    /** The commit hasn't answered yet: Syllie celebrates, the numbers and actions wait. */
    isSaving: Boolean = false,
    /** The celebration began before the commit answered, so it keeps the title that fits any session. */
    celebratesEarly: Boolean = false,
) {
    // Only a finished collection changes the actions; a finished topic is not called out.
    val finishedCollection = scopeEvents?.collectionCompleted == true
    var sheetSection by remember { mutableStateOf<ResultSection?>(null) }
    val celebration = remember(result, effort, scopeEvents, finishedScopeName, wordMilestone, sampleCelebration, isSaving, celebratesEarly) {
        when {
            sampleCelebration != null -> sampleCelebration
            // In a daily chain the review's LP and milestone are already here; they wait for the rest.
            isSaving -> SessionCelebration.early(earnedLP = null)
            else -> SessionCelebration.of(result, effort, scopeEvents, wordMilestone, finishedScopeName)
                .let { if (celebratesEarly && it.milestone == null) SessionCelebration.early(it.earnedLP) else it }
        }
    }

    // A milestone that arrives late still gets its scene, from the start.
    key(celebration.milestone?.variant) {
        SessionCelebrationView(
            celebration,
            fixedVariant,
            isReady = !isSaving,
            details = { revealed ->
                if (isSaving) {
                    SkeletonBlock(
                        SkeletonHeight,
                        Modifier.padding(top = Spacing.l).entrance(revealed, STATS_DELAY).skeletonSweep().skeletonAccessibility(),
                        radius = Radii.card,
                    )
                } else {
                    Details(result, effort, wordMilestone, celebration.milestone, firstTryCount, revealed) { sheetSection = it }
                }
            },
        ) {
            if (finishedCollection && onChooseTopics != null) {
                PrimaryButton(stringResource(R.string.choose_another_collection), onClick = onChooseTopics)
                SecondaryButton(stringResource(R.string.later), onClick = onDone, kind = ActionButtonKind.OUTLINE)
            } else {
                PrimaryButton(stringResource(R.string.done), onClick = onDone)
                if (onPracticeAgain != null) SecondaryButton(stringResource(R.string.practice_again), onClick = onPracticeAgain)
            }
        }
    }

    sheetSection?.let { section -> SessionResultDetailSheet(result, section, onDismiss = { sheetSection = null }) }
}

/** About the height of a tile row. */
private val SkeletonHeight = 104.dp

/** The tiles come in after the title and the LP pill. */
private const val STATS_DELAY = CELEBRATION_STAGGER * 2

@Composable
private fun Details(
    result: PracticeResult,
    effort: SessionEffort?,
    wordMilestone: WordMilestone?,
    celebrated: CelebrationMilestone?,
    firstTryCount: Int,
    revealed: Boolean,
    onOpen: (ResultSection) -> Unit,
) {
    val tiles = result.tiles
    val lateDelay = STATS_DELAY + MotionTokens.celebrationStagger * 3
    Column(Modifier.fillMaxWidth().padding(top = Spacing.l)) {
        if (tiles != null) {
            if (tiles.isNotEmpty()) {
                TileRow(tiles, revealed, Modifier, onOpen)
                // The one way in to the sheet shown as a link; it opens at the top (the first tile's block).
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = Spacing.xs)
                        .defaultMinSize(minHeight = Spacing.minTouchTarget)
                        .entrance(revealed, lateDelay)
                        .pressScaleClickable { onOpen(tiles[0].section) },
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xxs, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.see_session_details), style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold), color = SyllColors.link)
                    Icon(Icons.Filled.KeyboardArrowRight, null, tint = SyllColors.link, modifier = Modifier.size(18.dp))
                }
            }
        } else {
            LegacyResultGrid(result.summary, firstTryCount, revealed, Modifier)
        }
        // What else this session reached, besides the milestone Syllie celebrates.
        val tierUp = effort?.celebratedTierUp
        val key = tierUp?.key
        if (celebrated !is CelebrationMilestone.Tier && tierUp != null && key != null) {
            TierUnlockedCard(tierUp.level, key, Modifier.padding(top = Spacing.s).entrance(revealed, lateDelay))
        }
        if (celebrated != null && celebrated !is CelebrationMilestone.Words && wordMilestone != null) {
            WordMilestoneCard(wordMilestone.words, Modifier.padding(top = Spacing.s).entrance(revealed, lateDelay))
        }
    }
}

/** iOS `TierUnlockedCard`: only when this session unlocked a Tier, its badge, its name and its story. Never a rank change. */
@Composable
private fun TierUnlockedCard(level: Int, key: TierKey, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().cardSurface().padding(Spacing.m).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.Top,
    ) {
        // The Profile Tier card's size (DESIGN_SYSTEM 4.7).
        Image(
            painterResource(Illustration.tierBadge(level, key).drawable), null,
            Modifier.size(40.dp).clearAndSetSemantics { },
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            Text(stringResource(R.string.you_unlocked_x, stringResource(key.nameRes)), style = Typography.emphasis, color = SyllColors.ink)
            Text(stringResource(key.storyRes), style = Typography.secondary, color = SyllColors.mutedInk)
        }
    }
}

/** iOS `WordMilestoneCard`: a word milestone reached in the same session as a rarer one. */
@Composable
private fun WordMilestoneCard(words: Int, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().cardSurface().padding(Spacing.m).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Lines up with the Tier card's badge.
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.AutoAwesome, null, tint = SyllColors.reward)
        }
        Text(stringResource(R.string.x_words_learned, words), style = Typography.emphasis, color = SyllColors.ink, modifier = Modifier.weight(1f))
    }
}

/** Tiles of equal height and width; a part with nothing to report has no tile. Each rises in, staggered. */
@Composable
private fun TileRow(tiles: List<ResultTile>, hasAppeared: Boolean, modifier: Modifier, onTap: (ResultSection) -> Unit) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        tiles.forEachIndexed { index, tile ->
            ResultTileView(
                tile,
                revealed = hasAppeared,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .entrance(hasAppeared, STATS_DELAY + index * MotionTokens.celebrationStagger),
                onTap = { onTap(tile.section) },
            )
        }
    }
}

/**
 * iOS's results entrance: fades and rises from `enterOffset` on the `entrance` spring after [delaySeconds].
 * Reduced motion: simply there.
 */
fun Modifier.entrance(shown: Boolean, delaySeconds: Double): Modifier = composed {
    val motion = LocalMotion.current
    val progress = remember { Animatable(if (motion.reduceMotion) 1f else 0f) }
    LaunchedEffect(shown) {
        if (!shown || motion.reduceMotion) return@LaunchedEffect
        delay((delaySeconds * 1000).toLong())
        launch { progress.animateTo(1f, MotionTokens.entrance.spec()) }
    }
    graphicsLayer {
        alpha = progress.value.coerceIn(0f, 1f)
        translationY = (1 - progress.value) * MotionTokens.enterOffset.dp.toPx()
    }
}

/** iOS `LegacyResultGrid`: the count grid for a commit without result groups (a session an older backend saved). */
@Composable
private fun LegacyResultGrid(summary: CommitSummary, firstTryCount: Int, hasAppeared: Boolean, modifier: Modifier) {
    val known = summary.knownMeanings ?: 0
    // Only the stats this session actually moved; zeros would just distract.
    val stats = listOf(
        R.string.exercises_done to (summary.practiceTasks ?: 0),
        R.string.right_first_time to firstTryCount,
        R.string.meanings_reviewed to (summary.reviewedMeanings ?: 0),
        R.string.new_words to (summary.newWordGoalSlots ?: 0) - known,
        R.string.words_you_already_knew to known,
    ).filter { it.second > 0 }
    // Two per row; a stat left on its own takes the full row.
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        stats.chunked(2).forEachIndexed { row, pair ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                pair.forEachIndexed { column, (label, value) ->
                    val index = row * 2 + column
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .entrance(hasAppeared, STATS_DELAY + index * MotionTokens.celebrationStagger)
                            .cardSurface()
                            .padding(Spacing.m)
                            .semantics(mergeDescendants = true) {},
                        verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
                    ) {
                        Text("$value", style = Typography.stat.copy(fontFeatureSettings = "tnum"), color = SyllColors.ink)
                        Text(stringResource(label), style = Typography.micro, color = SyllColors.mutedInk)
                    }
                }
            }
        }
    }
}
