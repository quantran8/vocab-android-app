package com.syll.features.yearreview

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.syll.R
import com.syll.app.LocalYearReviewStore
import com.syll.designsystem.components.Eyebrow
import com.syll.designsystem.components.PrimaryButton
import com.syll.designsystem.components.SecondaryButton
import com.syll.designsystem.components.StatusScreen
import com.syll.designsystem.components.SyllieLoadingView
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.motion.MotionSpec
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.domain.yearreview.YearReview
import com.syll.domain.yearreview.YearReviewPage
import com.syll.features.challenge.rememberAssistiveTechEnabled
import com.syll.features.journey.formatNumber
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.roundToInt

/** The app language's direction. The pager stays left to right (the right side always goes on), so pages put it back. */
val LocalYearPageDirection = staticCompositionLocalOf { LayoutDirection.Ltr }

/** iOS `fullScreenCover` for Year in Review: its own window over everything, edge to edge. */
@Composable
fun YearReviewDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(SyllColors.canvas)) { content() }
    }
}

/**
 * iOS `YearReviewView` (ios_app docs/year-in-review.md, docs/ui-mockup.html flow 11): full-screen pages that play on by
 * themselves, each for long enough to watch its entrance and read it. A tap on the end two thirds goes on, on the
 * start third goes back; holding a finger down pauses. Nothing plays on with TalkBack, in the background, or on the
 * last page (it has buttons).
 */
@Composable
fun YearReviewView(review: YearReview, onClose: () -> Unit) {
    val pages = remember(review) { review.pages }
    var index by rememberSaveable { mutableStateOf(0) }
    var isHolding by remember { mutableStateOf(false) }
    val motion = LocalMotion.current
    val isAssisted = rememberAssistiveTechEnabled()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val appDirection = LocalLayoutDirection.current
    val page = pages[index.coerceIn(0, pages.lastIndex)]
    // Null: this page waits for a tap.
    val duration = if (isAssisted || index >= pages.lastIndex) null else page.playDuration
    val isPaused = isHolding || !lifecycle.isAtLeast(Lifecycle.State.RESUMED)

    fun next() {
        if (index < pages.lastIndex) index += 1
    }
    fun previous() {
        if (index > 0) index -= 1
    }

    val nextLabel = stringResource(R.string.next_page)
    val previousLabel = stringResource(R.string.previous_page)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, LocalYearPageDirection provides appDirection) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction(nextLabel) { next(); true },
                        CustomAccessibilityAction(previousLabel) { previous(); true },
                    )
                },
        ) {
            val width = constraints.maxWidth
            AnimatedContent(
                targetState = index,
                transitionSpec = {
                    val fade = motion.animation<Float>(MotionTokens.transition)
                    fadeIn(fade) togetherWith fadeOut(fade)
                },
                label = "yearPage",
            ) { shown ->
                Box(
                    Modifier
                        .fillMaxSize()
                        // Down pauses; a short touch is a tap (start third back, the rest on); a long one only paused.
                        .pointerInput(width) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                isHolding = true
                                val up = waitForUpOrCancellation()
                                isHolding = false
                                if (up == null || up.uptimeMillis - down.uptimeMillis >= TAP_LIMIT_MS) return@awaitEachGesture
                                if (down.position.x < width / 3f) previous() else next()
                            }
                        },
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides appDirection) {
                        YearReviewPageView(pages[shown], review)
                    }
                }
            }
            YearReviewChrome(
                count = pages.size,
                index = index,
                duration = duration,
                isPaused = isPaused,
                onAccent = page.sitsOnAccent,
                onFinished = ::next,
                onClose = onClose,
            )
        }
    }
}

/** Longer than this is a hold, not a tap. */
private const val TAP_LIMIT_MS = 300L

/** One bar per page beside the close button, like a session's header. The current one fills as the page plays. */
@Composable
private fun YearReviewChrome(
    count: Int,
    index: Int,
    duration: Double?,
    isPaused: Boolean,
    onAccent: Boolean,
    onFinished: () -> Unit,
    onClose: () -> Unit,
) {
    // Seconds played on this page; a pause keeps it, only a new page resets it.
    var elapsed by remember(index) { mutableFloatStateOf(0f) }
    LaunchedEffect(index, duration, isPaused) {
        val length = duration ?: return@LaunchedEffect
        if (isPaused) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (elapsed < length) {
            val now = withFrameNanos { it }
            elapsed += (now - last) / 1e9f
            last = now
        }
        onFinished()
    }
    val pageLabel = stringResource(R.string.page_x_of_x, index + 1, count)
    Row(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(start = Spacing.m, end = Spacing.xxs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).clearAndSetSemantics { contentDescription = pageLabel },
            horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
        ) {
            repeat(count) { page ->
                val fill = when {
                    page < index -> 1f
                    page > index -> 0f
                    else -> duration?.let { min(1f, elapsed / it.toFloat()) } ?: 1f
                }
                Box(
                    Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(if (onAccent) Color.White.copy(alpha = 0.35f) else SyllColors.ink950.copy(alpha = 0.15f)),
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { scaleX = fill; transformOrigin = TransformOrigin(0f, 0.5f) }
                            .background(if (onAccent) Color.White else SyllColors.ink800, CircleShape),
                    )
                }
            }
        }
        IconButton(onClick = onClose) {
            Icon(Icons.Outlined.Close, stringResource(R.string.close), tint = if (onAccent) Color.White else SyllColors.ink400)
        }
    }
}

/** The cover is printed on the issue's accent; every other page sits on a light ground. */
val YearReviewPage.sitsOnAccent: Boolean get() = this == YearReviewPage.COVER

/** How long a page plays before the next one: its entrance plus time to read it. Null waits for a tap (the share page). */
val YearReviewPage.playDuration: Double?
    get() = when (this) {
        YearReviewPage.COVER -> 5.0
        YearReviewPage.WORDS, YearReviewPage.REVIEW, YearReviewPage.TIME, YearReviewPage.SPEAKING,
        YearReviewPage.EFFORT, YearReviewPage.PUZZLE -> 7.0
        YearReviewPage.FIRST_AND_LATEST -> 6.0
        YearReviewPage.TOPICS, YearReviewPage.RHYTHM -> 8.0
        YearReviewPage.COMEBACK -> 9.0
        YearReviewPage.SHARE -> null
    }

@Composable
private fun YearReviewPageView(page: YearReviewPage, review: YearReview) {
    when (page) {
        YearReviewPage.COVER -> YearCoverPage(review)
        YearReviewPage.WORDS -> YearWordsPage(review)
        YearReviewPage.FIRST_AND_LATEST -> YearFirstLatestPage(review)
        YearReviewPage.TOPICS -> YearTopicsPage(review)
        YearReviewPage.COMEBACK -> YearComebackPage(review)
        YearReviewPage.REVIEW -> YearReviewedPage(review)
        YearReviewPage.RHYTHM -> YearRhythmPage(review)
        YearReviewPage.TIME -> YearTimePage(review)
        YearReviewPage.SPEAKING -> YearSpeakingPage(review)
        YearReviewPage.EFFORT -> YearEffortPage(review)
        YearReviewPage.PUZZLE -> YearPuzzlePage(review)
        YearReviewPage.SHARE -> YearSharePage(review)
    }
}

// region Shared pieces

/** The page frame: its ground fills the screen; content starts under the pager's chrome, on the screen gutter. */
@Composable
fun YearPage(ground: Color, foreground: Color = SyllColors.ink, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(ground)) {
        CompositionLocalProvider(LocalContentColor provides foreground) {
            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(top = Spacing.xl + Spacing.l, start = Spacing.screenGutter, end = Spacing.screenGutter, bottom = Spacing.m),
                content = content,
            )
        }
    }
}

enum class YearRevealStyle { RISE, POP, FADE, GROW }

/**
 * iOS `yearReveal`: an entrance played once when [isShown] turns true, after [delay] seconds. With reduced motion the
 * content is simply there.
 */
fun Modifier.yearReveal(isShown: Boolean, delay: Double = 0.0, style: YearRevealStyle = YearRevealStyle.RISE): Modifier = composed {
    val motion = LocalMotion.current
    val progress = remember { Animatable(if (motion.reduceMotion) 1f else 0f) }
    LaunchedEffect(isShown, motion.reduceMotion) {
        when {
            motion.reduceMotion -> progress.snapTo(1f)
            isShown -> {
                delay((delay * 1000).toLong())
                progress.animateTo(1f, style.spec.spec())
            }
        }
    }
    val rise = with(LocalDensity.current) { 24.dp.toPx() }
    graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        when (style) {
            YearRevealStyle.RISE -> translationY = (1f - p) * rise
            YearRevealStyle.POP -> { scaleX = 0.5f + 0.5f * p; scaleY = 0.5f + 0.5f * p }
            YearRevealStyle.GROW -> { scaleY = 0.01f + 0.99f * p; transformOrigin = TransformOrigin(0.5f, 1f) }
            YearRevealStyle.FADE -> Unit
        }
    }
}

private val YearRevealStyle.spec: MotionSpec
    get() = when (this) {
        YearRevealStyle.RISE -> MotionTokens.yearRise
        YearRevealStyle.POP -> MotionTokens.yearPop
        YearRevealStyle.FADE -> MotionTokens.yearFade
        YearRevealStyle.GROW -> MotionTokens.yearGrow
    }

/**
 * A value that runs from 0 to 1 over [spec] once [isShown] turns true, after [delay] seconds; 1 at once with reduced
 * motion. Counts and flights read it.
 */
@Composable
fun rememberYearProgress(isShown: Boolean, delay: Double, spec: MotionSpec = MotionTokens.yearCount): Float {
    val motion = LocalMotion.current
    val progress = remember { Animatable(if (motion.reduceMotion) 1f else 0f) }
    LaunchedEffect(isShown, motion.reduceMotion) {
        when {
            motion.reduceMotion -> progress.snapTo(1f)
            isShown -> {
                delay((delay * 1000).toLong())
                progress.animateTo(1f, spec.spec())
            }
        }
    }
    return progress.value
}

/**
 * A number counting up, formatted for the app's language. Sized by [target] from the first frame (an invisible copy),
 * so the count never makes the page lay itself out again.
 */
@Composable
fun YearCountUp(value: Int, target: Int, fontSize: Dp, color: Color, modifier: Modifier = Modifier, alignment: Alignment = Alignment.CenterStart, tracking: Float = 0f) {
    val style = androidx.compose.ui.text.TextStyle(
        fontSize = with(LocalDensity.current) { fontSize.toSp() },
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = tracking.sp,
        fontFeatureSettings = "tnum",
    )
    Box(modifier, contentAlignment = alignment) {
        Text(formatNumber(target), Modifier.alpha(0f), style = style, maxLines = 1, softWrap = false)
        Text(formatNumber(value), style = style, color = color, maxLines = 1, softWrap = false)
    }
}

/** iOS `YearHero`: the big number of a page. */
@Composable
fun YearHero(
    value: Int,
    isShown: Boolean,
    modifier: Modifier = Modifier,
    delay: Double = 0.3,
    color: Color = SyllColors.ink,
    size: Dp = 88.dp,
    alignment: Alignment = Alignment.CenterStart,
) {
    val progress = rememberYearProgress(isShown, delay)
    val scaled = when {
        value > 99_999 -> size * 0.78f
        value > 9_999 -> size * 0.9f
        else -> size
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        YearCountUp((value * progress).roundToInt(), value, scaled, color, modifier, alignment, tracking = -3f)
    }
}

/** The small caps label at the top of a page. */
@Composable
fun YearEyebrow(text: String, isShown: Boolean, color: Color = SyllColors.mutedInk) {
    Eyebrow(text, Modifier.semantics { heading() }.yearReveal(isShown), color)
}

/** Shown from the first frame of a page: the entrance starts as the page appears. */
@Composable
fun rememberShown(): Boolean {
    var isShown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { isShown = true }
    return isShown
}

// endregion

/**
 * iOS `YearReviewLiveView`: the learner's own year from the server, for Home's card (the season) and Settings' entry.
 * While it loads Syllie flies; a failure says so and offers to try again.
 */
@Composable
fun YearReviewLiveView(year: Int?, onClose: () -> Unit) {
    val store = LocalYearReviewStore.current
    val scope = rememberCoroutineScope()
    // Already loaded (Home's season year, or a year opened before): shown from the first frame.
    val cached = year?.let { store.reviews[it] } ?: store.seasonReview
    var review by remember { mutableStateOf(cached) }
    var outcome by remember { mutableStateOf(LiveOutcome.LOADING) }

    suspend fun load() {
        if (cached != null) {
            review = cached
            return
        }
        outcome = LiveOutcome.LOADING
        var loaded: YearReview? = null
        if (year != null) {
            loaded = store.load(year)
        } else {
            store.refreshSeason()
            loaded = store.seasonReview ?: store.years.firstOrNull()?.let { store.load(it.year) }
        }
        review = loaded
        if (loaded != null) return
        val state = year?.let { store.yearLoads[it] ?: YearReviewStore.Load.Idle } ?: store.seasonLoad
        outcome = if (state is YearReviewStore.Load.Failed) LiveOutcome.FAILED else LiveOutcome.EMPTY
    }

    LaunchedEffect(Unit) { load() }
    val shown = review ?: cached
    if (shown != null) {
        YearReviewView(shown, onClose)
        return
    }
    when (outcome) {
        LiveOutcome.LOADING -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SyllieLoadingView(Modifier.size(220.dp))
        }
        LiveOutcome.EMPTY -> StatusScreen(stringResource(R.string.no_year_to_look_back_on_yet), Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
            SecondaryButton(stringResource(R.string.close), onClose)
        }
        LiveOutcome.FAILED -> StatusScreen(stringResource(R.string.couldn_t_load_your_year), Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
            PrimaryButton(stringResource(R.string.try_again_2), onClick = { scope.launch { load() } })
            SecondaryButton(stringResource(R.string.close), onClose)
        }
    }
}

private enum class LiveOutcome { LOADING, EMPTY, FAILED }
