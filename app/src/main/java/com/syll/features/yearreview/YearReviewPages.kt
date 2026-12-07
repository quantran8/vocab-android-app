package com.syll.features.yearreview

import android.icu.text.ListFormatter
import android.text.format.DateFormat
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForwardIos
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syll.R
import com.syll.app.LocalSoundEffects
import com.syll.designsystem.components.IconBadge
import com.syll.designsystem.components.IconBadgeTone
import com.syll.designsystem.components.Illustration
import com.syll.designsystem.components.SpotTile
import com.syll.designsystem.components.SyllieMood
import com.syll.designsystem.components.SyllieView
import com.syll.designsystem.components.cardSurface
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.motion.MotionSpec
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.tokens.Borders
import com.syll.designsystem.tokens.Radii
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.dailychallenge.PuzzleArt
import com.syll.domain.ranking.TierKey
import com.syll.domain.yearreview.YearPeriod
import com.syll.domain.yearreview.YearPile
import com.syll.domain.yearreview.YearReview
import com.syll.features.dailychallenge.PuzzlePainting
import com.syll.features.journey.appLocale
import com.syll.features.journey.formatNumber
import com.syll.features.practice.shake
import com.syll.features.ranking.nameRes
import com.syll.features.ranking.tierBadge
import kotlinx.coroutines.delay
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// Pages of Year in Review, in order (ios_app docs/ui-mockup.html 11.1–11.11). Each page plays its entrance once when
// it opens.

/** iOS `YearDay`: the server's local days, written in the app's language. */
object YearDay {
    private fun pattern(locale: Locale, skeleton: String) = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)

    /** "14/3", "3/14"… */
    fun short(date: LocalDate, locale: Locale): String = date.format(pattern(locale, "dM"))
    /** "14/12/2026", "12/14/2026"… */
    fun full(date: LocalDate, locale: Locale): String = date.format(pattern(locale, "yMd"))
    /** "1/12/2026 – 30/11/2027": the period a year's set counts, both ends in the app language's date order. */
    fun period(period: YearPeriod, locale: Locale): String = "${full(period.start, locale)} – ${full(period.end, locale)}"
    /** "Saturday 14/8". */
    fun weekdayAndDay(date: LocalDate, locale: Locale): String = date.format(pattern(locale, "EEEEdM"))
    fun monthName(month: Int, year: Int, locale: Locale): String = LocalDate.of(year, month, 1).format(pattern(locale, "LLLL"))
    fun hour(hour: Int, locale: Locale): String = LocalTime.of(hour, 0).format(pattern(locale, "j"))
}

// region Cover

@Composable
fun YearCoverPage(review: YearReview) {
    val isShown = rememberShown()
    val locale = appLocale()
    var mood by remember { mutableStateOf(SyllieMood.EXCITED) }
    LaunchedEffect(Unit) {
        delay(SyllieMood.EXCITED.reactionDurationMillis ?: 0)
        mood = SyllieMood.IDLE
    }
    Box(Modifier.fillMaxSize().background(review.edition.accent)) {
        when (review.edition.cover) {
            YearCover.DRIFTING_WORDS -> YearDriftingWords(review.lemmas, isShown)
            YearCover.WORD_RINGS -> YearSpinningRings(review.lemmas)
        }
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Column(
                Modifier.fillMaxSize().padding(horizontal = Spacing.screenGutter),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.weight(1f).defaultMinSize(minHeight = Spacing.xl))
                SyllieView(mood, Modifier.size(160.dp).yearReveal(isShown, 0.1, YearRevealStyle.POP))
                YearEyebrowText(stringResource(R.string.your_year_of_learning), Color.White.copy(alpha = 0.8f), Modifier.padding(top = Spacing.m).yearReveal(isShown, 0.5))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(Modifier.clearAndSetSemantics { contentDescription = "${review.year}" }) {
                        "${review.year}".forEachIndexed { offset, digit ->
                            Text(
                                "$digit",
                                Modifier.yearReveal(
                                    isShown,
                                    0.7 + offset * 0.11,
                                    if (review.edition.cover == YearCover.WORD_RINGS) YearRevealStyle.POP else YearRevealStyle.RISE,
                                ),
                                fontSize = 112.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-6).sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Column(
                    Modifier.padding(top = Spacing.s).yearReveal(isShown, 1.3),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    // The period is part of the year's name: "2027" holds December 2026.
                    Text(
                        YearDay.period(review.period, locale),
                        Modifier
                            .heightIn(min = 32.dp)
                            .background(Color.White.copy(alpha = 0.15f), CircleShape)
                            .border(2.dp, Color.White.copy(alpha = 0.3f), CircleShape)
                            .padding(horizontal = Spacing.m, vertical = Spacing.xxs),
                        style = Typography.body.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                    Text(
                        stringResource(R.string.first_session_of_the_year_x, YearDay.full(review.firstDay, locale)),
                        style = Typography.body,
                        color = Color.White.copy(alpha = 0.9f),
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.weight(1f).defaultMinSize(minHeight = Spacing.xl))
                Row(
                    Modifier.defaultMinSize(minHeight = Spacing.minTouchTarget).padding(bottom = Spacing.l).yearReveal(isShown, 2.0, YearRevealStyle.FADE),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.tap_to_continue), style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold), color = Color.White.copy(alpha = 0.8f))
                    Icon(Icons.AutoMirrored.Outlined.ArrowForwardIos, null, Modifier.size(12.dp), tint = Color.White.copy(alpha = 0.8f))
                }
            }
        }
    }
}

@Composable
private fun YearEyebrowText(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(text.uppercase(), modifier, style = Typography.eyebrow, color = color)
}

/** The year's words drifting slowly behind the cover, away from its text. */
@Composable
private fun YearDriftingWords(lemmas: List<String>, isShown: Boolean) {
    val spots = listOf(0.04f to 0.1f, 0.6f to 0.13f, 0.08f to 0.24f, 0.64f to 0.25f, 0.02f to 0.76f, 0.66f to 0.78f, 0.34f to 0.84f)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics { }) {
            lemmas.take(spots.size).forEachIndexed { index, lemma ->
                val (x, y) = spots[index]
                Box(Modifier.offset(x = maxWidth * x, y = maxHeight * y - 20.dp).yearReveal(isShown, 0.2 + index * 0.12, YearRevealStyle.FADE)) {
                    YearDriftingWord(lemma, MotionTokens.yearDrift + (index % 3) * 0.7)
                }
            }
        }
    }
}

@Composable
private fun YearDriftingWord(lemma: String, period: Double) {
    val motion = LocalMotion.current
    val shape = RoundedCornerShape(Radii.chip)
    val lift = if (motion.reduceMotion) 0f else {
        val transition = rememberInfiniteTransition(label = "drift")
        transition.animateFloat(0f, 1f, infiniteRepeatable(tween((period * 500).toInt(), easing = androidx.compose.animation.core.FastOutSlowInEasing), RepeatMode.Reverse), label = "lift").value
    }
    val rise = with(LocalDensity.current) { 12.dp.toPx() }
    Box(
        Modifier
            .graphicsLayer { translationY = -rise * lift }
            .height(40.dp)
            .background(Color.White.copy(alpha = 0.1f), shape)
            .border(Borders.card, Color.White.copy(alpha = 0.2f), shape)
            .padding(horizontal = Spacing.s),
        contentAlignment = Alignment.Center,
    ) {
        Text(lemma, style = Typography.secondary.copy(fontWeight = FontWeight.Bold), color = Color.White.copy(alpha = 0.7f), maxLines = 1)
    }
}

/** The 2028 issue's cover: the year's words on rings around Syllie, turning very slowly. */
@Composable
private fun YearSpinningRings(lemmas: List<String>) {
    val motion = LocalMotion.current
    val turn = if (motion.reduceMotion) 0f else {
        val transition = rememberInfiniteTransition(label = "rings")
        transition.animateFloat(0f, 360f, infiniteRepeatable(tween((MotionTokens.yearRingTurn * 1000).toInt(), easing = LinearEasing)), label = "turn").value
    }
    YearWordRings(
        lemmas = lemmas,
        color = Color.White.copy(alpha = 0.2f),
        fontSize = 9.dp,
        firstRadius = 96.dp,
        step = 22.dp,
        rings = 11,
        center = Offset(0.5f, 0.36f),
        modifier = Modifier.fillMaxSize().graphicsLayer {
            rotationZ = turn
            transformOrigin = TransformOrigin(0.5f, 0.36f)
        },
    )
}

/** iOS `YearWordRings`: words set letter by letter on concentric rings (the 2028 cover and its big stamp). */
@Composable
fun YearWordRings(
    lemmas: List<String>,
    color: Color,
    fontSize: Dp,
    firstRadius: Dp,
    step: Dp,
    rings: Int,
    modifier: Modifier = Modifier,
    center: Offset = Offset(0.5f, 0.5f),
) {
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = with(LocalDensity.current) { fontSize.toSp() }, fontWeight = FontWeight.Bold, color = color)
    val letters = remember(lemmas) { lemmas.joinToString(" · ") + " · " }
    Canvas(modifier.clearAndSetSemantics { }) {
        val origin = Offset(size.width * center.x, size.height * center.y)
        val advance = fontSize.toPx() * 0.62f
        val glyphs = HashMap<Char, TextLayoutResult>()
        for (ring in 0 until rings) {
            val radius = firstRadius.toPx() + ring * step.toPx()
            val count = (2 * PI * radius / advance).toInt()
            for (slot in 0 until count) {
                val letter = letters[(slot + ring * 7) % letters.length]
                val glyph = glyphs.getOrPut(letter) { measurer.measure("$letter", style) }
                val angle = slot.toDouble() / count * 2 * PI
                withTransform({
                    translate(origin.x + radius * sin(angle).toFloat(), origin.y - radius * cos(angle).toFloat())
                    rotate(Math.toDegrees(angle).toFloat(), pivot = Offset.Zero)
                }) {
                    drawText(glyph, topLeft = Offset(-glyph.size.width / 2f, -glyph.size.height / 2f))
                }
            }
        }
    }
}

// endregion

// region Vocabulary

@Composable
fun YearWordsPage(review: YearReview) {
    val isShown = rememberShown()
    YearPage(ground = SyllColors.blue50) {
        YearEyebrow(stringResource(R.string.vocabulary), isShown, SyllColors.blue700)
        Text(stringResource(R.string.new_words_this_year), Modifier.padding(top = Spacing.l).yearReveal(isShown, 0.15), style = Typography.sectionTitle)
        YearHero(review.newWords, isShown, Modifier.padding(top = Spacing.xs).yearReveal(isShown, 0.3), color = SyllColors.blue700)
        if (review.extraMeanings > 0) {
            Text(
                pluralStringResource(R.plurals.x_new_meanings_of_words_you_already_knew, review.extraMeanings, review.extraMeanings),
                Modifier.padding(top = Spacing.s).yearReveal(isShown, 1.5),
                style = Typography.body,
                color = SyllColors.bodyInk,
            )
        }
        Spacer(Modifier.weight(1f).defaultMinSize(minHeight = Spacing.l))
        YearMonthChart(review, isShown, Modifier.cardSurface().padding(Spacing.m).yearReveal(isShown, 0.5))
    }
}

/**
 * New words per month: twelve slots always, December of the year before first (the period's order), so a late start
 * reads as a start, not as little learning. The calendar years are named under the axis where they begin. The 2027
 * issue prints columns, the 2028 issue dots; both keep the data in Blue.
 */
@Composable
private fun YearMonthChart(review: YearReview, isShown: Boolean, modifier: Modifier) {
    val locale = appLocale()
    val maxWords = max(1, review.monthlyWords.filterNotNull().maxOrNull() ?: 1)
    // Zero-based, like the columns.
    val peak = review.peakMonth?.let { month -> (0 until 12).firstOrNull { review.period.month(it).monthValue == month } }
    // Words per dot: the smallest step that keeps the busiest month at 12 dots or fewer.
    val perDot = listOf(20, 50, 100, 200, 500).firstOrNull { maxWords <= it * 12 } ?: 1000
    val isDots = review.edition.monthChart == YearMonthChart.DOTS
    Column(modifier.semantics(mergeDescendants = true) { }, verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.new_words_per_month), Modifier.weight(1f), style = Typography.micro.copy(fontWeight = FontWeight.Bold), color = SyllColors.mutedInk)
            if (isDots) {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xxs), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).background(SyllColors.blue300, CircleShape))
                    Text(pluralStringResource(R.plurals.x_words_3, perDot, perDot), style = Typography.caption, color = SyllColors.mutedInk)
                }
            }
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxWidth().height(180.dp).clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(Spacing.xxs), verticalAlignment = Alignment.Bottom) {
                repeat(12) { month ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) {
                        val delay = 0.7 + month * 0.07
                        val words = review.monthlyWords[month]
                        val isPeak = month == peak
                        when {
                            words == null -> Unit
                            words == 0 -> Box(Modifier.fillMaxWidth().height(4.dp).background(SyllColors.ink200, CircleShape))
                            isDots -> Column(verticalArrangement = Arrangement.spacedBy(3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                val dots = kotlin.math.ceil(words.toDouble() / perDot).toInt()
                                // Bottom up: the first dot sits on the baseline.
                                repeat(dots) { dot ->
                                    val fromBottom = dots - 1 - dot
                                    Box(
                                        Modifier
                                            .size(11.dp)
                                            .yearReveal(isShown, delay + fromBottom * 0.03, YearRevealStyle.POP)
                                            .background(if (isPeak) SyllColors.blue500 else SyllColors.blue300, CircleShape),
                                    )
                                }
                            }
                            else -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                                if (isPeak) {
                                    Text(
                                        formatNumber(words),
                                        Modifier.yearReveal(isShown, delay + 0.5, YearRevealStyle.FADE),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = SyllColors.blue700,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(max(6f, 156f * words / maxWords).dp)
                                        .yearReveal(isShown, delay, YearRevealStyle.GROW)
                                        .background(if (isPeak) SyllColors.blue500 else SyllColors.blue300, RoundedCornerShape(6.dp)),
                                )
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                repeat(12) { column ->
                    Text(
                        "${review.period.month(column).monthValue}",
                        Modifier.weight(1f),
                        style = Typography.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = if (review.monthlyWords[column] == null) SyllColors.ink300 else SyllColors.mutedInk,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            // The calendar year under the first column and under every January after it, a rule before all but the first.
            Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                repeat(12) { column ->
                    val month = review.period.month(column)
                    Box(Modifier.weight(1f).height(12.dp), contentAlignment = if (column == 0) Alignment.Center else Alignment.CenterStart) {
                        if (column == 0 || month.monthValue == 1) {
                            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xxs), verticalAlignment = Alignment.CenterVertically) {
                                if (column > 0) Box(Modifier.width(2.dp).height(12.dp).background(SyllColors.ink200))
                                Text(
                                    "${month.year}",
                                    Modifier.wrapContentWidth(unbounded = true),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SyllColors.ink400,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        }
        review.busiestMonth?.let { busiest ->
            Text(
                stringResource(R.string.busiest_month_x, YearDay.monthName(busiest, review.year, locale)),
                Modifier.yearReveal(isShown, 1.9),
                style = Typography.secondary,
                color = SyllColors.bodyInk,
            )
        }
    }
}

// endregion

// region First and latest word

/**
 * The year as a ticket (ios_app docs/ui-mockup.html 11.3): from the first word to the latest, its distance in new
 * words and its length in days. A paper plane flies the route while the distance counts on the same curve.
 */
@Composable
fun YearFirstLatestPage(review: YearReview) {
    val isShown = rememberShown()
    val locale = appLocale()
    YearPage(ground = SyllColors.blue50) {
        YearEyebrow(stringResource(R.string.first_and_latest_word), isShown, SyllColors.blue700)
        val first = review.first ?: return@YearPage
        val latest = review.latest
        if (latest != null && review.newWords > 1) {
            Text(stringResource(R.string.where_you_started_and_where_you_are), Modifier.padding(top = Spacing.s).yearReveal(isShown, 0.1), style = Typography.sectionTitle)
            Spacer(Modifier.weight(1f).defaultMinSize(minHeight = Spacing.l))
            YearTicket(review, first, latest, isShown, Modifier.yearReveal(isShown, 0.2))
            Spacer(Modifier.weight(1f).defaultMinSize(minHeight = Spacing.l))
        } else {
            Text(stringResource(R.string.where_you_started), Modifier.padding(top = Spacing.s).yearReveal(isShown, 0.1), style = Typography.sectionTitle)
            Column(
                Modifier
                    .padding(top = Spacing.l)
                    .yearReveal(isShown, 0.2)
                    .cardSurface()
                    .padding(Spacing.l)
                    .semantics(mergeDescendants = true) { },
                verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
            ) {
                ShrinkingText(first.lemma, TextStyle(fontSize = 30.sp, fontWeight = FontWeight.ExtraBold))
                Text(listOfNotNull(first.meaning, YearDay.short(first.date, locale)).joinToString(" · "), style = Typography.body, color = SyllColors.mutedInk)
            }
        }
    }
}

@Composable
private fun YearTicket(review: YearReview, first: YearReview.Word, latest: YearReview.Word, isShown: Boolean, modifier: Modifier) {
    val locale = appLocale()
    var notchY by remember { mutableFloatStateOf(0f) }
    val flown = rememberYearProgress(isShown, MotionTokens.yearFlightDelay, MotionTokens.yearFlight)
    val arrival = MotionTokens.yearFlightDelay + MotionTokens.yearFlightDuration
    val days = review.daysBetweenFirstAndLatest
    val shape = remember(notchY) { TicketShape(notchY) }
    val label = stringResource(R.string.from_x_x_to_x_x, first.lemma, YearDay.short(first.date, locale), latest.lemma, YearDay.short(latest.date, locale))
    val value = stringResource(R.string.x_new_words, review.newWords) + ", " + pluralStringResource(R.plurals.x_days, days, days)
    Column(
        modifier
            .fillMaxWidth()
            .background(SyllColors.surface, shape)
            .drawBehind {
                drawOutline(shape.createOutline(size, layoutDirection, this), SyllColors.stroke, style = Stroke(Borders.card.toPx()))
                val inset = (TicketShape.NOTCH + Spacing.xxs).toPx()
                drawLine(
                    SyllColors.stroke,
                    Offset(inset, notchY),
                    Offset(size.width - inset, notchY),
                    Borders.card.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx())),
                )
            }
            .clearAndSetSemantics { contentDescription = "$label. $value" },
    ) {
        Column(
            Modifier
                .onGloballyPositioned { notchY = it.size.height.toFloat() }
                .padding(start = Spacing.l, end = Spacing.l, top = Spacing.l, bottom = Spacing.m),
            verticalArrangement = Arrangement.spacedBy(Spacing.l),
        ) {
            Row {
                Text("Syll · " + stringResource(R.string.journey_ticket).uppercase(), Modifier.weight(1f), style = ticketCaption, color = SyllColors.blue700)
                Text("${review.year}", style = ticketCaption, color = SyllColors.blue700)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalAlignment = Alignment.Top) {
                TicketPlace(first, stringResource(R.string.from_x, YearDay.short(first.date, locale)), Alignment.Start, Modifier.weight(1f))
                TicketPlace(latest, stringResource(R.string.to_x, YearDay.short(latest.date, locale)), Alignment.End, Modifier.weight(1f).yearReveal(isShown, arrival))
            }
            YearFlightRoute(flown, Modifier.fillMaxWidth().height(56.dp))
        }
        Row(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m), horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            TicketStat(stringResource(R.string.distance), Modifier.weight(1f)) {
                val shown = (flown * (review.newWords - 1) + 1).roundToInt()
                Box {
                    Text(stringResource(R.string.x_new_words, review.newWords), Modifier.alpha(0f), style = ticketStat, maxLines = 1)
                    Text(stringResource(R.string.x_new_words, shown), style = ticketStat, color = SyllColors.blue700, maxLines = 1)
                }
            }
            TicketStat(stringResource(R.string.duration), Modifier.weight(1f)) {
                Text(pluralStringResource(R.plurals.x_days, days, days), style = ticketStat, maxLines = 1)
            }
        }
    }
}

private val ticketCaption = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp)
private val ticketStat = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, fontFeatureSettings = "tnum")

@Composable
private fun TicketPlace(word: YearReview.Word, label: String, alignment: Alignment.Horizontal, modifier: Modifier) {
    Column(modifier, horizontalAlignment = alignment, verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
        Text(label.uppercase(), style = Typography.micro.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp), color = SyllColors.mutedInk, maxLines = 1)
        ShrinkingText(word.lemma, TextStyle(fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp))
        word.meaning?.let { Text(it, style = Typography.secondary, color = SyllColors.mutedInk, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
private fun TicketStat(caption: String, modifier: Modifier, value: @Composable () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
        Text(caption.uppercase(), style = Typography.micro.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp), color = SyllColors.mutedInk)
        value()
    }
}

/** A ticket: rounded corners and a half-round notch on each side where the stub tears off, at [notchY] px. */
private class TicketShape(private val notchY: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { Radii.card.toPx() }
        val n = with(density) { NOTCH.toPx() }
        val y = notchY.coerceIn(r + n, max(r + n, size.height - r - n))
        val path = Path().apply {
            moveTo(r, 0f)
            lineTo(size.width - r, 0f)
            arcTo(Rect(Offset(size.width - r, r), r), -90f, 90f, false)
            lineTo(size.width, y - n)
            arcTo(Rect(Offset(size.width, y), n), -90f, -180f, false)
            lineTo(size.width, size.height - r)
            arcTo(Rect(Offset(size.width - r, size.height - r), r), 0f, 90f, false)
            lineTo(r, size.height)
            arcTo(Rect(Offset(r, size.height - r), r), 90f, 90f, false)
            lineTo(0f, y + n)
            arcTo(Rect(Offset(0f, y), n), 90f, -180f, false)
            lineTo(0f, r)
            arcTo(Rect(Offset(r, r), r), 180f, 90f, false)
            close()
        }
        return Outline.Generic(path)
    }

    companion object {
        val NOTCH = 12.dp
    }
}

/** The route between the two words: a faint dashed line, the trail drawn behind the plane, the plane itself. */
@Composable
private fun YearFlightRoute(progress: Float, modifier: Modifier) {
    val direction = LocalYearPageDirection.current
    val plane = painterResource(R.drawable.plane_fly)
    val (tilt, lift) = attitude(progress)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Canvas(modifier.graphicsLayer { scaleX = if (direction == LayoutDirection.Rtl) -1f else 1f }.clearAndSetSemantics { }) {
            val y = size.height / 2
            val inset = 10.dp.toPx()
            val start = inset
            val end = size.width - inset
            val x = start + (end - start) * progress
            drawLine(SyllColors.blue200, Offset(start, y), Offset(end, y), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 7.dp.toPx())))
            if (x > start) {
                drawRoundRect(
                    Brush.horizontalGradient(listOf(SyllColors.blue300.copy(alpha = 0f), SyllColors.blue400), startX = start, endX = x),
                    Offset(start, y - 1.5.dp.toPx()),
                    Size(x - start, 3.dp.toPx()),
                    CornerRadius(1.5.dp.toPx()),
                )
            }
            drawCircle(SyllColors.blue600, 6.dp.toPx(), Offset(start, y))
            drawCircle(SyllColors.surface, 7.dp.toPx(), Offset(end, y))
            drawCircle(SyllColors.blue600, 5.5.dp.toPx(), Offset(end, y), style = Stroke(3.dp.toPx()))
            val w = 40.dp.toPx()
            val h = 32.dp.toPx()
            translate(x - w / 2, y - h / 2 + lift.dp.toPx()) {
                rotate(tilt, pivot = Offset(w / 2, h / 2)) {
                    with(plane) { draw(Size(w, h)) }
                }
            }
        }
    }
}

/** Nose up at takeoff, a little rocking in cruise, nose down to land: (tilt in degrees, lift in dp). */
private fun attitude(p: Float): Pair<Float, Float> {
    val keys = listOf(
        floatArrayOf(0f, -14f, 0f), floatArrayOf(0.15f, -5f, -3f), floatArrayOf(0.45f, 1f, 1f),
        floatArrayOf(0.7f, -1f, -2f), floatArrayOf(0.92f, 6f, 0f), floatArrayOf(1f, 0f, 0f),
    )
    val next = keys.indexOfFirst { it[0] >= p }
    if (next <= 0) return keys[0][1] to 0f
    val a = keys[next - 1]
    val b = keys[next]
    val t = (p - a[0]) / (b[0] - a[0])
    return (a[1] + (b[1] - a[1]) * t) to (a[2] + (b[2] - a[2]) * t)
}

// endregion

// region Topics

@Composable
fun YearTopicsPage(review: YearReview) {
    val isShown = rememberShown()
    val locale = appLocale()
    YearPage(ground = Color.White) {
        YearEyebrow(stringResource(R.string.topics), isShown)
        Text(
            pluralStringResource(R.plurals.you_explored_x_topics, review.topicCount, review.topicCount),
            Modifier.padding(top = Spacing.s).yearReveal(isShown, 0.15),
            style = Typography.sheetTitle,
        )
        TopicBubbles(review, isShown, Modifier.fillMaxWidth().height(252.dp).padding(top = Spacing.xs))
        Column(Modifier.padding(top = Spacing.s)) {
            review.topics.forEachIndexed { index, topic ->
                LegendRow(topic.tint, topic.title, topic.words, Modifier.yearReveal(isShown, 1.3 + index * 0.06))
            }
            if (review.otherTopics > 0) {
                LegendRow(SyllColors.ink200, pluralStringResource(R.plurals.x_other_topics, review.otherTopics, review.otherTopics), review.otherTopicWords, Modifier.yearReveal(isShown, 1.7))
            }
            if (review.ownWords > 0) {
                LegendRow(SyllColors.markCustom, stringResource(R.string.your_own_words), review.ownWords, Modifier.yearReveal(isShown, 1.75))
            }
        }
        if (review.finishedTopics.isNotEmpty()) {
            Row(
                Modifier.padding(top = Spacing.m).yearReveal(isShown, 1.9).semantics(mergeDescendants = true) { },
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SpotTile(Illustration.JAR, tile = 48.dp, artSize = 36.dp)
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                    Text(
                        pluralStringResource(R.plurals.finished_x_topics, review.finishedTopics.size, review.finishedTopics.size),
                        style = Typography.body.copy(fontWeight = FontWeight.Bold),
                    )
                    Text(
                        ListFormatter.getInstance(locale).format(review.finishedTopics.take(3)) + if (review.finishedTopics.size > 3) "…" else "",
                        style = Typography.secondary,
                        color = SyllColors.bodyInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Six slots designed on a 342 × 340 board, biggest first; one grey bubble gathers the rest. */
@Composable
private fun TopicBubbles(review: YearReview, isShown: Boolean, modifier: Modifier) {
    val slots = listOf(
        floatArrayOf(72f, 80f, 67f), floatArrayOf(206f, 74f, 63f), floatArrayOf(70f, 210f, 55f), floatArrayOf(188f, 196f, 50f),
        floatArrayOf(150f, 290f, 45f), floatArrayOf(296f, 170f, 43f),
    )
    val rest = floatArrayOf(262f, 282f, 30f)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(modifier.clearAndSetSemantics { }) {
            val scale = min(maxWidth.value / 342f, maxHeight.value / 340f)
            val inset = (maxWidth.value - 342f * scale) / 2
            val top = review.topics.firstOrNull()?.words ?: 1
            review.topics.forEachIndexed { index, topic ->
                val single = review.topics.size == 1
                val slot = if (single) floatArrayOf(171f, 170f, 72f) else slots[index]
                val radius = if (single) slot[2] else max(30f, min(slot[2], 67f * sqrt(topic.words.toFloat() / top)))
                Bubble(topic.tint, formatNumber(topic.words), radius * scale, Color.White, inset + slot[0] * scale, slot[1] * scale, Modifier.yearReveal(isShown, 0.3 + index * 0.14, YearRevealStyle.POP))
            }
            if (review.otherTopics > 0) {
                Bubble(
                    SyllColors.ink200, "+" + formatNumber(review.otherTopics), rest[2] * scale, SyllColors.ink700, inset + rest[0] * scale, rest[1] * scale,
                    Modifier.yearReveal(isShown, 0.3 + review.topics.size * 0.14, YearRevealStyle.POP),
                )
            }
        }
    }
}

@Composable
private fun Bubble(color: Color, text: String, radius: Float, ink: Color, x: Float, y: Float, modifier: Modifier) {
    Box(
        Modifier
            .offset(x = (x - radius).dp, y = (y - radius).dp)
            .size((radius * 2).dp)
            .then(modifier)
            .background(color, CircleShape)
            .padding(Spacing.xxs),
        contentAlignment = Alignment.Center,
    ) {
        ShrinkingText(text, TextStyle(fontSize = if (radius > 50) 22.sp else 16.sp, fontWeight = FontWeight.ExtraBold), color = ink, minScale = 0.6f)
    }
}

@Composable
private fun LegendRow(color: Color, title: String, words: Int, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().height(28.dp).semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(12.dp).background(color, CircleShape))
        Text(title, Modifier.weight(1f), style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(formatNumber(words), style = Typography.micro.copy(fontWeight = FontWeight.Bold), color = SyllColors.bodyInk)
    }
}

// endregion

// region Comeback word

/** The emotional page: each miss shakes the Coral tile, the last answer flips it Green and the page follows. */
@Composable
fun YearComebackPage(review: YearReview) {
    val comeback = review.comeback ?: return
    val motion = LocalMotion.current
    val sounds = LocalSoundEffects.current
    val locale = appLocale()
    val isShown = rememberShown()
    var shownMarks by remember { mutableIntStateOf(if (motion.reduceMotion) comeback.misses.size + 1 else 0) }
    var shakes by remember { mutableIntStateOf(0) }
    var isRemembered by remember { mutableStateOf(motion.reduceMotion) }
    val flip = remember { Animatable(0f) }

    // The misses one by one, then the flip. With reduced motion the page opens on its end state.
    LaunchedEffect(Unit) {
        if (motion.reduceMotion) return@LaunchedEffect
        repeat(comeback.misses.size) {
            delay(700)
            shownMarks += 1
            shakes += 1
        }
        delay(600)
        shownMarks += 1
        flip.animateTo(90f, tween((MotionTokens.yearFlipHalf * 1000).toInt(), easing = com.syll.designsystem.motion.Curves.easeIn))
        isRemembered = true
        sounds.playCorrect()
        flip.animateTo(0f, tween((MotionTokens.yearFlipHalf * 1000).toInt(), easing = com.syll.designsystem.motion.Curves.easeOut))
    }
    val ground by animateColorAsState(if (isRemembered) SyllColors.green50 else SyllColors.coral50, motion.animation(MotionTokens.yearFade), label = "ground")
    val forgotten = pluralStringResource(R.plurals.forgotten_x_times, comeback.misses.size, comeback.misses.size)

    YearPage(ground = ground) {
        YearEyebrow(stringResource(R.string.comeback_word), isShown)
        Column(
            Modifier.fillMaxWidth().weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.l, Alignment.CenterVertically),
        ) {
            val shape = RoundedCornerShape(Radii.card)
            Column(
                Modifier
                    .shake(shakes)
                    .graphicsLayer { rotationY = flip.value; cameraDistance = 12f * density }
                    .drawBehind {
                        drawRoundRect(
                            if (isRemembered) SyllColors.green200 else SyllColors.coral200,
                            Offset(0f, 5.dp.toPx()),
                            size,
                            CornerRadius(Radii.card.toPx()),
                        )
                    }
                    .background(if (isRemembered) SyllColors.green50 else SyllColors.coral50, shape)
                    .border(Borders.card, if (isRemembered) SyllColors.green500 else SyllColors.coral500, shape)
                    .padding(horizontal = Spacing.xl, vertical = Spacing.m)
                    .semantics(mergeDescendants = true) { },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
            ) {
                val ink = if (isRemembered) SyllColors.green800 else SyllColors.coral800
                ShrinkingText(comeback.lemma, TextStyle(fontSize = 40.sp, fontWeight = FontWeight.ExtraBold), color = ink)
                comeback.meaning?.let { Text(it, style = Typography.body.copy(fontWeight = FontWeight.SemiBold), color = ink.copy(alpha = 0.8f)) }
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(Modifier.clearAndSetSemantics { contentDescription = forgotten }, horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.Top) {
                    (comeback.misses + comeback.remembered).forEachIndexed { index, date ->
                        val isLast = index == comeback.misses.size
                        Column(Modifier.yearReveal(index < shownMarks, 0.0, YearRevealStyle.POP), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                            Box(Modifier.size(40.dp).background(if (isLast) SyllColors.green500 else SyllColors.coral500, CircleShape), contentAlignment = Alignment.Center) {
                                Icon(if (isLast) Icons.Outlined.Check else Icons.Outlined.Close, null, Modifier.size(20.dp), tint = Color.White)
                            }
                            Text(YearDay.short(date, locale), style = Typography.caption.copy(fontWeight = FontWeight.SemiBold), color = SyllColors.mutedInk)
                        }
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val big = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                Text(forgotten, Modifier.yearReveal(shownMarks >= comeback.misses.size, 0.2), style = big)
                Text(stringResource(R.string.now_you_remember_it), Modifier.yearReveal(isRemembered, 0.3), style = big, color = SyllColors.green700)
            }
            Text(
                stringResource(R.string.on_x_you_remembered_it, YearDay.short(comeback.remembered, locale)),
                Modifier.yearReveal(isRemembered, 0.7),
                style = Typography.body,
                color = SyllColors.bodyInk,
                textAlign = TextAlign.Center,
            )
        }
    }
}

// endregion

// region Review and mastery

/**
 * The reviewed words as a pile of review cards (ios_app docs/ui-mockup.html 11.6). The cards are the number: the hero
 * counts with them. The pile is capped, so 12,480 words keep the same shape.
 */
@Composable
fun YearReviewedPage(review: YearReview) {
    val isShown = rememberShown()
    val motion = LocalMotion.current
    val plan = remember(review) { YearPile.plan(review.reviewedWords) }
    val landed = (plan.lastOrNull()?.at ?: 0.0) + 0.3
    // Seconds since the page opened, until the last card lands; the hero is driven by time only.
    var elapsed by remember { mutableFloatStateOf(if (motion.reduceMotion) Float.POSITIVE_INFINITY else 0f) }
    LaunchedEffect(Unit) {
        if (motion.reduceMotion) return@LaunchedEffect
        val last = plan.lastOrNull()?.at ?: return@LaunchedEffect
        val start = withFrameNanos { it }
        while (elapsed < last) {
            elapsed = (withFrameNanos { it } - start) / 1e9f
        }
        elapsed = Float.POSITIVE_INFINITY
    }
    val mastered = rememberYearProgress(isShown, landed)

    YearPage(ground = SyllColors.green50) {
        YearEyebrow(stringResource(R.string.review), isShown, SyllColors.green800)
        Text(stringResource(R.string.words_you_reviewed), Modifier.padding(top = Spacing.l).yearReveal(isShown, 0.15), style = Typography.sectionTitle)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            YearCountUp(
                YearPile.count(elapsed.toDouble(), plan),
                review.reviewedWords,
                if (review.reviewedWords > 9_999) 79.dp else 88.dp,
                SyllColors.green700,
                Modifier.padding(top = Spacing.xs).yearReveal(isShown, 0.3),
                tracking = -3f,
            )
        }
        Text(
            pluralStringResource(R.plurals.in_x_reviews, review.reviews, review.reviews),
            Modifier.padding(top = Spacing.xs).yearReveal(isShown, 0.9),
            style = Typography.body,
            color = SyllColors.bodyInk,
        )
        Spacer(Modifier.weight(1f).defaultMinSize(minHeight = Spacing.m))
        YearCardPile(plan, review.lemmas, isShown)
        if (review.mastered > 0) {
            Row(
                Modifier.padding(top = Spacing.m).yearReveal(isShown, landed).cardSurface().padding(Spacing.m),
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                YearCountUp((review.mastered * mastered).roundToInt(), review.mastered, 40.dp, SyllColors.green700)
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                    Text(stringResource(R.string.words_mastered), style = Typography.body.copy(fontWeight = FontWeight.Bold))
                    Text(stringResource(R.string.as_of_today), style = Typography.micro, color = SyllColors.mutedInk)
                }
            }
        }
    }
}

private val PILE_CARD_WIDTH = 264.dp
private val PILE_CARD_HEIGHT = 156.dp
private val PILE_STEP = 2.5.dp

@Composable
private fun YearCardPile(plan: List<YearPile.Card>, lemmas: List<String>, isShown: Boolean) {
    val tilts = listOf(-3f, 2.5f, -1.5f, 3.5f, -2f, 1f)
    Box(Modifier.fillMaxWidth().clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Box(Modifier.width(PILE_CARD_WIDTH).height(PILE_CARD_HEIGHT + Spacing.l + PILE_STEP * plan.size), contentAlignment = Alignment.BottomCenter) {
            plan.forEachIndexed { index, card ->
                YearPileCard(
                    lemma = if (lemmas.isEmpty()) "" else lemmas[index % lemmas.size],
                    card = card,
                    isShown = isShown,
                    tilt = if (index == plan.lastIndex) 0f else tilts[index % tilts.size],
                    modifier = Modifier.offset(y = -PILE_STEP * index),
                )
            }
        }
    }
}

/** One review card (white, Green edge, like the review part's art) dealt onto the pile and left there. */
@Composable
private fun YearPileCard(lemma: String, card: YearPile.Card, isShown: Boolean, tilt: Float, modifier: Modifier) {
    val motion = LocalMotion.current
    val down = remember { Animatable(if (motion.reduceMotion) 1f else 0f) }
    LaunchedEffect(isShown) {
        if (!isShown || motion.reduceMotion || down.value >= 1f) return@LaunchedEffect
        val duration = if (card.isSlow) 0.6 else 0.26
        delay((max(0.0, card.at - duration * 0.8) * 1000).toLong())
        down.animateTo(1f, (if (card.isSlow) MotionTokens.yearDeal else MotionTokens.yearRiffle).spec())
    }
    val shape = RoundedCornerShape(Radii.card)
    val density = LocalDensity.current
    Column(
        modifier
            .graphicsLayer {
                val p = down.value
                rotationZ = -24f + (tilt + 24f) * p
                translationX = with(density) { 70.dp.toPx() } * (1f - p)
                translationY = with(density) { (-260).dp.toPx() } * (1f - p)
                alpha = p.coerceIn(0f, 1f)
            }
            .size(PILE_CARD_WIDTH, PILE_CARD_HEIGHT)
            .drawBehind { drawRoundRect(SyllColors.green400, Offset(0f, 6.dp.toPx()), size, CornerRadius(Radii.card.toPx())) }
            .background(SyllColors.surface, shape)
            .border(Borders.card, SyllColors.stroke, shape)
            .padding(vertical = Spacing.l),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().padding(horizontal = Spacing.l).height(6.dp).background(SyllColors.green400, CircleShape))
        Spacer(Modifier.weight(1f))
        ShrinkingText(lemma, TextStyle(fontSize = 30.sp, fontWeight = FontWeight.ExtraBold), Modifier.padding(horizontal = Spacing.m), color = SyllColors.green700)
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(84.dp, 8.dp).background(SyllColors.green200, CircleShape))
    }
}

// endregion

// region Rhythm

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun YearRhythmPage(review: YearReview) {
    val isShown = rememberShown()
    val motion = LocalMotion.current
    val sounds = LocalSoundEffects.current
    val locale = appLocale()
    val postmarkDelay = 0.6 + review.weeksStudied * MotionTokens.yearStampStagger + 0.3
    val goal = review.goalWeeks?.takeIf { it.reached > 0 }
    LaunchedEffect(Unit) {
        if (motion.reduceMotion || goal == null) return@LaunchedEffect
        delay((postmarkDelay * 1000).toLong())
        sounds.playCue("challenge_piece")
    }
    val weeksLabel = pluralStringResource(R.plurals.x_weeks_with_study, review.weeksStudied, review.weeksStudied)
    YearPage(ground = Color.White) {
        YearEyebrow(stringResource(R.string.rhythm), isShown)
        Text(stringResource(R.string.days_you_studied), Modifier.padding(top = Spacing.l).yearReveal(isShown, 0.1), style = Typography.sectionTitle)
        YearHero(review.studyDays, isShown, Modifier.padding(top = Spacing.xs).yearReveal(isShown, 0.15), delay = 0.15)
        Row(Modifier.padding(top = Spacing.xs).yearReveal(isShown, 0.4), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            val line = buildList {
                add(pluralStringResource(R.plurals.x_sessions, review.sessions, review.sessions))
                goal?.let { add(stringResource(R.string.weeks_on_goal_x_x, it.reached, it.total)) }
            }
            Text(line.joinToString(" · "), style = Typography.body, color = SyllColors.bodyInk)
        }
        Text(
            stringResource(R.string.each_stamp_is_a_week_you_studied),
            Modifier.padding(top = Spacing.l).yearReveal(isShown, 0.5),
            style = Typography.micro.copy(fontWeight = FontWeight.SemiBold),
            color = SyllColors.mutedInk,
        )
        Box(Modifier.padding(top = Spacing.s).clearAndSetSemantics { contentDescription = weeksLabel }) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                maxItemsInEachRow = 8,
            ) {
                repeat(review.weeksStudied) { week ->
                    YearWeekStamp(34.dp, Modifier.yearReveal(isShown, 0.6 + week * MotionTokens.yearStampStagger, YearRevealStyle.POP))
                }
            }
            goal?.let {
                com.syll.features.journey.Postmark(
                    Modifier.align(Alignment.BottomEnd).offset(x = Spacing.s, y = Spacing.xl).yearSlam(isShown, postmarkDelay),
                    word = pluralStringResource(R.plurals.x_weeks, it.reached, it.reached),
                    accessibilityText = stringResource(R.string.weeks_on_goal_x_x, it.reached, it.total),
                )
            }
        }
        Spacer(Modifier.weight(1f).defaultMinSize(minHeight = Spacing.m))
        review.busiestDay?.let { busiest ->
            Row(
                Modifier.yearReveal(isShown, postmarkDelay + 0.4).cardSurface().padding(Spacing.m).semantics(mergeDescendants = true) { },
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconBadge(Icons.Outlined.CalendarMonth, IconBadgeTone.ACCENT)
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                    Text(stringResource(R.string.busiest_day), style = Typography.micro, color = SyllColors.mutedInk)
                    Text(
                        YearDay.weekdayAndDay(busiest.date, locale) + " · " + pluralStringResource(R.plurals.x_sessions, busiest.sessions, busiest.sessions),
                        style = Typography.body.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }
        }
    }
}

// endregion

// region Time of day

@Composable
fun YearTimePage(review: YearReview) {
    val isShown = rememberShown()
    val locale = appLocale()
    val main = review.mainDayPart
    YearPage(ground = SyllColors.blue50) {
        YearEyebrow(stringResource(R.string.study_time), isShown, SyllColors.blue700)
        if (main != null) {
            val title = stringResource(
                when (main.part) {
                    YearReview.DayPart.MORNING -> R.string.you_mostly_study_in_the_morning
                    YearReview.DayPart.AFTERNOON -> R.string.you_mostly_study_in_the_afternoon
                    YearReview.DayPart.EVENING -> R.string.you_mostly_study_in_the_evening
                    YearReview.DayPart.NIGHT -> R.string.you_mostly_study_late_at_night
                },
            )
            Text(title, Modifier.padding(top = Spacing.l).yearReveal(isShown, 0.15), style = Typography.sheetTitle)
            TimeDial(review, main, isShown, title, Modifier.padding(top = Spacing.m).size(320.dp).align(Alignment.CenterHorizontally))
            review.busiestHour?.let { hour ->
                Text(
                    stringResource(R.string.most_sessions_start_at_x, YearDay.hour(hour, locale)),
                    Modifier.padding(top = Spacing.m).yearReveal(isShown, 2.4),
                    style = Typography.body,
                    color = SyllColors.bodyInk,
                )
            }
        }
    }
}

/** Midnight at the top, one bar per hour; the main part of the day in Blue 500. */
@Composable
private fun TimeDial(review: YearReview, main: YearReview.MainDayPart, isShown: Boolean, title: String, modifier: Modifier) {
    val locale = appLocale()
    val most = max(1, review.sessionsByHour.maxOrNull() ?: 1)
    val share = NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 0 }.format(main.share)
    // One clock for every bar: each grows over 0.6 s from its own start.
    val bars = rememberYearProgress(isShown, 0.3, MotionSpec.Tween(0.3 + 23 * 0.045 + 0.6, LinearEasing))
    val barsSeconds = bars * (0.3 + 23 * 0.045 + 0.6).toFloat()
    val hand = rememberYearProgress(isShown, 1.5, MotionSpec.Tween(1.6, androidx.compose.animation.core.CubicBezierEasing(0.4f, 0f, 0.2f, 1f)))
    val measurer = rememberTextMeasurer()
    val labelStyle = Typography.caption.copy(fontWeight = FontWeight.SemiBold, color = SyllColors.mutedInk)
    val reduce = LocalMotion.current.reduceMotion
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(modifier.clearAndSetSemantics { contentDescription = "$title, $share" }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2, size.height / 2)
                drawCircle(SyllColors.blue100, 138.dp.toPx(), c, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 6.dp.toPx()))))
                for (hour in 0 until 24) {
                    val sessions = review.sessionsByHour[hour]
                    if (sessions <= 0) continue
                    val grow = if (reduce) 1f else ((barsSeconds - hour * 0.045f) / 0.6f).coerceIn(0f, 1f).let { 1f - (1f - it) * (1f - it) }
                    val length = (8f + 58f * sessions / most) * grow
                    if (length <= 0f) continue
                    rotate(hour * 15f, c) {
                        val w = 9.dp.toPx()
                        drawRoundRect(
                            if (hour in main.part.hours) SyllColors.blue500 else SyllColors.blue200,
                            Offset(c.x - w / 2, c.y - (62.dp.toPx() + length.dp.toPx())),
                            Size(w, length.dp.toPx()),
                            CornerRadius(w / 2),
                        )
                    }
                }
                for (hour in listOf(0, 6, 12, 18)) {
                    val label = measurer.measure("${hour}h", labelStyle)
                    val angle = hour * PI / 12
                    val x = c.x + 150.dp.toPx() * sin(angle).toFloat()
                    val y = c.y - 150.dp.toPx() * cos(angle).toFloat()
                    drawText(label, topLeft = Offset(x - label.size.width / 2f, y - label.size.height / 2f))
                }
                rotate((review.busiestHour ?: 0) * 15f * hand, c) {
                    val dot = Offset(c.x, c.y - 138.dp.toPx())
                    drawCircle(Color.White, 8.dp.toPx(), dot)
                    drawCircle(SyllColors.sun500, 6.5.dp.toPx(), dot)
                }
            }
            Column(Modifier.yearReveal(isShown, 1.2, YearRevealStyle.FADE), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                Text(share, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, color = SyllColors.blue700)
                Text("${main.part.hours.first()}–${main.part.hours.last() + 1}h", style = Typography.micro, color = SyllColors.bodyInk)
            }
        }
    }
}

// endregion

// region Speaking

@Composable
fun YearSpeakingPage(review: YearReview) {
    val speaking = review.speaking ?: return
    val isShown = rememberShown()
    val motion = LocalMotion.current
    val score = rememberYearProgress(isShown, 1.7)
    val breath = if (motion.reduceMotion) null else rememberInfiniteTransition(label = "breathing")
    YearPage(ground = SyllColors.green50) {
        YearEyebrow(stringResource(R.string.speaking), isShown, SyllColors.green800)
        Box(
            Modifier.padding(top = Spacing.l).size(140.dp).align(Alignment.CenterHorizontally).yearReveal(isShown, 0.1, YearRevealStyle.POP),
            contentAlignment = Alignment.Center,
        ) {
            if (breath != null) {
                repeat(2) { ring ->
                    val t by breath.animateFloat(
                        0f, 1f,
                        infiniteRepeatable(tween(2000, easing = com.syll.designsystem.motion.Curves.easeOut), initialStartOffset = androidx.compose.animation.core.StartOffset(ring * 1000)),
                        label = "ring$ring",
                    )
                    Box(Modifier.fillMaxSize().graphicsLayer { scaleX = 0.8f + 0.8f * t; scaleY = 0.8f + 0.8f * t; alpha = 0.7f * (1f - t) }.background(SyllColors.green200, CircleShape))
                }
            }
            Box(Modifier.size(124.dp).background(Color.White, CircleShape))
            Image(painterResource(R.drawable.mic_spot), null, Modifier.size(84.dp))
        }
        Text(
            stringResource(R.string.words_you_practised_aloud),
            Modifier.fillMaxWidth().padding(top = Spacing.l).yearReveal(isShown, 0.5),
            style = Typography.sectionTitle,
            textAlign = TextAlign.Center,
        )
        YearHero(speaking.words, isShown, Modifier.fillMaxWidth().yearReveal(isShown, 0.6), delay = 0.6, color = SyllColors.green700, size = 72.dp, alignment = Alignment.Center)
        if (speaking.fluent > 0) {
            Row(
                Modifier
                    .padding(top = Spacing.s)
                    .align(Alignment.CenterHorizontally)
                    .yearReveal(isShown, 1.3)
                    .defaultMinSize(minHeight = 32.dp)
                    .background(Color.White, CircleShape)
                    .padding(horizontal = Spacing.s),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Check, null, Modifier.size(16.dp), tint = SyllColors.green800)
                Text(pluralStringResource(R.plurals.x_spoken_fluently, speaking.fluent, speaking.fluent), style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold), color = SyllColors.green800)
            }
        }
        Spacer(Modifier.weight(1f).defaultMinSize(minHeight = Spacing.m))
        speaking.best?.let { best ->
            Row(
                Modifier.yearReveal(isShown, 1.7).cardSurface().padding(Spacing.m).semantics(mergeDescendants = true) { },
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(58.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stroke = 6.dp.toPx()
                        val inset = stroke / 2
                        val arc = Size(size.width - stroke, size.height - stroke)
                        drawArc(SyllColors.ink100, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
                        drawArc(SyllColors.green500, -90f, 360f * best.score / 100f * score, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
                    }
                    YearCountUp((best.score * score).roundToInt(), best.score, 18.dp, SyllColors.green700, alignment = Alignment.Center)
                }
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                    Text(stringResource(R.string.your_best_score), style = Typography.micro, color = SyllColors.mutedInk)
                    Text(best.lemma, style = Typography.statSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// endregion

// region Effort

@Composable
fun YearEffortPage(review: YearReview) {
    val effort = review.effort ?: return
    val isShown = rememberShown()
    val locale = appLocale()
    YearPage(ground = SyllColors.sun400, foreground = SyllColors.sun900) {
        YearEyebrow(stringResource(R.string.effort), isShown, SyllColors.sun900.copy(alpha = 0.7f))
        Text(stringResource(R.string.lp_earned_this_year), Modifier.padding(top = Spacing.l).yearReveal(isShown, 0.15), style = Typography.sectionTitle)
        Row(Modifier.padding(top = Spacing.xs).yearReveal(isShown, 0.3), horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalAlignment = Alignment.Bottom) {
            YearHero(effort.lp, isShown, color = SyllColors.sun900, size = 84.dp)
            Text("LP", Modifier.padding(bottom = Spacing.s), fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        }
        if (effort.bestWeekStart != null && effort.bestWeekLp != null) {
            Text(
                stringResource(R.string.best_week_x_x_lp, YearDay.short(effort.bestWeekStart!!, locale), effort.bestWeekLp!!),
                Modifier.padding(top = Spacing.xs).yearReveal(isShown, 1.0),
                style = Typography.body,
                color = SyllColors.sun900.copy(alpha = 0.8f),
            )
        }
        Spacer(Modifier.weight(1f).defaultMinSize(minHeight = Spacing.m))
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            val level = effort.tierLevel
            if (level != null && level > 0) {
                EffortCard(stringResource(R.string.new_tier_this_year), stringResource((effort.tierKey ?: TierKey.UNKNOWN).nameRes), Modifier.yearReveal(isShown, 1.4)) {
                    Image(painterResource(Illustration.tierBadge(level, effort.tierKey).drawable), null, Modifier.size(64.dp).yearReveal(isShown, 1.6, YearRevealStyle.POP))
                }
            }
            effort.rank?.let { rank ->
                EffortCard(
                    stringResource(R.string.best_weekly_rank_x, YearDay.short(rank.weekStart, locale)),
                    stringResource(R.string.rank_x_of_x, rank.rank, rank.listed),
                    Modifier.yearReveal(isShown, 1.9),
                ) {
                    Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                        Image(painterResource(R.drawable.trophy_small), null, Modifier.size(56.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun EffortCard(caption: String, value: String, modifier: Modifier, art: @Composable () -> Unit) {
    Row(
        modifier.cardSurface().padding(Spacing.m).semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        art()
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            Text(caption, style = Typography.micro, color = SyllColors.mutedInk)
            Text(value, style = Typography.statSmall, color = SyllColors.ink, maxLines = 2)
        }
    }
}

// endregion

// region Puzzle

@Composable
fun YearPuzzlePage(review: YearReview) {
    val puzzle = review.puzzle ?: return
    val isShown = rememberShown()
    YearPage(ground = SyllColors.galleryWall) {
        YearEyebrow(stringResource(R.string.puzzle), isShown)
        // Nothing finished yet: the pieces are the number, and no empty wall.
        Text(
            stringResource(if (puzzle.completed > 0) R.string.pictures_completed_this_year else R.string.pieces_placed_this_year),
            Modifier.padding(top = Spacing.l).yearReveal(isShown, 0.1),
            style = Typography.sectionTitle,
        )
        YearHero(if (puzzle.completed > 0) puzzle.completed else puzzle.pieces, isShown, Modifier.yearReveal(isShown, 0.15), delay = 0.15, size = 72.dp)
        if (puzzle.completed > 0) {
            Text(
                pluralStringResource(R.plurals.x_pieces_placed, puzzle.pieces, puzzle.pieces),
                Modifier.yearReveal(isShown, 0.3),
                style = Typography.body,
                color = SyllColors.bodyInk,
            )
        }
        if (puzzle.pictures.isNotEmpty()) {
            PuzzleWall(puzzle.pictures, isShown, Modifier.padding(top = Spacing.l).fillMaxWidth().weight(1f).clearAndSetSemantics { })
        }
    }
}

/**
 * Every picture of the year, each on its nail: a year's set is about 12, so they all hang. The fewest columns (2–6)
 * whose rows still fit the wall: the pictures as large as the space allows.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PuzzleWall(pictures: List<PuzzleArt>, isShown: Boolean, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        val nail = 8.dp + Spacing.xxs
        var columns = 6
        var cell = (maxWidth - Spacing.s * 5) / 6
        for (candidate in 2..6) {
            val side = (maxWidth - Spacing.s * (candidate - 1)) / candidate
            val rows = (pictures.size + candidate - 1) / candidate
            val height = (side + nail) * rows + Spacing.m * max(0, rows - 1)
            if (height <= maxHeight) {
                columns = candidate
                cell = side
                break
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.m), maxItemsInEachRow = columns) {
            pictures.forEachIndexed { index, art ->
                HangingFrame(art, cell, index, isShown)
            }
        }
    }
}

/** A small gallery frame on a nail: the moulding and mat of the gallery wall, at thumbnail size. */
@Composable
private fun HangingFrame(art: PuzzleArt, cell: Dp, index: Int, isShown: Boolean) {
    val motion = LocalMotion.current
    val hung = remember { Animatable(if (motion.reduceMotion) 1f else 0f) }
    LaunchedEffect(isShown) {
        if (!isShown || motion.reduceMotion) return@LaunchedEffect
        delay(((0.4 + index * 0.12) * 1000).toLong())
        hung.animateTo(1f, MotionTokens.yearHang.spec())
    }
    val density = LocalDensity.current
    Column(
        Modifier
            .width(cell)
            .graphicsLayer {
                val p = hung.value
                rotationZ = -14f * (1f - p)
                translationY = with(density) { (-140).dp.toPx() } * (1f - p)
                alpha = p.coerceIn(0f, 1f)
                transformOrigin = TransformOrigin(0.5f, 0f)
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
    ) {
        Box(Modifier.size(8.dp).background(SyllColors.ink700, CircleShape))
        PuzzlePainting(
            art,
            max(16f, (cell - 20.dp).value).dp,
            Modifier
                .shadow(8.dp, RoundedCornerShape(0.dp), clip = false, ambientColor = SyllColors.galleryShadow, spotColor = SyllColors.galleryShadow)
                .background(Brush.linearGradient(listOf(SyllColors.galleryMouldingTop, SyllColors.galleryMoulding, SyllColors.galleryMouldingBottom)))
                .padding(4.dp)
                .background(SyllColors.galleryMat)
                .padding(6.dp),
        )
    }
}

// endregion
