package com.syll.features.dailychallenge

import android.annotation.SuppressLint
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syll.R
import com.syll.app.LocalAppScope
import com.syll.app.LocalDailyChallengeStore
import com.syll.designsystem.components.ActionButtonKind
import com.syll.designsystem.components.ActionContext
import com.syll.designsystem.components.AudioPlayButton
import com.syll.designsystem.components.CardDivider
import com.syll.designsystem.components.ChoiceTileButton
import com.syll.designsystem.components.ConfirmSheet
import com.syll.designsystem.components.ConfirmSheetStyle
import com.syll.designsystem.components.Eyebrow
import com.syll.designsystem.components.LocalActionContext
import com.syll.designsystem.components.PinnedActionBar
import com.syll.designsystem.components.PrimaryButton
import com.syll.designsystem.components.ProgressTrack
import com.syll.designsystem.components.SecondaryButton
import com.syll.designsystem.components.SyllieMood
import com.syll.designsystem.components.TextLink
import com.syll.designsystem.components.WordTileState
import com.syll.designsystem.components.cardSurface
import com.syll.designsystem.components.pressScaleClickable
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.tokens.Radii
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.dailychallenge.DailyChallengeRun
import com.syll.domain.dailychallenge.DailyChallengeRun.Phase
import com.syll.domain.dailychallenge.DailyChallengeSet
import com.syll.features.challenge.CloseRunButton
import com.syll.features.challenge.ConfettiBurst
import com.syll.features.challenge.MatchMadnessTile
import com.syll.features.challenge.rememberAssistiveTechEnabled
import com.syll.features.customwords.highlightedSentence
import com.syll.features.practice.ExerciseHeading
import com.syll.features.practice.FlyingLetter
import com.syll.features.practice.LetterBox
import com.syll.features.practice.LetterBoxMetrics
import com.syll.features.practice.LetterFlyer
import com.syll.features.practice.LetterFrameId
import com.syll.features.practice.LetterKeyboard
import com.syll.features.practice.LetterTone
import com.syll.features.practice.SyllieReactionView
import com.syll.features.practice.TileFrames
import com.syll.features.practice.shake
import com.syll.features.words.localizedPartOfSpeech
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * iOS `DailyChallengePlayView`: one run. The header stays, the questions change below it; the wager takes over the
 * whole screen. After a first try runs out of hearts its last answer stays here, under the replay sheet.
 */
@Composable
fun DailyChallengePlayView(modifier: Modifier = Modifier) {
    val store = LocalDailyChallengeStore.current
    val motion = LocalMotion.current
    val run = store.run ?: store.frozenRun ?: return
    var confirmsLeave by remember { mutableStateOf(false) }

    BackHandler { confirmsLeave = true }
    Announce(run.phase)

    CompositionLocalProvider(LocalActionContext provides ActionContext.PRACTICE) {
        Crossfade(run.phase == Phase.WagerOffer, modifier.fillMaxSize(), animationSpec = motion.animation(MotionTokens.transition), label = "wager") { isOffer ->
            if (isOffer) {
                WagerOfferView(letterCount = run.content.wager?.word?.length ?: 0)
            } else {
                Play(run, onLeave = { confirmsLeave = true })
            }
        }
    }

    if (confirmsLeave) {
        ConfirmSheet(
            style = ConfirmSheetStyle.LeavePractice,
            title = stringResource(R.string.leave_for_now),
            message = stringResource(R.string.you_can_pick_up_where_you_left_off),
            cancelTitle = stringResource(R.string.keep_playing),
            confirmTitle = stringResource(R.string.exit),
            onDismiss = { confirmsLeave = false },
            onConfirm = {
                confirmsLeave = false
                store.leave()
            },
        )
    }
    if (store.offersReplay) ReplayOfferSheet()
}

/** iOS `announce(_:)`: TalkBack hears the result as it shows. */
@Composable
private fun Announce(phase: Phase) {
    val view = LocalView.current
    val isAssisted = rememberAssistiveTechEnabled()
    val correct = stringResource(R.string.correct)
    val notQuite = stringResource(R.string.not_quite)
    LaunchedEffect(phase) {
        if (!isAssisted) return@LaunchedEffect
        val text = when (phase) {
            is Phase.Answered -> if (phase.correct) correct else notQuite
            is Phase.WagerAnswered -> if (phase.correct) correct else notQuite
            else -> null
        }
        text?.let(view::announceForAccessibility)
    }
}

@SuppressLint("UnusedContentLambdaTargetStateParameter")
@Composable
private fun Play(run: DailyChallengeRun, onLeave: () -> Unit) {
    val store = LocalDailyChallengeStore.current
    val motion = LocalMotion.current
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            // ✕ at the top end, as on every Android flow header.
            Row(
                Modifier.fillMaxWidth().padding(start = Spacing.practiceGutter, end = Spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProgressTrack(run.progress.toFloat(), Modifier.weight(1f).clearAndSetSemantics { })
                if (run.isWager) WagerStake(run.phase) else HeartRow(run.hearts, run.rules.hearts)
                CloseRunButton(stringResource(R.string.exit_challenge), onLeave)
            }

            AnimatedContent(
                targetState = stageId(run),
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = Spacing.practiceGutter).padding(top = Spacing.m),
                transitionSpec = { motion.stepTransition(isMovingBack = false) },
                label = "stage",
            ) { _ ->
                // The run at the moment this stage is drawn; an outgoing stage keeps the content it showed.
                val current = store.run ?: store.frozenRun ?: run
                Stage(current)
            }

            if (run.phase == Phase.WagerSpelling) {
                // There from the start, and always usable: showing it only after a change would hint that something is wrong,
                // and the keyboard stays on screen, so nothing has to be closed first.
                PinnedActionBar(gutter = Spacing.practiceGutter) {
                    PrimaryButton(stringResource(R.string.this_word_is_right), onClick = { store.confirmWagerWord() }, enabled = run.canConfirmWagerWord)
                }
            } else {
                AnswerLabel(run, Modifier.navigationBarsPadding().padding(bottom = Spacing.m))
            }
        }
        if (run.phase == Phase.WagerAnswered(correct = true)) ConfettiBurst()
    }
}

/** Changes exactly when new content should slide in. */
private fun stageId(run: DailyChallengeRun): String = when {
    run.isWager -> "wager"
    run.phase == Phase.Intro -> "intro-${run.segmentIndex}"
    else -> "${run.segmentIndex}-${run.questionIndex}"
}

@Composable
private fun Stage(run: DailyChallengeRun) {
    val store = LocalDailyChallengeStore.current
    val wager = run.content.wager
    val question = run.question
    when {
        run.isWager && wager != null -> WagerStage(run, wager)
        run.phase == Phase.Intro -> SegmentIntro(run.segment) { store.skipIntro() }
        question is DailyChallengeRun.Question.Stress -> StressStage(
            item = question.item,
            isAnswered = run.phase != Phase.Question,
            isHeardFirst = run.isHeardFirst,
            isCorrect = run.phase == Phase.Answered(true),
        )
        question is DailyChallengeRun.Question.Spelling -> SpellingStage(run, question.item)
        run.phase != Phase.Finished -> MatchStage(run)
    }
}

/**
 * iOS `ReplayOfferSheet`: offered at once when the first try runs out of hearts, over its last answer (flow 10.8a). No
 * countdown and no pressure: "Later" (or a swipe) leads to the results, which keep the same offer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReplayOfferSheet() {
    val store = LocalDailyChallengeStore.current
    val appScope = LocalAppScope.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = { store.declineReplay() },
        sheetState = sheetState,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = Radii.sheet, topEnd = Radii.sheet),
        containerColor = SyllColors.canvas,
    ) {
        CompositionLocalProvider(LocalActionContext provides ActionContext.PRACTICE) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = Spacing.screenGutter)
                    .padding(bottom = Spacing.m),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SyllieReactionView(SyllieMood.OOPS_SQUISH, Modifier.size(120.dp).clearAndSetSemantics { })
                Text(
                    stringResource(R.string.too_bad_you_re_out_of_hearts),
                    style = Typography.screenTitle.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = Typography.tightTracking.sp),
                    color = SyllColors.ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = Spacing.xs).semantics { heading() },
                )
                ReplayRoundText(store.replaySegment, Modifier.padding(top = Spacing.xs))
                Column(Modifier.padding(top = Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    ReplayButton()
                    SecondaryButton(stringResource(R.string.later), onClick = {
                        scope.launch { sheetState.hide() }.invokeOnCompletion { store.declineReplay() }
                    })
                }
            }
        }
    }
    // The Lab's sample ad, presented from here, over the sheet.
    if (store.isShowingAd) SampleAdView { appScope.launch { store.closeAd() } }
}

// Frame

@Composable
private fun HeartRow(hearts: Int, total: Int) {
    val label = stringResource(R.string.hearts)
    val value = stringResource(R.string.x_of_x, hearts, total)
    Row(
        horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
        modifier = Modifier.clearAndSetSemantics {
            contentDescription = label
            stateDescription = value
        },
    ) {
        repeat(total) { index -> HeartIcon(isLost = index >= hearts) }
    }
}

/** iOS `HeartIcon`: a lost heart splits down the middle and both halves drop away from its outline. */
@Composable
private fun HeartIcon(isLost: Boolean) {
    val motion = LocalMotion.current
    val progress by animateFloatAsState(if (isLost) 1f else 0f, motion.animation(MotionTokens.heartBreak), label = "heart")
    val falls = !motion.reduceMotion
    val density = LocalDensity.current
    // Left and right are the heart's own halves, never mirrored.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.FavoriteBorder, null, tint = SyllColors.ink300, modifier = Modifier.size(22.dp).alpha(if (isLost) progress else 0f))
            for (leading in listOf(true, false)) {
                Icon(
                    Icons.Filled.Favorite,
                    null,
                    tint = SyllColors.error,
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer {
                            val p = if (falls) progress else 0f
                            val sign = if (leading) -1f else 1f
                            rotationZ = 35f * sign * p
                            translationX = with(density) { 8.dp.toPx() } * sign * p
                            translationY = with(density) { 24.dp.toPx() } * p
                            alpha = 1f - progress
                            // The halves overlap a little at the middle, so a whole heart reads as one piece.
                            clip = true
                            shape = HalfShape(leading)
                        },
                )
            }
        }
    }
}

/** One half of the heart, reaching 4% past the middle. */
private class HalfShape(private val leading: Boolean) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: LayoutDirection,
        density: androidx.compose.ui.unit.Density,
    ): androidx.compose.ui.graphics.Outline {
        val width = size.width * (0.5f + 0.04f)
        val left = if (leading) 0f else size.width - width
        return androidx.compose.ui.graphics.Outline.Rectangle(androidx.compose.ui.geometry.Rect(left, 0f, left + width, size.height))
    }
}

/** iOS `WagerStake`: what the last question is played for, in the hearts' place: they no longer count. */
@Composable
private fun WagerStake(phase: Phase) {
    val motion = LocalMotion.current
    val count = if (phase is Phase.WagerAnswered) (if (phase.correct) 2 else 0) else 1
    val scale by animateFloatAsState(if (count == 2 && !motion.reduceMotion) 1.08f else 1f, motion.animation(MotionTokens.entrance), label = "stake")
    PuzzlePiecesPill(
        text = pluralStringResource(R.plurals.x_pieces, count, count),
        modifier = Modifier.alpha(if (count == 0) 0.5f else 1f).graphicsLayer { scaleX = scale; scaleY = scale },
    )
}

@Composable
private fun SegmentIntro(segment: DailyChallengeSet.Segment, onSkip: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onSkip),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.m, Alignment.CenterVertically),
    ) {
        Icon(segment.icon, contentDescription = null, tint = SyllColors.interactive, modifier = Modifier.size(52.dp))
        Text(
            segment.title(),
            style = Typography.display,
            color = SyllColors.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(segment.instruction(), style = Typography.body, color = SyllColors.bodyInk, textAlign = TextAlign.Center)
    }
}

/** iOS `AnswerLabel`: names the result under the question. Nothing to tap: the next question comes by itself. */
@Composable
private fun AnswerLabel(run: DailyChallengeRun, modifier: Modifier = Modifier) {
    val motion = LocalMotion.current
    // A finished match board shows its own result.
    val correct: Boolean? = when {
        run.question == null && !run.isWager -> null
        run.phase is Phase.Answered -> (run.phase as Phase.Answered).correct
        run.phase is Phase.WagerAnswered -> (run.phase as Phase.WagerAnswered).correct
        else -> null
    }
    val title = when {
        run.phase == Phase.WagerAnswered(true) -> stringResource(R.string.you_get_to_place_2_pieces)
        correct == true -> stringResource(R.string.correct_2)
        else -> stringResource(R.string.not_quite)
    }
    Box(modifier.fillMaxWidth().heightIn(min = Spacing.buttonHeight).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = correct != null,
            enter = fadeIn(motion.animation(MotionTokens.snap)) + scaleIn(motion.animation(MotionTokens.snap), initialScale = 0.8f),
            exit = fadeOut(motion.animation(MotionTokens.snap)),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                val isRight = correct == true
                Icon(
                    if (isRight) Icons.Filled.CheckCircle else Icons.Filled.Cancel,
                    null,
                    tint = if (isRight) SyllColors.successInk else SyllColors.errorInk,
                    modifier = Modifier.size(22.dp),
                )
                Text(title, style = Typography.feedbackTitle, color = if (isRight) SyllColors.successInk else SyllColors.errorInk)
            }
        }
    }
}

// Match

private data class Leaving(val pair: Int, val partnerSlot: Int, val isMerging: Boolean = false)

private const val WRONG_FLASH_MS = 300L

/** iOS `MatchStage`: a word column and a meaning column; a matched pair flies together and new tiles fade into its slots. */
@Composable
private fun MatchStage(run: DailyChallengeRun) {
    val store = LocalDailyChallengeStore.current
    val motion = LocalMotion.current
    val scope = rememberCoroutineScope()
    var selectedWord by remember { mutableStateOf<Int?>(null) }
    var selectedMeaning by remember { mutableStateOf<Int?>(null) }
    var wrong by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val wordShakes = remember { mutableStateMapOf<Int, Int>() }
    val meaningShakes = remember { mutableStateMapOf<Int, Int>() }
    /** Matched tiles still in their slots, keyed by slot, until they have flown together. */
    val leavingWords = remember { mutableStateMapOf<Int, Leaving>() }
    val leavingMeanings = remember { mutableStateMapOf<Int, Leaving>() }
    /** Slot centres on the board, to fly a pair to the point between them. */
    val centers = remember { mutableStateMapOf<Pair<Boolean, Int>, Offset>() }
    var tileHeightPx by remember { mutableIntStateOf(0) }
    /** The tiles of the first board are there from the start; later ones fade in. */
    val initialPairs = remember { (run.wordSlots + run.meaningSlots).filterNotNull().toSet() }
    val density = LocalDensity.current

    fun flyTogether(pair: Int, word: Int, meaning: Int) {
        leavingWords[word] = Leaving(pair, meaning)
        leavingMeanings[meaning] = Leaving(pair, word)
        scope.launch {
            delay((MotionTokens.matchCorrectHold * 1000).toLong())
            leavingWords[word]?.let { leavingWords[word] = it.copy(isMerging = true) }
            leavingMeanings[meaning]?.let { leavingMeanings[meaning] = it.copy(isMerging = true) }
            delay((MotionTokens.matchMergeDuration * 1000).toLong())
            leavingWords.remove(word)
            leavingMeanings.remove(meaning)
        }
    }

    fun tap(isWord: Boolean, slot: Int) {
        if (run.phase != Phase.Question || wrong != null) return
        if (isWord) selectedWord = if (selectedWord == slot) null else slot
        else selectedMeaning = if (selectedMeaning == slot) null else slot
        val word = selectedWord
        val meaning = selectedMeaning
        if (word == null || meaning == null) {
            store.picked()
            return
        }
        val pair = run.wordSlots[word]
        val correct = store.match(word, meaning) ?: return
        selectedWord = null
        selectedMeaning = null
        if (correct && pair != null) {
            flyTogether(pair, word, meaning)
        } else {
            wrong = word to meaning
            wordShakes[word] = (wordShakes[word] ?: 0) + 1
            meaningShakes[meaning] = (meaningShakes[meaning] ?: 0) + 1
            scope.launch {
                delay(WRONG_FLASH_MS)
                wrong = null
            }
        }
    }

    @Composable
    fun column(isWord: Boolean, modifier: Modifier) {
        val slots = if (isWord) run.wordSlots else run.meaningSlots
        val leaving = if (isWord) leavingWords else leavingMeanings
        Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            slots.indices.forEach { slot ->
                val leavingTile = leaving[slot]
                val pair = leavingTile?.pair ?: slots[slot]
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = with(density) { tileHeightPx.toDp() }.coerceAtLeast(Spacing.matchTileMinHeight) + Spacing.tileDepth)
                        .onGloballyPositioned { centers[isWord to slot] = it.boundsInParentCenter() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (pair != null) {
                        key(pair) {
                            val fade = remember { Animatable(if (pair in initialPairs || motion.reduceMotion) 1f else 0f) }
                            LaunchedEffect(Unit) { fade.animateTo(1f, MotionTokens.matchFadeIn.spec()) }
                            val merging = leavingTile?.isMerging == true
                            val mergeProgress by animateFloatAsState(
                                if (merging) 1f else 0f, motion.animation(MotionTokens.matchMerge), label = "merge",
                            )
                            val partner = leavingTile?.partnerSlot
                            val own = centers[isWord to slot]
                            val other = partner?.let { centers[!isWord to it] }
                            val content = run.content.pairs[pair]
                            MatchMadnessTile(
                                text = if (isWord) content.word else content.meaning,
                                isWord = isWord,
                                isSelected = (if (isWord) selectedWord else selectedMeaning) == slot,
                                isWrong = (if (isWord) wrong?.first else wrong?.second) == slot,
                                shakes = (if (isWord) wordShakes else meaningShakes)[slot] ?: 0,
                                onClick = { tap(isWord, slot) },
                                isCorrect = leavingTile != null,
                                minHeight = with(density) { tileHeightPx.toDp() }.coerceAtLeast(Spacing.matchTileMinHeight),
                                modifier = Modifier
                                    .onSizeChanged { size ->
                                        val face = size.height - with(density) { Spacing.tileDepth.roundToPx() }
                                        if (face > tileHeightPx) tileHeightPx = face
                                    }
                                    .graphicsLayer {
                                        alpha = fade.value * (1f - mergeProgress)
                                        if (!motion.reduceMotion && own != null && other != null) {
                                            // To the point halfway between the two tiles.
                                            translationX = (other.x - own.x) / 2 * mergeProgress
                                            translationY = (other.y - own.y) / 2 * mergeProgress
                                            val scale = 1f - 0.4f * mergeProgress
                                            scaleX = scale
                                            scaleY = scale
                                        }
                                    },
                            )
                        }
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        ExerciseHeading(stringResource(R.string.match_the_pairs))
        Box(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.gridGutter)) {
                column(isWord = true, Modifier.weight(1f))
                column(isWord = false, Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(Spacing.m))
    }
}

/** The centre of a slot in the board's coordinates (both columns share the board as their grandparent). */
private fun androidx.compose.ui.layout.LayoutCoordinates.boundsInParentCenter(): Offset {
    val column = parentLayoutCoordinates
    val origin = column?.boundsInParent()?.topLeft ?: Offset.Zero
    return origin + boundsInParent().center
}

// Stress

/** Both prompts are this tall, so the syllables sit in the same place in every question. */
private val PROMPT_HEIGHT = 136.dp

/** iOS `StressStage`: tap the stressed syllable of a word heard (or, in the wager, shown). */
@Composable
private fun StressStage(
    item: DailyChallengeSet.StressItem,
    isAnswered: Boolean,
    isHeardFirst: Boolean,
    isCorrect: Boolean,
    /** The wager's hint at the meaning, shown in place of `item.meaning`. */
    context: DailyChallengeSet.Context? = null,
) {
    val store = LocalDailyChallengeStore.current
    val motion = LocalMotion.current
    var chosen by remember(item) { mutableStateOf<Int?>(null) }
    val swell = remember { Animatable(1f) }

    // The synthesizer reports no syllable times, so the moment is estimated from the syllable's place in the word.
    LaunchedEffect(store.stressCueCount) {
        if (!isAnswered || motion.reduceMotion) return@LaunchedEffect
        val isSilent = isHeardFirst && isCorrect
        val wait = if (isSilent) 0.0 else MotionTokens.spokenWord * item.stressedIndex / item.syllables.size
        try {
            delay((wait * 1000).toLong())
            swell.animateTo(MotionTokens.stressSwellScale, MotionTokens.stressSwell.spec())
            delay((MotionTokens.stressSwellHold * 1000).toLong())
        } finally {
            swell.animateTo(1f, MotionTokens.stressSwell.spec())
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = Spacing.xs),
        verticalArrangement = Arrangement.spacedBy(Spacing.l),
    ) {
        // No subtitle: the word plays by itself and the large speaker says the rest.
        ExerciseHeading(stringResource(R.string.tap_the_stressed_syllable))

        // Several learned meanings may stress differently, so the question names the one it asks about.
        if (context != null) {
            Text(
                highlightedSentence(context.text, context.locator),
                style = Typography.secondary,
                color = SyllColors.ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        } else if (item.meaning != null) {
            StressMeaningCue(item.partOfSpeech, item.meaning!!)
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Box(Modifier.fillMaxWidth().height(PROMPT_HEIGHT), contentAlignment = Alignment.Center) {
                if (isHeardFirst) {
                    Box(Modifier.then(if (isAnswered) Modifier.clearAndSetSemantics { } else Modifier)) {
                        AudioPlayButton(isSpeaking = store.isSpeaking(item.word), isAvailable = store.canSpeak, isLarge = true, onClick = {
                            if (!isAnswered) store.hear(item.word)
                        })
                    }
                } else {
                    Text(
                        item.word,
                        style = Typography.challengeTerm.copy(letterSpacing = Typography.displayTracking.sp),
                        color = SyllColors.ink,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Visible,
                    )
                }
            }
            // Keeps its line: it marks the stress, so it shows only with the answer.
            val ipaAlpha by animateFloatAsState(if (isAnswered) 1f else 0f, motion.animation(MotionTokens.snap), label = "ipa")
            Text(
                item.ipa,
                style = Typography.ipaHero,
                color = SyllColors.mutedInk,
                modifier = Modifier.alpha(ipaAlpha).then(if (isAnswered) Modifier else Modifier.clearAndSetSemantics { }),
            )
        }

        // Syllables read left to right in every language.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                item.syllables.forEachIndexed { index, syllable ->
                    val state = when {
                        !isAnswered -> WordTileState.IDLE
                        index == item.stressedIndex -> WordTileState.CORRECT
                        index == chosen -> WordTileState.INCORRECT
                        else -> WordTileState.IDLE
                    }
                    val isMissed = isAnswered && index == chosen && index != item.stressedIndex
                    ChoiceTileButton(
                        text = syllable,
                        state = state,
                        onClick = {
                            if (isAnswered) return@ChoiceTileButton
                            chosen = index
                            store.answerStress(index)
                        },
                        minHeight = Spacing.matchTileMinHeight,
                        style = Typography.tileLarge,
                        modifier = Modifier
                            .weight(1f)
                            .shake(if (isMissed) 1 else 0)
                            .graphicsLayer {
                                val scale = if (index == item.stressedIndex) swell.value else 1f
                                scaleX = scale
                                scaleY = scale
                            },
                    )
                }
            }
        }
    }
}

/** "NOUN  tác động": the meaning a stress question asks about. */
@Composable
private fun StressMeaningCue(partOfSpeech: String?, meaning: String) {
    Column(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
    ) {
        if (partOfSpeech != null) Eyebrow(localizedPartOfSpeech(partOfSpeech).uppercase())
        Text(meaning, style = Typography.secondary, color = SyllColors.ink, textAlign = TextAlign.Center)
    }
}

// Spelling

/** The surgery task's letters and flight, with three answer tiles in place of its keyboard so a fix is one tap. */
@Composable
private fun SpellingStage(run: DailyChallengeRun, item: DailyChallengeSet.SpellingItem) {
    val store = LocalDailyChallengeStore.current
    val motion = LocalMotion.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var tapped by remember(item) { mutableStateOf<Int?>(null) }
    var pickedFix by remember(item) { mutableStateOf<String?>(null) }
    val frames = remember { TileFrames<LetterFrameId>() }
    val flyers = remember { mutableStateListOf<LetterFlyer>() }
    /** The right letter has landed (or the extra one is gone): the word now reads correctly. */
    var isRepaired by remember(item) { mutableStateOf(false) }
    val isAnswered = run.phase != Phase.Question
    val letters = item.letters

    /** Throws the wrong letter away and flies the right one in from its tile, as in the surgery task. */
    LaunchedEffect(isAnswered) {
        if (!isAnswered) return@LaunchedEffect
        val box = frames[LetterFrameId.Letter(item.wrongIndex)]
        if (motion.reduceMotion || box == null) {
            isRepaired = true
            return@LaunchedEffect
        }
        flyers += LetterFlyer.thrown(letters[item.wrongIndex], box, density)
        val key = if (item.correctFix.isEmpty()) null else frames[LetterFrameId.Key(item.correctFix)]
        delay(LetterFlyer.INCOMING_DELAY_MS)
        if (key != null) {
            val incoming = LetterFlyer.incoming(item.correctFix, key, box, density)
            flyers += incoming
            delay(LetterFlyer.INCOMING_FLIGHT_MS)
            flyers.remove(incoming)
        }
        isRepaired = true
        scope.launch {
            delay(LetterFlyer.THROW_DURATION_MS)
            flyers.clear()
        }
    }

    Box(Modifier.fillMaxSize().onGloballyPositioned { frames.container = it }) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = Spacing.xs),
            verticalArrangement = Arrangement.spacedBy(Spacing.l),
        ) {
            ExerciseHeading(stringResource(if (run.foundLetter) R.string.pick_the_fix else R.string.tap_the_wrong_letter))
            MeaningCue(item.meaning)

            LetterRow(letters.size) { width ->
                letters.forEachIndexed { index, letter ->
                    val isFault = index == item.wrongIndex
                    val isWrongTap = isAnswered && !run.foundLetter && index == tapped
                    val isSelected = run.foundLetter && !isAnswered && isFault
                    // An extra letter leaves no gap: the word closes up.
                    if (!(isFault && isRepaired && item.correctFix.isEmpty())) {
                        val label = stringResource(R.string.letter_x_of_x_x, index + 1, letters.size, letter)
                        LetterBox(
                            text = if (isFault && isRepaired) item.correctFix else letter,
                            tone = when {
                                isWrongTap -> LetterTone.WRONG
                                isRepaired -> LetterTone.CORRECT
                                isSelected -> LetterTone.TINTED
                                else -> LetterTone.PLAIN
                            },
                            isSelected = isSelected,
                            isPlaceholder = isFault && isAnswered && !isRepaired,
                            modifier = Modifier
                                .width(width)
                                .onGloballyPositioned { frames.place(LetterFrameId.Letter(index), it) }
                                .shake(if (isWrongTap) 1 else 0)
                                .pressScaleClickable(enabled = !isAnswered && !run.foundLetter) {
                                    tapped = index
                                    store.tapLetter(index)
                                }
                                .semantics(mergeDescendants = true) {
                                    contentDescription = label
                                    selected = isSelected
                                },
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = run.foundLetter,
                enter = if (motion.reduceMotion) fadeIn(motion.animation(MotionTokens.snap)) else slideInVertically(MotionTokens.snap.spec()) { it } + fadeIn(MotionTokens.snap.spec()),
                exit = fadeOut(motion.animation(MotionTokens.snap)),
            ) {
                FixRow(item.fixes) { fix, tileModifier ->
                    val isRight = isAnswered && fix == item.correctFix
                    val isWrong = isAnswered && fix == pickedFix && !isRight
                    FixTile(
                        fix = fix,
                        state = if (isRight) WordTileState.CORRECT else if (isWrong) WordTileState.INCORRECT else WordTileState.IDLE,
                        enabled = !isAnswered,
                        modifier = tileModifier.onGloballyPositioned { frames.place(LetterFrameId.Key(fix), it) },
                    ) {
                        pickedFix = fix
                        store.pickFix(fix)
                    }
                }
            }
        }
        // The flying letters, above the boxes and the tiles.
        Box(Modifier.matchParentSize()) {
            flyers.forEach { flyer -> key(flyer.id) { FlyingLetter(flyer) } }
        }
    }
}

/** iOS `MeaningCueText`: a meaning shown in place of the word, styled like a meaning prompt. */
@Composable
private fun MeaningCue(text: String) {
    Box(Modifier.fillMaxWidth().defaultMinSize(minHeight = 96.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = Typography.stat.copy(letterSpacing = Typography.displayTracking.sp),
            color = SyllColors.ink,
            textAlign = TextAlign.Center,
        )
    }
}

/** The word's boxes on one line, left to right in every language: 38 dp at most, narrower for a long word. */
@Composable
private fun LetterRow(count: Int, content: @Composable (Dp) -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = if (count == 0) LetterBoxMetrics.width else minOf(LetterBoxMetrics.width, (maxWidth - LetterBoxMetrics.gap * (count - 1)) / count)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(LetterBoxMetrics.gap, Alignment.CenterHorizontally)) {
                content(width)
            }
        }
    }
}

/**
 * iOS `FixChoices`: the ways to repair a letter, in one row of tiles of one width: the letters under "Replace with", then
 * "Or" over the ⌫ key (icon only, a grey function key), so "Remove" never reads as a letter to put in. One tap each.
 */
@Composable
private fun FixRow(fixes: List<String>, tile: @Composable (String, Modifier) -> Unit) {
    val swaps = fixes.filter { it.isNotEmpty() }
    val removes = fixes.filter { it.isEmpty() }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val groupGap = if (removes.isEmpty()) 0.dp else Spacing.m
        val tiles = swaps.size + removes.size
        val gaps = Spacing.xs * (maxOf(swaps.size - 1, 0) + maxOf(removes.size - 1, 0))
        val tileWidth = if (tiles == 0) 0.dp else (maxWidth - groupGap - gaps) / tiles
        Row(horizontalArrangement = Arrangement.spacedBy(groupGap)) {
            FixGroup(stringResource(R.string.replace_with), swaps, tileWidth, tile)
            if (removes.isNotEmpty()) FixGroup(stringResource(R.string.or_2), removes, tileWidth, tile)
        }
    }
}

@Composable
private fun FixGroup(title: String, fixes: List<String>, tileWidth: Dp, tile: @Composable (String, Modifier) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Eyebrow(title)
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            fixes.forEach { tile(it, Modifier.width(tileWidth)) }
        }
    }
}

/**
 * iOS `FixTile`: one way to repair the letter: another letter, or "Remove": the ⌫ alone on a grey function key, named
 * "Remove" for TalkBack. An answer tile, not a keyboard key: one tap settles the question.
 */
@Composable
private fun FixTile(fix: String, state: WordTileState, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val label = if (fix.isEmpty()) stringResource(R.string.remove) else fix
    ChoiceTileButton(
        text = label,
        state = state,
        onClick = { if (enabled) onClick() },
        minHeight = Spacing.tileMinHeight,
        style = Typography.tileLarge,
        icon = if (fix.isEmpty()) Icons.AutoMirrored.Outlined.Backspace else null,
        isFunctionKey = fix.isEmpty(),
        modifier = modifier.shake(if (state == WordTileState.INCORRECT) 1 else 0),
    )
}

// Wager

/**
 * iOS `WagerOfferView`: the piece just earned, and the two ways on. What the question asks is known before deciding;
 * the word and how many letters are wrong are not.
 */
@Composable
private fun WagerOfferView(letterCount: Int) {
    val store = LocalDailyChallengeStore.current
    val motion = LocalMotion.current
    val beat = if (motion.reduceMotion) {
        1f
    } else {
        val transition = rememberInfiniteTransition(label = "beat")
        val value by transition.animateFloat(
            1f, 1.06f,
            infiniteRepeatable(tween((MotionTokens.wagerPulse * 500).toInt()), RepeatMode.Reverse),
            label = "beat",
        )
        value
    }
    Column(Modifier.fillMaxSize().background(SyllColors.rewardSurface).statusBarsPadding()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screenGutter, vertical = Spacing.l),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.l, Alignment.CenterVertically),
        ) {
            Box(Modifier.size(176.dp).background(SyllColors.sun100, CircleShape), contentAlignment = Alignment.Center) {
                PuzzlePieceIcon(width = 112.dp, modifier = Modifier.graphicsLayer { scaleX = beat; scaleY = beat })
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    stringResource(R.string.you_have_1_puzzle_piece),
                    style = Typography.screenTitle.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = Typography.tightTracking.sp),
                    color = SyllColors.ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Text(stringResource(R.string.keep_it_or_try_for_two), style = Typography.ipaCard, color = SyllColors.bodyInk, textAlign = TextAlign.Center)
            }
            WagerTerms(letterCount)
        }
        PinnedActionBar(background = SyllColors.rewardSurface) {
            PrimaryButton(stringResource(R.string.play_on), onClick = { store.decideWager(true) }, kind = ActionButtonKind.PRACTICE)
            SecondaryButton(stringResource(R.string.stop_and_place_1_piece), onClick = { store.decideWager(false) })
        }
    }
}

@Composable
private fun WagerTerms(letterCount: Int) {
    Column(Modifier.fillMaxWidth().cardSurface().padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            TermsLabel(stringResource(R.string.last_question))
            Text(
                stringResource(R.string.one_long_word_of_x_letters_fix_the_spelling_then, letterCount),
                style = Typography.body,
                color = SyllColors.ink,
            )
        }
        CardDivider()
        WagerOutcome(stringResource(R.string.all_correct), stringResource(R.string.you_get_2_pieces), SyllColors.successInk, pieces = 2)
        WagerOutcome(stringResource(R.string.one_mistake), stringResource(R.string.you_lose_this_piece), SyllColors.destructiveInk, pieces = 0)
    }
}

@Composable
private fun TermsLabel(text: String) {
    Text(text, style = Typography.micro.copy(fontWeight = FontWeight.SemiBold), color = SyllColors.mutedInk)
}

@Composable
private fun WagerOutcome(condition: String, result: String, color: androidx.compose.ui.graphics.Color, pieces: Int) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            TermsLabel(condition)
            Text(result, style = Typography.emphasis, color = color)
        }
        Spacer(Modifier.width(Spacing.s))
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
            // A lost piece is shown greyed out.
            modifier = Modifier.alpha(if (pieces == 0) 0.3f else 1f).graphicsLayer {
                if (pieces == 0) {
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.colorMatrix(
                        androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) },
                    )
                }
            },
        ) {
            repeat(maxOf(pieces, 1)) { PuzzlePieceIcon(width = 30.dp) }
        }
    }
}

/** iOS `WagerStage`: the wagered word's two steps. No step counter: each has its own heading. */
@Composable
private fun WagerStage(run: DailyChallengeRun, wager: DailyChallengeSet.Wager) {
    val motion = LocalMotion.current
    /** Stays on step 2 once it has begun, so its answer is shown where it was given. */
    var isStress by remember { mutableStateOf(run.phase == Phase.WagerStress) }
    LaunchedEffect(run.phase) { if (run.phase == Phase.WagerStress) isStress = true }
    AnimatedContent(isStress, transitionSpec = { motion.stepTransition(isMovingBack = false) }, label = "wagerStep") { stress ->
        if (stress) {
            StressStage(
                item = wager.stress,
                isAnswered = run.phase != Phase.WagerStress,
                isHeardFirst = false,
                isCorrect = run.phase == Phase.WagerAnswered(true),
                context = wager.context,
            )
        } else {
            WagerSpellingStage(run, wager)
        }
    }
}

/**
 * iOS `WagerSpellingStage`: like [SpellingStage], but nothing is judged until the learner says the word is right: any
 * letter can be replaced or removed, a replaced letter stays neutral, and nothing tells how many letters are wrong. The
 * keyboard stays on screen until the word is judged (a wager usually needs several fixes); a removed letter leaves the
 * word, which closes up, and "Undo" takes the changes back one at a time.
 */
@Composable
private fun WagerSpellingStage(run: DailyChallengeRun, wager: DailyChallengeSet.Wager) {
    val store = LocalDailyChallengeStore.current
    val motion = LocalMotion.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    // The letter "Undo" just brought back, lit for a beat so the learner sees what returned.
    var restored by remember { mutableStateOf<Int?>(null) }
    val undoneText = stringResource(R.string.undone_letter_x_position_x)
    val isLost = run.phase == Phase.WagerAnswered(false)
    val isSpelled = run.phase == Phase.WagerSpelled
    val letters = wager.letters
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = Spacing.xs),
        verticalArrangement = Arrangement.spacedBy(Spacing.l),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            ExerciseHeading(stringResource(R.string.fix_the_spelling))
            Text(stringResource(R.string.tap_a_letter_to_replace_it), style = Typography.secondary, color = SyllColors.mutedInk)
        }

        LetterRow(letters.size) { width ->
            letters.indices.forEach { index ->
                val mine = run.wagerLetters[index]
                val right = wager.errors.firstOrNull { it.wrongIndex == index }?.correctFix ?: letters[index]
                val isWrong = isLost && mine != right
                // While answering: the learner's letters, replaced ones tinted. Once judged: the right word, with the
                // learner's mistakes in red.
                val text = if (isLost) right else mine
                // A removed letter leaves the word, which closes up and reads as it will be judged; "Undo" brings it back.
                if (text.isNotEmpty()) {
                    val isSelected = run.wagerPick == index || restored == index
                    val isEdited = run.wagerEdits[index] != null
                    val label = stringResource(R.string.letter_x_of_x_x, index + 1, letters.size, text)
                    LetterBox(
                        text = text,
                        tone = when {
                            isWrong -> LetterTone.WRONG
                            isSpelled -> LetterTone.CORRECT
                            !isLost && (isEdited || isSelected) -> LetterTone.TINTED
                            else -> LetterTone.PLAIN
                        },
                        isSelected = isSelected,
                        modifier = Modifier
                            .width(width)
                            .shake(if (isWrong) 1 else 0)
                            .pressScaleClickable(enabled = run.phase == Phase.WagerSpelling) { store.tapWagerLetter(index) }
                            .semantics(mergeDescendants = true) {
                                contentDescription = label
                                selected = isSelected
                            },
                    )
                }
            }
        }

        // The lesson's spelling keyboard (the surgery task's), the same for every letter, dimmed until a letter is picked.
        // Gone once the word is judged: nothing is left to fix, and a keyboard on screen would invite more.
        AnimatedVisibility(
            visible = run.phase == Phase.WagerSpelling,
            enter = fadeIn(motion.animation(MotionTokens.snap)),
            exit = if (motion.reduceMotion) fadeOut(motion.animation(MotionTokens.snap)) else slideOutVertically(MotionTokens.snap.spec()) { it } + fadeOut(MotionTokens.snap.spec()),
        ) {
            Column(
                Modifier.cardSurface().padding(horizontal = Spacing.xs, vertical = Spacing.s),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.xxs), verticalAlignment = Alignment.CenterVertically) {
                    Eyebrow(stringResource(R.string.replace_with), Modifier.weight(1f))
                    TextLink(
                        title = stringResource(R.string.undo),
                        onClick = {
                            val index = store.undoWagerEdit() ?: return@TextLink
                            val letter = store.run?.wagerLetters?.getOrNull(index).orEmpty()
                            view.announceForAccessibility(undoneText.format(letter, index + 1))
                            restored = index
                            scope.launch {
                                delay(RESTORED_HOLD_MS)
                                if (restored == index) restored = null
                            }
                        },
                        color = if (run.canUndoWagerEdit) SyllColors.link else SyllColors.ink300,
                        icon = Icons.AutoMirrored.Outlined.Undo,
                        enabled = run.canUndoWagerEdit,
                    )
                }
                LetterKeyboard(
                    enabled = run.wagerPick != null,
                    onLetter = { store.pickWagerFix(it) },
                    onDelete = { store.pickWagerFix("") },
                    onKeyPlaced = { _, _ -> },
                )
            }
        }
    }
}

/** How long a letter "Undo" brought back stays lit. */
private const val RESTORED_HOLD_MS = 600L
