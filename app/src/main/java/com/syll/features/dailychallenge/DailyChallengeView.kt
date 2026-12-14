package com.syll.features.dailychallenge

import android.content.Intent
import android.icu.text.ListFormatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.syll.R
import com.syll.app.LocalAppScope
import com.syll.app.LocalAppSettingsStore
import com.syll.app.LocalDailyChallengeStore
import com.syll.designsystem.components.ActionContext
import com.syll.designsystem.components.AudioPlayButton
import com.syll.designsystem.components.BackButton
import com.syll.designsystem.components.CardDivider
import com.syll.designsystem.components.InfoPopoverButton
import com.syll.designsystem.components.LocalActionContext
import com.syll.designsystem.components.PinnedActionBar
import com.syll.designsystem.components.PrimaryButton
import com.syll.designsystem.components.ActionButtonKind
import com.syll.designsystem.components.ScreenTitle
import com.syll.designsystem.components.SecondaryButton
import com.syll.designsystem.components.SectionTitle
import com.syll.designsystem.components.SkeletonBlock
import com.syll.designsystem.components.SkeletonLine
import com.syll.designsystem.components.SyllieMood
import com.syll.designsystem.components.cardSurface
import com.syll.designsystem.components.skeletonAccessibility
import com.syll.designsystem.components.skeletonSweep
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.motion.MotionSpec
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.tokens.Borders
import com.syll.designsystem.tokens.Radii
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.dailychallenge.DailyChallengeRun
import com.syll.domain.dailychallenge.DailyChallengeSet
import com.syll.features.challenge.CloseRunButton
import com.syll.features.challenge.ConfettiBurst
import com.syll.features.dailychallenge.DailyChallengeStore.Screen
import com.syll.features.dailychallenge.DailyChallengeStore.Status
import com.syll.features.practice.SyllieReactionView
import kotlinx.coroutines.launch

/**
 * iOS `DailyChallengeView`: the Puzzle Challenge (docs/daily-challenge.md; flow 10 in docs/ui-mockup.html). The same
 * screens serve the live game and the Practice Lab's trial; the store in [LocalDailyChallengeStore] decides which.
 *
 * [isPushed]: pushed onto Home as a page; its main screen leads with the back arrow instead of ✕. Every other screen
 * keeps its own ✕ or back, so a turn isn't left by accident.
 */
@Composable
fun DailyChallengeView(
    isPushed: Boolean = false,
    startsAt: Screen = Screen.HOME,
    /** Today's lesson, for "Study now". Null in the Lab. */
    onStudy: (() -> Unit)? = null,
    onClose: () -> Unit,
) {
    val store = LocalDailyChallengeStore.current
    val appScope = LocalAppScope.current
    val motion = LocalMotion.current
    val enterOffset = with(LocalDensity.current) { MotionTokens.enterOffset.dp.roundToPx() }

    LaunchedEffect(store, startsAt) { store.open(startsAt) }

    // The play screen handles its own back (the leave dialog); the others are listed here.
    BackHandler(enabled = store.screen != Screen.PLAYING) {
        when (store.screen) {
            Screen.HOME, Screen.COLLECTION -> onClose()
            Screen.SAVING -> if (store.saving == DailyChallengeStore.Saving.FAILED) store.goHome()
            Screen.PLACING, Screen.RESULTS -> store.goHome()
            Screen.SET_COMPLETE -> store.showResults()
            Screen.PLAYING -> Unit
        }
    }

    CompositionLocalProvider(LocalActionContext provides ActionContext.PRACTICE) {
        Box(Modifier.fillMaxSize().background(SyllColors.canvas)) {
            AnimatedContent(store.screen, transitionSpec = { motion.routeTransition(enterOffset) }, label = "puzzleScreen") { screen ->
                when (screen) {
                    Screen.HOME -> when {
                        store.snapshot == null -> LoadingHome(isPushed, onClose, store.loadFailed) { appScope.launch { store.refresh() } }
                        store.isSetComplete -> CompletedSetHome(isPushed, onClose)
                        else -> PuzzleHome(isPushed, onClose, onStudy)
                    }
                    Screen.PLAYING -> DailyChallengePlayView()
                    Screen.SAVING -> SavingView()
                    Screen.PLACING -> PuzzlePlacingView()
                    Screen.SET_COMPLETE -> SetCompleteView()
                    Screen.RESULTS -> store.finishedRun?.let { PuzzleResults(it) }
                    // Only when the game opens on it (from the Profile): back closes the game.
                    Screen.COLLECTION -> PuzzleCollectionView(onBack = onClose)
                }
            }
        }
    }

    if (store.isCollectionPresented) {
        PuzzleCollectionView(onBack = { store.isCollectionPresented = false }, isSheet = true)
    }
    // While the replay sheet is up, the sample ad opens from the sheet instead.
    if (store.isShowingAd && !store.offersReplay) {
        SampleAdView(onClose = { appScope.launch { store.closeAd() } })
    }
}

/** iOS `.fullScreenCover { DailyChallengeView(...) }`: the game over everything (the Profile's collection, the Lab). */
@Composable
fun DailyChallengeFullScreen(startsAt: Screen = Screen.HOME, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(SyllColors.canvas)) {
            DailyChallengeView(startsAt = startsAt, onClose = onClose)
        }
    }
}

// Main screen

/** Before the first answer: the shape of the main screen in grey. */
@Composable
private fun LoadingHome(isPushed: Boolean, onClose: () -> Unit, failed: Boolean, onRetry: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        PuzzleTopBar(isPushed, onClose)
        Column(
            Modifier.padding(horizontal = Spacing.screenGutter).padding(top = Spacing.xs),
            verticalArrangement = Arrangement.spacedBy(Spacing.l),
        ) {
            ScreenTitle(stringResource(R.string.puzzle_challenge))
            if (failed) {
                Column(
                    Modifier.fillMaxWidth().padding(top = Spacing.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.m),
                ) {
                    Text(
                        stringResource(R.string.couldn_t_load_the_challenge_check_your_connectio),
                        style = Typography.body, color = SyllColors.bodyInk, textAlign = TextAlign.Center,
                    )
                    SecondaryButton(stringResource(R.string.try_again_2), onRetry)
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().cardSurface().skeletonSweep().skeletonAccessibility().padding(Spacing.m),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.m),
                ) {
                    SkeletonBlock(height = PICTURE_SIDE, width = PICTURE_SIDE, radius = Radii.card)
                    SkeletonLine(Typography.secondary, width = 120.dp)
                    SkeletonLine(Typography.secondary, width = 240.dp)
                    SkeletonLine(Typography.secondary, width = 200.dp)
                }
            }
        }
    }
}

private val PICTURE_SIDE = 190.dp

/** Two parts: the turn, and a look at the collection. */
@Composable
private fun PuzzleHome(isPushed: Boolean, onClose: () -> Unit, onStudy: (() -> Unit)?) {
    val store = LocalDailyChallengeStore.current
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        PuzzleTopBar(isPushed, onClose)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screenGutter)
                .padding(vertical = Spacing.xs),
            verticalArrangement = Arrangement.spacedBy(Spacing.l),
        ) {
            ScreenTitle(stringResource(R.string.puzzle_challenge))
            TurnCard()
            store.board?.let { board -> PuzzleShelf(board, onSeeAll = store::presentCollection) }
        }
        PinnedActionBar { HomeAction(onClose, onStudy) }
    }
}

@Composable
private fun TurnCard() {
    val store = LocalDailyChallengeStore.current
    Column(
        Modifier.fillMaxWidth().cardSurface().padding(Spacing.m),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        val board = store.board
        if (board != null && store.currentPicture in board.pictures.indices) {
            val picture = board.pictures[store.currentPicture]
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                PuzzlePictureView(picture, picture.placed, PICTURE_SIDE)
                PuzzleCaption(picture, picture.placed.size)
            }
            CardDivider()
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            TurnStatus()
            Row(Icons.Filled.Favorite, SyllColors.error) { Text(stringResource(R.string.s_3_hearts_each_mistake_costs_one), style = it) }
            Row(Icons.Filled.Extension, SyllColors.reward) { Text(stringResource(R.string.clear_all_three_rounds_to_place_a_piece), style = it) }
        }
    }
}

@Composable
private fun TurnStatus() {
    val store = LocalDailyChallengeStore.current
    val bold = Typography.secondary.copy(fontWeight = FontWeight.Bold)
    when (val status = store.status) {
        Status.Ready, Status.InProgress -> store.upcoming?.let { content ->
            androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    Row(Icons.Outlined.Layers, SyllColors.interactive) {
                        Text(stringResource(R.string.this_turn_x, contents(content, store.upcomingHasWager)), style = it)
                    }
                }
                InfoPopoverButton(why(store.notice), stringResource(R.string.how_the_words_are_picked))
            }
        }
        Status.PlacePiece -> Row(Icons.Outlined.Extension, SyllColors.interactive) {
            Text(stringResource(R.string.a_piece_is_waiting_for_its_place), style = bold)
        }
        is Status.Replay -> Row(Icons.AutoMirrored.Outlined.Undo, SyllColors.interactive) {
            val segment = store.replaySegment
            Text(
                if (segment != null) {
                    stringResource(R.string.one_more_try_at_the_x_round_with_3_new_hearts, segment.title())
                } else {
                    stringResource(R.string.one_more_try_left_with_3_new_hearts)
                },
                style = bold,
            )
        }
        is Status.Waiting -> Row(Icons.Outlined.CalendarMonth, SyllColors.interactive) {
            StudyDaysText(status.days, studyTodayCounts = status.studyTodayCounts, style = bold, color = SyllColors.ink)
        }
        is Status.Locked -> Row(Icons.Outlined.Lock, SyllColors.mutedInk) {
            Text(pluralStringResource(R.plurals.learn_x_more_words_to_unlock, status.wordsNeeded, status.wordsNeeded), style = bold)
        }
        Status.Hidden -> Unit
    }
}

/** The ⓘ: why words repeat or the turn is short, only when it is so. */
@Composable
private fun why(notice: com.syll.domain.dailychallenge.PuzzleAttemptPlan.Notice?): String {
    val repeats = notice?.repeatsWords ?: false
    val short = notice?.isShort ?: false
    return stringResource(
        when {
            repeats && short -> R.string.questions_come_from_words_you_ve_learned_some_wo_2
            repeats -> R.string.questions_come_from_words_you_ve_learned_some_wo
            short -> R.string.questions_come_from_words_you_ve_learned_this_tu
            else -> R.string.questions_come_from_words_you_ve_learned
        },
    )
}

@Composable
private fun contents(content: DailyChallengeSet, hasWager: Boolean): String {
    val parts = mutableListOf(pluralStringResource(R.plurals.x_word_pairs, content.pairs.size, content.pairs.size))
    if (content.stress.isNotEmpty()) parts += pluralStringResource(R.plurals.x_stress_questions, content.stress.size, content.stress.size)
    if (content.spelling.isNotEmpty()) {
        parts += pluralStringResource(R.plurals.x_spelling_questions, content.spelling.size, content.spelling.size)
    }
    if (hasWager) parts += stringResource(R.string.s_1_wager)
    val locale = LocalConfiguration.current.locales[0]
    return ListFormatter.getInstance(locale).format(parts)
}

/** One line of the turn card: an icon in its colour, then the text in the given style. */
@Composable
private fun Row(icon: ImageVector, tint: androidx.compose.ui.graphics.Color, text: @Composable (androidx.compose.ui.text.TextStyle) -> Unit) {
    androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.Top) {
        Box(Modifier.width(24.dp).padding(top = 1.dp), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Box(Modifier.weight(1f)) {
            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides SyllColors.ink) {
                text(Typography.secondary.copy(color = SyllColors.ink))
            }
        }
    }
}

@Composable
private fun ColumnScope.HomeAction(onClose: () -> Unit, onStudy: (() -> Unit)?) {
    val store = LocalDailyChallengeStore.current
    val appScope = LocalAppScope.current
    when (val status = store.status) {
        Status.PlacePiece -> PrimaryButton(stringResource(R.string.place_it), store::startPlacing)
        Status.Ready -> PrimaryButton(
            stringResource(R.string.start), { appScope.launch { store.play() } },
            enabled = !store.isOpening, kind = ActionButtonKind.PRACTICE, shimmers = true,
        )
        Status.InProgress -> PrimaryButton(
            stringResource(R.string.keep_playing), { appScope.launch { store.play() } },
            enabled = !store.isOpening, kind = ActionButtonKind.PRACTICE,
        )
        is Status.Replay -> {
            ReplayButton()
            if (store.isLab) SecondaryButton(stringResource(R.string.next_turn), { appScope.launch { store.skipReplay() } })
        }
        is Status.Waiting -> if (status.days == 1 && status.studyTodayCounts && onStudy != null) {
            PrimaryButton(stringResource(R.string.study_now), onStudy, kind = ActionButtonKind.PRACTICE)
        } else {
            PrimaryButton(stringResource(R.string.done), onClose)
        }
        is Status.Locked, Status.Hidden -> PrimaryButton(stringResource(R.string.done), onClose)
    }
}

/** Once the set is complete there is no picture in progress and no rules: the finished set is the screen. */
@Composable
private fun CompletedSetHome(isPushed: Boolean, onClose: () -> Unit) {
    val store = LocalDailyChallengeStore.current
    val appScope = LocalAppScope.current
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        PuzzleTopBar(isPushed, onClose)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screenGutter)
                .padding(vertical = Spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.l),
        ) {
            store.board?.let { board ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Box(Modifier.size(48.dp).background(SyllColors.sun100, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = SyllColors.sun600, modifier = Modifier.size(24.dp))
                    }
                    Text(
                        stringResource(R.string.you_ve_collected_the_whole_x_set, board.id),
                        style = Typography.screenTitle, color = SyllColors.ink, textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        stringResource(R.string.x_pictures_x_pieces_all_placed_by_you, board.pictures.size, board.pieceCount),
                        style = Typography.secondary, color = SyllColors.bodyInk, textAlign = TextAlign.Center,
                    )
                }
                PuzzlePoster(
                    board, POSTER_WIDTH,
                    Modifier
                        .clip(RoundedCornerShape(Radii.card))
                        .background(SyllColors.rewardSurface)
                        .border(Borders.card, SyllColors.sun400, RoundedCornerShape(Radii.card))
                        .padding(Spacing.s),
                )
            }
        }
        PinnedActionBar {
            PrimaryButton(stringResource(R.string.see_the_collection), store::presentCollection)
            when (store.status) {
                Status.Ready -> SecondaryButton(stringResource(R.string.play_a_turn), { appScope.launch { store.play() } })
                Status.InProgress -> SecondaryButton(stringResource(R.string.keep_playing), { appScope.launch { store.play() } })
                else -> Unit
            }
        }
    }
}

private val POSTER_WIDTH = 256.dp

/**
 * Close; in the Lab, also the shortcuts to states that take weeks to reach. Pushed, the back arrow leads the bar
 * instead of ✕ (Android: ✕ sits at the top end).
 */
@Composable
private fun PuzzleTopBar(isPushed: Boolean, onClose: () -> Unit) {
    val store = LocalDailyChallengeStore.current
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().background(SyllColors.canvas).padding(horizontal = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isPushed) BackButton(onClose)
        Spacer(Modifier.weight(1f))
        if (store.isLab) LabTools()
        if (!isPushed) {
            CloseRunButton(stringResource(if (store.isLab) R.string.back_to_lab else R.string.close), onClose)
        }
    }
}

@Composable
private fun LabTools() {
    val store = LocalDailyChallengeStore.current
    val appScope = LocalAppScope.current
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    val label = stringResource(R.string.lab_tools)
    Box {
        IconButton(onClick = { expanded = true }, modifier = Modifier.semantics { contentDescription = label }) {
            Icon(Icons.Outlined.Science, contentDescription = null, tint = SyllColors.ink)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.skip_to_this_picture_s_last_piece)) },
                leadingIcon = { Icon(Icons.Outlined.Extension, null) },
                onClick = { expanded = false; appScope.launch { store.skipAhead(wholeSet = false) } },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.skip_to_the_set_s_last_piece)) },
                leadingIcon = { Icon(Icons.Outlined.GridView, null) },
                onClick = { expanded = false; appScope.launch { store.skipAhead(wholeSet = true) } },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.play_as_premium)) },
                leadingIcon = { Icon(Icons.Outlined.WorkspacePremium, null) },
                trailingIcon = { Checkbox(checked = store.isPremium, onCheckedChange = null) },
                onClick = { store.isPremium = !store.isPremium },
            )
            if (store.entries.isNotEmpty()) {
                val chooserTitle = stringResource(R.string.share_trial_results)
                DropdownMenuItem(
                    text = { Text(chooserTitle) },
                    leadingIcon = { Icon(Icons.Outlined.Share, null) },
                    onClick = {
                        expanded = false
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, store.trialLog)
                        context.startActivity(Intent.createChooser(send, chooserTitle))
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.start_over), color = SyllColors.errorInk) },
                leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = SyllColors.errorInk) },
                onClick = { expanded = false; appScope.launch { store.startOver() } },
            )
        }
    }
}

// After the last answer

/** The result on its way to the server. Pieces are placed only once it has arrived. */
@Composable
private fun SavingView() {
    val store = LocalDailyChallengeStore.current
    val appScope = LocalAppScope.current
    val failed = store.saving == DailyChallengeStore.Saving.FAILED
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = Spacing.screenGutter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.m, Alignment.CenterVertically),
        ) {
            if (failed) {
                Icon(Icons.Outlined.WifiOff, contentDescription = null, tint = SyllColors.mutedInk, modifier = Modifier.size(40.dp))
                Text(
                    stringResource(R.string.your_turn_is_saved_on_this_phone_it_will_be_sent),
                    style = Typography.body, color = SyllColors.bodyInk, textAlign = TextAlign.Center,
                )
            } else {
                CircularProgressIndicator(color = SyllColors.mutedInk)
                Text(stringResource(R.string.saving_your_turn), style = Typography.body, color = SyllColors.bodyInk)
            }
        }
        if (failed) {
            PinnedActionBar {
                PrimaryButton(stringResource(R.string.try_again_2), { appScope.launch { store.sendPending() } })
                SecondaryButton(stringResource(R.string.later), store::goHome)
            }
        }
    }
}

/** Right after the last piece of the last picture. Happens once per set. */
@Composable
private fun SetCompleteView() {
    val store = LocalDailyChallengeStore.current
    val motion = LocalMotion.current
    val language = LocalAppSettingsStore.current.language
    var isShown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { isShown = true }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.screenGutter)
                    .padding(vertical = Spacing.l),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.l),
            ) {
                store.board?.let { board ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        ScreenTitle(stringResource(R.string.congratulations))
                        Text(
                            stringResource(R.string.you_ve_collected_the_whole_x_set, board.id),
                            style = Typography.ipaCard, color = SyllColors.bodyInk, textAlign = TextAlign.Center,
                        )
                    }
                    board.pictures.chunked(3).forEachIndexed { rowIndex, row ->
                        androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(Spacing.gridGutter)) {
                            row.forEachIndexed { column, picture ->
                                val index = rowIndex * 3 + column
                                // Each picture comes in a beat after the one before (iOS entrance spring with a delay).
                                var tileShown by remember { mutableStateOf(false) }
                                LaunchedEffect(isShown) {
                                    if (isShown) {
                                        kotlinx.coroutines.delay((index * STAGGER * 1000).toLong())
                                        tileShown = true
                                    }
                                }
                                val scale by animateFloatAsState(
                                    if (tileShown || motion.reduceMotion) 1f else 0.8f,
                                    motion.animation(MotionTokens.entrance), label = "pictureScale",
                                )
                                val alpha by animateFloatAsState(
                                    if (tileShown) 1f else 0f, motion.animation(MotionTokens.entrance), label = "pictureAlpha",
                                )
                                val name = picture.name(language)
                                BoxWithConstraints(
                                    Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .scale(scale)
                                        .alpha(alpha)
                                        .clip(RoundedCornerShape(Radii.tile))
                                        .background(SyllColors.ink100)
                                        .semantics { contentDescription = name },
                                ) { PuzzlePainting(picture.art, maxWidth) }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            PinnedActionBar { PrimaryButton(stringResource(R.string.s_continue), store::showResults) }
        }
        ConfettiBurst()
    }
}

private const val STAGGER = 0.09

/** What to look at again, then how to go on. */
@Composable
private fun PuzzleResults(run: DailyChallengeRun) {
    val store = LocalDailyChallengeStore.current
    val appScope = LocalAppScope.current
    val isReplayOffered = store.status is Status.Replay
    // Syllie reacts to a turn without a piece, the way he does to a wrong answer (flow 10.14a–c).
    val reaction = when (run.outcome) {
        DailyChallengeRun.Outcome.OUT_OF_HEARTS -> SyllieMood.OOPS_SQUISH
        DailyChallengeRun.Outcome.WAGER_LOST -> SyllieMood.OOPS_SLIP
        else -> null
    }
    val title = when (run.outcome) {
        DailyChallengeRun.Outcome.OUT_OF_HEARTS -> stringResource(R.string.too_bad_you_re_out_of_hearts)
        DailyChallengeRun.Outcome.WAGER_LOST -> stringResource(R.string.so_close_nearly_two_pieces)
        else -> if (run.pieces > 0) {
            pluralStringResource(R.plurals.you_placed_x_pieces, run.pieces, run.pieces)
        } else {
            stringResource(R.string.all_three_rounds_cleared)
        }
    }
    val message = when (run.outcome) {
        DailyChallengeRun.Outcome.OUT_OF_HEARTS ->
            if (isReplayOffered) {
                stringResource(R.string.no_piece_yet_look_at_these_words_again_then_have)
            } else if (run.earnsPieces) {
                stringResource(R.string.no_piece_this_turn)
            } else {
                null
            }
        DailyChallengeRun.Outcome.WAGER_LOST -> if (run.earnsPieces) stringResource(R.string.no_piece_this_turn) else null
        else -> if (run.missed.isEmpty()) stringResource(R.string.no_mistakes_brilliant) else null
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screenGutter)
                .padding(vertical = Spacing.l),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.l),
        ) {
            val board = store.board
            if (store.placedCount > 0 && run.pieces > 0 && board != null && store.shownPicture in board.pictures.indices) {
                val picture = board.pictures[store.shownPicture]
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    PuzzlePictureView(picture, picture.placed, RESULTS_PICTURE_SIDE)
                    PuzzleCaption(picture, picture.placed.size)
                }
            }
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                if (reaction != null) SyllieReactionView(reaction, Modifier.size(120.dp))
                Text(
                    title,
                    style = Typography.display.copy(letterSpacing = Typography.displayTracking.sp),
                    color = SyllColors.ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                message?.let { Text(it, style = Typography.body, color = SyllColors.bodyInk, textAlign = TextAlign.Center) }
            }
            if (run.missed.isNotEmpty()) MissedWords(run)
        }
        PinnedActionBar {
            when {
                isReplayOffered -> {
                    ReplayRoundText(store.replaySegment, Modifier.fillMaxWidth())
                    ReplayButton()
                    SecondaryButton(stringResource(R.string.later), store::goHome)
                }
                store.isLab -> {
                    // The Lab plays on: the next turn is open at once.
                    PrimaryButton(stringResource(R.string.next_turn), { appScope.launch { store.playNext() } }, kind = ActionButtonKind.PRACTICE)
                    SecondaryButton(stringResource(R.string.done), store::goHome)
                }
                else -> {
                    (store.status as? Status.Waiting)?.let {
                        StudyDaysText(it.days, Modifier.fillMaxWidth(), studyTodayCounts = it.studyTodayCounts)
                    }
                    PrimaryButton(stringResource(R.string.done), store::goHome)
                }
            }
        }
    }
}

private val RESULTS_PICTURE_SIDE = 220.dp

@Composable
private fun MissedWords(run: DailyChallengeRun) {
    val store = LocalDailyChallengeStore.current
    Column(Modifier.fillMaxWidth()) {
        SectionTitle(stringResource(R.string.words_to_look_at_again))
        Column(Modifier.fillMaxWidth().cardSurface()) {
            run.missed.forEachIndexed { index, missed ->
                if (index > 0) CardDivider()
                androidx.compose.foundation.layout.Row(
                    Modifier.fillMaxWidth().padding(Spacing.m),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                        Text(missed.word, style = Typography.emphasis, color = SyllColors.ink)
                        Text(run.content.answer(missed), style = Typography.secondary, color = SyllColors.bodyInk)
                    }
                    AudioPlayButton(isSpeaking = store.isSpeaking(missed.word), isAvailable = store.canSpeak, onClick = { store.hear(missed.word) })
                }
            }
        }
    }
}
