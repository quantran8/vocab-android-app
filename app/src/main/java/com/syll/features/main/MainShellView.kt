package com.syll.features.main

import com.syll.app.LocalAdStore
import com.syll.features.premium.PaywallReason
import com.syll.features.premium.PaywallView
import com.syll.app.userMessage
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.syll.R
import com.syll.app.LocalAppScope
import com.syll.app.LocalLearnerStore
import com.syll.app.LocalLearningPlanStore
import com.syll.app.LocalPracticeSessionStore
import com.syll.app.LocalChallengeMapStore
import com.syll.app.LocalChallengeRunStore
import com.syll.features.challenge.ChallengeMapView
import com.syll.features.ranking.RankingView
import kotlinx.coroutines.coroutineScope
import com.syll.app.UserMessage
import com.syll.app.text
import com.syll.designsystem.components.StatusScreen
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.features.home.HomeActions
import com.syll.features.home.HomeView
import com.syll.features.practice.PracticeSessionStore
import com.syll.features.profile.EditFocusSheet
import com.syll.features.profile.EditLevelSheet
import com.syll.features.profile.EditRoutineSheet
import com.syll.features.profile.ProfileView
import com.syll.features.settings.AppSettingsView
import com.syll.features.words.MyWordsView
import com.syll.features.words.RandomPracticeView
import kotlinx.coroutines.launch

/** iOS `MainTab`. */
enum class MainTab(val title: Int, val icon: ImageVector) {
    HOME(R.string.home, Icons.Outlined.Home),
    WORDS(R.string.my_words, Icons.Outlined.AutoStories),
    RANKING(R.string.ranking, Icons.Outlined.EmojiEvents),
    PROFILE(R.string.profile, Icons.Outlined.AccountCircle),
}

/** iOS `ShellPage`: pages the tabs push. Settings belongs to Profile, Random Practice to My Words, the Challenge Map to Home. */
enum class ShellPage { SETTINGS, RANDOM_PRACTICE, CHALLENGE_MAP, LEARNING_JOURNEY, PUZZLE, YEAR_ALBUM }

/** iOS `PlanSheet`: plan editors Profile presents as bottom sheets. */
enum class PlanSheet { LEVEL, FOCUS, ROUTINE }

/**
 * iOS `MainShellView`: Home · My Words · Ranking · Profile on the platform tab bar (Material 3 `NavigationBar`).
 * Session screens live outside this shell. [tab] is owned by the root: the route swap unmounts this view during a
 * session, and closing one returns to the same tab. Each tab's pushed page is saved state, so Settings stays open when
 * changing the language recreates the activity.
 */
@Composable
fun MainShellView(
    tab: MainTab,
    onTabChange: (MainTab) -> Unit,
    /** Owned by the root: a run started from the Challenge Map comes back to it. */
    homePage: ShellPage?,
    onHomePageChange: (ShellPage?) -> Unit,
    homeActions: HomeActions,
) {
    val learner = LocalLearnerStore.current
    val plan = LocalLearningPlanStore.current
    val practice = LocalPracticeSessionStore.current
    val challengeMap = LocalChallengeMapStore.current
    val challengeRun = LocalChallengeRunStore.current
    val journey = com.syll.app.LocalLearningJourneyStore.current
    val puzzle = com.syll.app.LocalDailyChallengeStore.current
    val yearReview = com.syll.app.LocalYearReviewStore.current
    val ads = LocalAdStore.current
    var paywallReason by remember { mutableStateOf<PaywallReason?>(null) }
    val appScope = LocalAppScope.current
    val motion = LocalMotion.current
    var wordsPage by rememberSaveable { mutableStateOf<ShellPage?>(null) }
    var profilePage by rememberSaveable { mutableStateOf<ShellPage?>(null) }
    var planSheet by rememberSaveable { mutableStateOf<PlanSheet?>(null) }
    // iOS shows a toast after a plan save; Android's equivalent is a snackbar.
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val snackbarScope = rememberCoroutineScope()

    fun showToast(message: UserMessage) {
        val text = when (message) {
            is UserMessage.Resource -> context.getString(message.id)
            is UserMessage.Api -> message.error.userMessage(context)
        }
        snackbarScope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(text)
        }
    }

    /** The plan sheets hang off Profile, so the Focus editor opens there. */
    fun openFocus() {
        onTabChange(MainTab.PROFILE)
        planSheet = PlanSheet.FOCUS
    }

    fun openRandomPractice() {
        onTabChange(MainTab.WORDS)
        wordsPage = ShellPage.RANDOM_PRACTICE
    }

    /** The commit that used up the free words opens the limit offer on the next `/me`: shown at once, a single time. */
    fun presentLimitOfferOnce() {
        val offer = learner.openLimitOffer() ?: return
        if (paywallReason != null || planSheet != null) return
        // The deadline of the offer last opened by itself, so each offer opens once on this device.
        val storage = com.syll.data.SharedPreferencesKeyValueStore(context)
        val deadline = offer.expiresAt.epochSecond.toString()
        if (storage.getString(LIMIT_OFFER_SHOWN_KEY) == deadline) return
        storage.putString(LIMIT_OFFER_SHOWN_KEY, deadline)
        paywallReason = PaywallReason.Words(learner.freeLimits?.maxNewWords ?: 0)
    }

    LaunchedEffect(Unit) {
        // A session screen may have asked for the next step (choose topics, practise, Premium) as it closed.
        var mayOfferLimit = false
        when (practice.consumeFollowUp()) {
            PracticeSessionStore.FollowUp.CHOOSE_TOPICS -> openFocus()
            PracticeSessionStore.FollowUp.RANDOM_PRACTICE -> openRandomPractice()
            PracticeSessionStore.FollowUp.UPGRADE -> paywallReason = PaywallReason.Words(learner.freeLimits?.maxNewWords ?: 0)
            // Between sessions only, and never over a next step the learner just picked.
            null -> mayOfferLimit = !ads.presentIfDue()
        }
        coroutineScope {
            launch { learner.refresh() }
            launch { challengeMap.refresh() }
            // The shell reappears after every session, so this also picks up a new commit.
            launch { journey.refreshSummary(force = true) }
            // Home's puzzle card shows only once the store has a snapshot; without this it waited for the Profile tab.
            launch { puzzle.refresh() }
            // In season, Home's Year in Review card; the server caches the year until midnight.
            launch { yearReview.refreshSeason() }
            // Settles a run the app was killed in; it refreshes the map again once done.
            launch { challengeRun.recoverPendingRun() }
        }
        if (mayOfferLimit) presentLimitOfferOnce()
    }
    // Back closes the pushed page first, then returns to Home before leaving the app.
    val page = when (tab) {
        MainTab.HOME -> homePage
        MainTab.WORDS -> wordsPage
        MainTab.PROFILE -> profilePage
        else -> null
    }
    BackHandler(enabled = page != null || tab != MainTab.HOME) {
        when {
            tab == MainTab.HOME && homePage != null -> onHomePageChange(null)
            tab == MainTab.WORDS && wordsPage != null -> wordsPage = null
            tab == MainTab.PROFILE && profilePage != null -> profilePage = null
            else -> onTabChange(MainTab.HOME)
        }
    }

    val shellHomeActions = remember(homeActions) {
        HomeActions(
            onStartDaily = homeActions.onStartDaily,
            onStartReviewOnly = homeActions.onStartReviewOnly,
            onStartWeakWords = homeActions.onStartWeakWords,
            onOpenRandomPractice = ::openRandomPractice,
            onChooseTopics = ::openFocus,
            isPracticeActive = homeActions.isPracticeActive,
            onOpenJourney = { onHomePageChange(ShellPage.LEARNING_JOURNEY) },
            onOpenPuzzle = { onHomePageChange(ShellPage.PUZZLE) },
        )
    }

    Scaffold(
        containerColor = SyllColors.canvas,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            // Pushed pages hide the tab bar (iOS `.toolbar(.hidden, for: .tabBar)`).
            if (page == null) {
                NavigationBar(containerColor = SyllColors.canvas) {
                    MainTab.entries.forEach { item ->
                        NavigationBarItem(
                            selected = item == tab,
                            onClick = { onTabChange(item) },
                            icon = { Icon(item.icon, contentDescription = null) },
                            label = { Text(stringResource(item.title), style = Typography.tab) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = SyllColors.interactive,
                                selectedTextColor = SyllColors.interactive,
                                indicatorColor = SyllColors.selectedSurface,
                                unselectedIconColor = SyllColors.mutedInk,
                                unselectedTextColor = SyllColors.mutedInk,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
            when (tab) {
                MainTab.HOME -> PushedPage(homePage) { shown ->
                    when (shown) {
                        ShellPage.CHALLENGE_MAP -> ChallengeMapView(onBack = { onHomePageChange(null) })
                        ShellPage.LEARNING_JOURNEY -> com.syll.features.journey.LearningJourneyView(onBack = { onHomePageChange(null) })
                        ShellPage.PUZZLE -> {
                            // Pushed from Home; the game keeps its own ✕ and back once a turn is under way.
                            com.syll.features.dailychallenge.DailyChallengeView(
                                isPushed = true,
                                onStudy = {
                                    onHomePageChange(null)
                                    homeActions.onStartDaily()
                                },
                                onClose = { onHomePageChange(null) },
                            )
                            DisposableEffect(Unit) { onDispose { appScope.launch { puzzle.refresh() } } }
                        }
                        else -> HomeView(shellHomeActions)
                    }
                }
                MainTab.WORDS -> PushedPage(wordsPage) { shown ->
                    when (shown) {
                        ShellPage.RANDOM_PRACTICE -> RandomPracticeView(onBack = { wordsPage = null })
                        else -> MyWordsView(onOpenRandomPractice = ::openRandomPractice)
                    }
                }
                MainTab.RANKING -> RankingView()
                MainTab.PROFILE -> PushedPage(profilePage) { shown ->
                    when (shown) {
                        ShellPage.SETTINGS -> AppSettingsView(onBack = { profilePage = null })
                        ShellPage.YEAR_ALBUM -> com.syll.features.yearreview.YearAlbumView(onBack = { profilePage = null })
                        else -> ProfileView(
                            onEditLevel = { planSheet = PlanSheet.LEVEL },
                            onEditFocus = { planSheet = PlanSheet.FOCUS },
                            onEditRoutine = { planSheet = PlanSheet.ROUTINE },
                            onOpenSettings = { profilePage = ShellPage.SETTINGS },
                            onOpenYearAlbum = { profilePage = ShellPage.YEAR_ALBUM },
                        )
                    }
                }
            }
        }
    }

    /** A plan sheet saved: it closes and the snackbar confirms. A failed save never gets here; the sheet shows it. */
    fun saved(message: UserMessage) {
        planSheet = null
        showToast(message)
    }

    paywallReason?.let { PaywallView(it, onDismiss = { paywallReason = null }) }

    val levelUpdated = UserMessage.Resource(R.string.level_updated)
    val focusUpdated = UserMessage.Resource(R.string.focus_updated)
    val routineUpdated = UserMessage.Resource(R.string.routine_updated)
    when (planSheet) {
        PlanSheet.LEVEL -> EditLevelSheet(
            initial = learner.profile?.proficiencyLevel,
            collection = plan.current.collection,
            onSave = {
                learner.updateLevel(it)
                saved(levelUpdated)
            },
            onPlaced = { saved(levelUpdated) },
            onDismiss = { planSheet = null },
        )
        PlanSheet.FOCUS -> EditFocusSheet(plan.current, learner.profile?.proficiencyLevel, onSave = { preferences, level ->
            level?.let { learner.updateLevel(it) }
            learner.savePlan(preferences)
            saved(focusUpdated)
        }, onDismiss = { planSheet = null })
        PlanSheet.ROUTINE -> EditRoutineSheet(plan.current, onSave = {
            learner.savePlan(it)
            saved(routineUpdated)
        }, onDismiss = { planSheet = null })
        null -> Unit
    }
}

/** A tab's root and the page pushed over it, swapped like a system push. */
@Composable
private fun PushedPage(page: ShellPage?, content: @Composable (ShellPage?) -> Unit) {
    val motion = LocalMotion.current
    AnimatedContent(
        page,
        transitionSpec = { motion.stepTransition(isMovingBack = targetState == null) },
        label = "shellPage",
    ) { content(it) }
}

private const val LIMIT_OFFER_SHOWN_KEY = "limitOfferShownUntil"
