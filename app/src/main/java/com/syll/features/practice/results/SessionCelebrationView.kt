package com.syll.features.practice.results

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rive.runtime.kotlin.core.Fit
import com.syll.R
import com.syll.app.LocalSoundEffects
import com.syll.data.SharedPreferencesKeyValueStore
import com.syll.designsystem.components.PinnedActionBar
import com.syll.designsystem.components.BoundRiveArtboard
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.practice.CelebrationCounts
import com.syll.domain.practice.CelebrationMilestone
import com.syll.domain.practice.CelebrationVariant
import com.syll.domain.practice.PracticeResult
import com.syll.domain.practice.ScopeEvents
import com.syll.domain.practice.WordMilestone
import com.syll.domain.ranking.SessionEffort
import com.syll.designsystem.components.Illustration
import com.syll.features.ranking.nameRes
import com.syll.features.ranking.storyRes
import com.syll.features.ranking.tierBadge
import java.text.NumberFormat
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** iOS `SessionCelebration`: what the celebration says, decided from the commit. */
data class SessionCelebration(
    /** Plays the milestone's scene; null gets a short variant. */
    val milestone: CelebrationMilestone? = null,
    val perfect: Boolean = false,
    /** Only reviewed: nothing new was learned. */
    val isReviewOnly: Boolean = false,
    /** For a finished collection's title. */
    val collectionName: String? = null,
    /** Null from a backend without ranking. */
    val earnedLP: Int? = null,
) {
    companion object {
        /** iOS `SessionCelebration.early`: starts before the commit answers, so it claims nothing about how the session went. */
        fun early(earnedLP: Int?) = SessionCelebration(earnedLP = earnedLP)

        fun of(
            result: PracticeResult,
            effort: SessionEffort?,
            scopeEvents: ScopeEvents?,
            wordMilestone: WordMilestone?,
            finishedScopeName: String?,
        ): SessionCelebration {
            val milestone = CelebrationMilestone.of(scopeEvents?.collectionCompleted == true, effort?.celebratedTierUp, wordMilestone)
            if (milestone != null) return SessionCelebration(milestone, collectionName = finishedScopeName, earnedLP = effort?.earned)
            val counts = CelebrationCounts.of(result.summary)
            return SessionCelebration(
                perfect = counts.perfect,
                isReviewOnly = counts.newWords + counts.newMeanings == 0 && counts.reviewed > 0,
                earnedLP = effort?.earned,
            )
        }
    }
}

@Composable
private fun SessionCelebration.title(): String = when (milestone) {
    is CelebrationMilestone.Words -> stringResource(R.string.words_learned_2)
    CelebrationMilestone.Collection ->
        if (collectionName != null) stringResource(R.string.you_ve_learned_every_word_in_x, collectionName) else stringResource(R.string.nice_work)
    is CelebrationMilestone.Tier -> stringResource(R.string.you_unlocked_x, stringResource(milestone.key.nameRes))
    null -> stringResource(
        when {
            perfect -> R.string.perfect_session
            isReviewOnly -> R.string.review_complete
            else -> R.string.nice_work
        },
    )
}

/** The artboard is a 390×844 screen: Syllie's stage is centred 230 pt down, about 220 pt tall. */
private const val ARTBOARD_WIDTH = 390f
private const val ARTBOARD_HEIGHT = 844f
/** Where the title starts, in artboard points: just under Syllie's stage; lower under the counted number. */
private const val COPY_TOP = 364f
private const val COPY_TOP_UNDER_NUMBER = 484f
private const val NUMBER_TOP = 384f
private const val NUMBER_SIZE = 88f
/** Where the light in `CelebrateUnlock` gathers and bursts: centred 110 down. */
private const val TIER_BADGE_TOP = 54f
private const val TIER_BADGE_WIDTH = 104f
private const val TIER_BADGE_HEIGHT = 112f
/** How much lower the title stands under a short variant's large pose. */
private const val TITLE_DROP = 86f
/** At timeline f54 (played at 0.7 speed) a short variant starts to shrink. */
private const val SHORT_SETTLE_CUE = 1.28
/** The cues count from the artboard's first frame, or from here if the file never loads. */
private const val START_LIMIT_MILLIS = 1_000L
private const val STAGGER = 0.15
/** With reduced motion the badge stands where Syllie would be, just above the title. */
private val BADGE_LIFT = 140.dp

/**
 * iOS `SessionCelebrationView`: the end of a session, one screen. Syllie celebrates on an artboard of `syllie.riv`, a
 * random short variant for most sessions and a milestone's own scene (ios_app docs/celebration-milestones.md); as he
 * lands the title, the LP pill, the caller's [details] (the result tiles, given whether he has landed) and its
 * [actions] pop in. Below Syllie the content scrolls on short screens. Tapping before he lands skips to the end.
 *
 * A short variant shows the title while Syllie is still large, lower down, then slides it up as he shrinks into his
 * place. In a milestone's scene the app draws what depends on data, in step with the artboard: the counting number
 * (behind Syllie) and the Tier's badge (in front).
 */
@Composable
fun SessionCelebrationView(
    celebration: SessionCelebration,
    fixedVariant: CelebrationVariant? = null,
    /** False while the session is still being saved: the actions wait for it. */
    isReady: Boolean = true,
    details: @Composable (revealed: Boolean) -> Unit = {},
    actions: @Composable ColumnScope.() -> Unit,
) {
    val motion = LocalMotion.current
    val sounds = LocalSoundEffects.current
    val context = LocalContext.current
    val milestone = celebration.milestone
    val variant = remember { milestone?.variant ?: fixedVariant ?: nextCelebrationVariant(SharedPreferencesKeyValueStore(context)) }
    /** The title comes before the rest. */
    var showsTitle by remember { mutableStateOf(false) }
    var showsCopy by remember { mutableStateOf(false) }
    /** Under Syllie's large pose, until he shrinks. */
    var titleIsLowered by remember { mutableStateOf(variant.isShort && !motion.reduceMotion) }
    val titleDrop by animateFloatAsState(if (titleIsLowered) TITLE_DROP else 0f, motion.travel(MotionTokens.celebrationTitleSettle), label = "titleDrop")
    /** Set once the artboard is playing; the soundtrack starts then. */
    var hasStarted by remember { mutableStateOf(false) }
    var clockStarted by remember { mutableStateOf(false) }
    val actionsAlpha = remember { Animatable(0f) }
    val showsActions = showsCopy && isReady

    fun reveal() {
        showsTitle = true
        titleIsLowered = false
        showsCopy = true
    }

    LaunchedEffect(variant) {
        sounds.prepareCues(listOf(variant.soundtrack))
        if (!motion.reduceMotion) {
            withTimeoutOrNull(START_LIMIT_MILLIS) { snapshotFlow { hasStarted }.first { it } }
            val start = SystemClock.uptimeMillis()
            suspend fun until(seconds: Double) = delay(maxOf(0L, start + (seconds * 1000).toLong() - SystemClock.uptimeMillis()))
            clockStarted = true
            until(variant.titleCueSeconds)
            showsTitle = true
            if (variant.isShort) {
                until(SHORT_SETTLE_CUE)
                titleIsLowered = false
            }
            until(variant.landingSeconds)
        }
        reveal()
    }
    LaunchedEffect(showsActions) {
        if (!showsActions) return@LaunchedEffect
        if (motion.reduceMotion) {
            actionsAlpha.animateTo(1f, MotionTokens.reducedCrossfade.spec())
        } else {
            delay((STAGGER * 4 * 1000).toLong())
            actionsAlpha.animateTo(1f, MotionTokens.entrance.spec())
        }
    }
    DisposableEffect(variant) { onDispose { sounds.stopCue(variant.soundtrack) } }

    var barHeight by remember { mutableIntStateOf(0) }
    Box(
        Modifier
            .fillMaxSize()
            .clickable(remember { MutableInteractionSource() }, indication = null) { reveal() },
    ) {
        // The artboard is drawn from the top of the screen, status bar included, like the design frame. It runs under
        // the action bar, so Syllie's effects may start or fall behind it.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val scale = maxWidth.value / ARTBOARD_WIDTH
            val copyTop = if (milestone is CelebrationMilestone.Words) COPY_TOP_UNDER_NUMBER else COPY_TOP
            StageBehind(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                stage = {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        // Behind Syllie, who flies past it.
                        if (milestone is CelebrationMilestone.Words) {
                            MilestoneNumber(milestone.count, (NUMBER_SIZE * scale).dp, clockStarted, Modifier.padding(top = (NUMBER_TOP * scale).dp))
                        }
                        if (!motion.reduceMotion) {
                            CelebrationArtboard(
                                variant, celebration.perfect, (milestone as? CelebrationMilestone.Tier)?.accent,
                                Modifier.fillMaxWidth().height((ARTBOARD_HEIGHT * scale).dp),
                                onStart = {
                                    if (!hasStarted) {
                                        hasStarted = true
                                        sounds.playCue(variant.soundtrack)
                                    }
                                },
                            )
                        } else if (milestone !is CelebrationMilestone.Tier) {
                            Box(Modifier.padding(top = (COPY_TOP * scale).dp - BADGE_LIFT)) { CelebrationBadge() }
                        }
                        if (milestone is CelebrationMilestone.Tier) {
                            MilestoneTierBadge(
                                milestone, clockStarted,
                                Modifier
                                    .padding(top = (TIER_BADGE_TOP * scale).dp)
                                    .size((TIER_BADGE_WIDTH * scale).dp, (TIER_BADGE_HEIGHT * scale).dp),
                            )
                        }
                    }
                },
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.screenGutter)
                        .padding(top = (copyTop * scale).dp, bottom = Spacing.l + with(LocalDensity.current) { barHeight.toDp() }),
                ) {
                    Copy(celebration, showsTitle, showsCopy, loweredBy = { (titleDrop * scale).dp })
                    details(showsCopy)
                }
            }
        }
        // Laid out from the start so the scroll area keeps its size; untouchable and unread until Syllie lands and the session is saved.
        PinnedActionBar(
            Modifier
                .align(Alignment.BottomCenter)
                .onSizeChanged { barHeight = it.height }
                .graphicsLayer { alpha = actionsAlpha.value.coerceIn(0f, 1f) }
                .then(if (showsActions) Modifier else Modifier.clearAndSetSemantics { }.blockTouches()),
        ) {
            actions()
        }
    }
}

/** Swallows every touch before the children see it. */
private fun Modifier.blockTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
    }
}

/** The title and the LP pill; with no LP earned, one line says why. */
@Composable
private fun Copy(celebration: SessionCelebration, showsTitle: Boolean, showsCopy: Boolean, loweredBy: () -> Dp) {
    // The counted words stand above their title, so TalkBack reads both as one line.
    val label = (celebration.milestone as? CelebrationMilestone.Words)?.let { stringResource(R.string.x_words_learned, it.count) }
    Column(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            celebration.title(),
            style = Typography.display,
            color = SyllColors.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .semantics {
                    heading()
                    label?.let { contentDescription = it }
                }
                .graphicsLayer { translationY = loweredBy().toPx() }
                .popIn(showsTitle, 0.0),
        )
        (celebration.milestone as? CelebrationMilestone.Tier)?.let {
            Text(
                stringResource(it.key.storyRes),
                style = Typography.secondary,
                color = SyllColors.mutedInk,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = Spacing.xs).popIn(showsCopy, 0.0),
            )
        }
        celebration.earnedLP?.let { lp ->
            Column(
                Modifier.padding(top = Spacing.l).popIn(showsCopy, STAGGER),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                LPPill(lp, Modifier)
                if (lp == 0) {
                    Text(
                        stringResource(R.string.each_word_earns_lp_a_limited_number_of_times_a_d),
                        style = Typography.micro,
                        color = SyllColors.mutedInk,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/**
 * iOS `.background(alignment: .top)`: [stage] is drawn behind [content] from its top edge at its own height, and the
 * layout is only as tall as [content], so the scroll view scrolls only when the content needs it.
 */
@Composable
private fun StageBehind(modifier: Modifier, stage: @Composable () -> Unit, content: @Composable () -> Unit) {
    Layout(contents = listOf(stage, content), modifier = modifier) { (stageMeasurables, contentMeasurables), constraints ->
        val loose = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        val contentPlaceables = contentMeasurables.map { it.measure(loose) }
        val width = contentPlaceables.maxOfOrNull { it.width } ?: constraints.minWidth
        val height = contentPlaceables.maxOfOrNull { it.height } ?: 0
        val stagePlaceables = stageMeasurables.map { it.measure(loose) }
        layout(width, height) {
            stagePlaceables.forEach { it.place(0, 0) }
            contentPlaceables.forEach { it.place(0, 0) }
        }
    }
}

/** The pause between the copy's lines; the tiles follow two of them after the title. */
internal const val CELEBRATION_STAGGER = STAGGER

/** iOS `CelebrationVariant.next`: a random short variant, never the one it gave last time. */
private fun nextCelebrationVariant(storage: SharedPreferencesKeyValueStore): CelebrationVariant {
    val pick = CelebrationVariant.pick(CelebrationVariant.of(storage.getString(LAST_VARIANT_KEY)))
    storage.putString(LAST_VARIANT_KEY, pick.raw)
    return pick
}

private const val LAST_VARIANT_KEY = "celebration.lastShortVariant"

/** iOS `CelebrationArtboardView`: the variant's artboard with its view model set before the state machine starts. Decorative only. */
@Composable
private fun CelebrationArtboard(variant: CelebrationVariant, perfect: Boolean, accent: Long?, modifier: Modifier, onStart: () -> Unit) {
    BoundRiveArtboard(
        variant.artboard,
        modifier.clearAndSetSemantics { },
        fit = Fit.FIT_WIDTH,
        configure = { instance ->
            if (variant.isShort) {
                instance.getEnumProperty("variant").value = variant.raw
                instance.getBooleanProperty("perfect").value = perfect
            }
            accent?.let { instance.getColorProperty("accent").value = it.toInt() }
        },
        onReady = { _, _ -> onStart() },
    )
}

/**
 * iOS `MilestoneNumber`: the words learned, counting up behind Syllie: one step per small firework of `CelebrateCount`,
 * the milestone itself with the big one. Read with its title.
 */
@Composable
private fun MilestoneNumber(count: Int, size: Dp, clockStarted: Boolean, modifier: Modifier) {
    val motion = LocalMotion.current
    val density = LocalDensity.current
    val locale = LocalConfiguration.current.locales[0]
    val format = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    var step by remember { mutableIntStateOf(0) }
    val swell = remember { Animatable(1f) }
    val milestone = remember(count) { WordMilestone(count) }
    val shown = if (motion.reduceMotion || step == FIREWORKS.size) count else milestone.counted(step, FIREWORKS.size - 1)
    val measurer = rememberTextMeasurer()
    // Keeps five digits clear of the fireworks on either side.
    val width = size * 3
    val style = remember(count, size, density) {
        val full = Typography.display.copy(
            fontSize = with(density) { size.toSp() }, lineHeight = with(density) { size.toSp() },
            letterSpacing = Typography.displayTracking.sp, fontFeatureSettings = "tnum",
        )
        val natural = measurer.measure(format.format(count), full, softWrap = false, maxLines = 1).size.width
        val fit = minOf(1f, with(density) { width.toPx() } / natural)
        full.copy(fontSize = full.fontSize * fit)
    }
    LaunchedEffect(clockStarted) {
        if (!clockStarted || motion.reduceMotion) return@LaunchedEffect
        val start = SystemClock.uptimeMillis()
        FIREWORKS.forEachIndexed { index, frame ->
            delay(maxOf(0L, start + frame * 1000L / 60 - SystemClock.uptimeMillis()))
            step = index + 1
        }
        swell.animateTo(MotionTokens.milestoneNumberScale, MotionTokens.milestoneNumberSwell.spec())
        swell.animateTo(1f, MotionTokens.entrance.spec())
    }
    Box(modifier.size(width, size).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Text(
            format.format(shown), style = style, color = SyllColors.ink, softWrap = false, maxLines = 1,
            // Unbounded: the comma hangs below the box the design gives the number.
            modifier = Modifier.wrapContentSize(unbounded = true).graphicsLayer {
                scaleX = swell.value
                scaleY = swell.value
            },
        )
    }
}

/** Timeline frames (60 fps) of `CelebrateCount`'s 14 small fireworks and the big one. */
private val FIREWORKS = listOf(4, 12, 20, 28, 36, 44, 52, 60, 68, 76, 84, 92, 100, 108, 126)

/** iOS `MilestoneTierBadge`: the Tier's badge spinning out of the burst of `CelebrateUnlock`, then floating above Syllie. Named by the title. */
@Composable
private fun MilestoneTierBadge(tier: CelebrationMilestone.Tier, clockStarted: Boolean, modifier: Modifier) {
    val motion = LocalMotion.current
    val out = remember { Animatable(if (motion.reduceMotion) 1f else 0f) }
    val float = remember { Animatable(0f) }
    LaunchedEffect(clockStarted) {
        if (!clockStarted || motion.reduceMotion) return@LaunchedEffect
        delay(UNLOCK_BURST_MILLIS)
        launch { out.animateTo(1f, MotionTokens.milestoneBadge.spec()) }
        delay((MotionTokens.milestoneBadgeSettle * 1000).toLong())
        while (true) {
            float.animateTo(1f, MotionTokens.milestoneBadgeFloat.spec())
            float.animateTo(0f, MotionTokens.milestoneBadgeFloat.spec())
        }
    }
    Image(
        painterResource(Illustration.tierBadge(tier.level, tier.key).drawable), null,
        modifier.clearAndSetSemantics { }.graphicsLayer {
            val t = out.value
            rotationY = -360 * (1 - t)
            cameraDistance = 12 * density
            scaleX = 0.01f + 0.99f * t
            scaleY = 0.01f + 0.99f * t
            alpha = t.coerceIn(0f, 1f)
            translationY = -MotionTokens.milestoneBadgeRise.dp.toPx() * float.value
        },
    )
}

/** Timeline frame 103, the burst. */
private const val UNLOCK_BURST_MILLIS = 103L * 1000 / 60

/** iOS `CelebrationBadge`: the reduced-motion stand-in for Syllie, a Sun check that settles in. */
@Composable
internal fun CelebrationBadge() {
    val motion = LocalMotion.current
    val scale = remember { Animatable(if (motion.reduceMotion) 1f else 0.6f) }
    LaunchedEffect(Unit) { if (!motion.reduceMotion) scale.animateTo(1f, MotionTokens.entrance.spec()) }
    Box(Modifier.size(96.dp + Spacing.buttonDepth).graphicsLayer { scaleX = scale.value; scaleY = scale.value }.clearAndSetSemantics { }) {
        Box(Modifier.size(96.dp).offset(y = Spacing.buttonDepth).background(SyllColors.rewardDepth, CircleShape))
        Box(Modifier.size(96.dp).background(SyllColors.reward, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Check, null, tint = SyllColors.ink, modifier = Modifier.size(44.dp))
        }
    }
}

/** iOS `LPPill`: "+45 LP" on Sun 50. */
@Composable
private fun LPPill(lp: Int, modifier: Modifier) {
    Row(
        modifier.height(Spacing.minTouchTarget).background(SyllColors.sun50, CircleShape).padding(horizontal = Spacing.m),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Bolt, null, tint = SyllColors.reward)
        Text(
            "+$lp LP",
            style = Typography.screenTitle.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = Typography.tightTracking.sp, fontFeatureSettings = "tnum"),
            color = SyllColors.sun800,
        )
    }
}

/** iOS `PopIn`: the copy pops in from slightly below, one line after the other, on the `entrance` spring. */
private fun Modifier.popIn(shown: Boolean, delaySeconds: Double): Modifier = composed {
    val motion = LocalMotion.current
    val progress = remember { Animatable(0f) }
    LaunchedEffect(shown) {
        if (!shown) return@LaunchedEffect
        if (motion.reduceMotion) {
            progress.animateTo(1f, MotionTokens.reducedCrossfade.spec())
            return@LaunchedEffect
        }
        delay((delaySeconds * 1000).toLong())
        progress.animateTo(1f, MotionTokens.entrance.spec())
    }
    graphicsLayer {
        val t = progress.value
        alpha = t.coerceIn(0f, 1f)
        if (!motion.reduceMotion) {
            val scale = 0.85f + 0.15f * t
            scaleX = scale
            scaleY = scale
            translationY = (1 - t) * MotionTokens.enterOffset.dp.toPx()
        }
    }
}
