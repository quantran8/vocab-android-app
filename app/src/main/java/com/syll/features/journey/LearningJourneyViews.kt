package com.syll.features.journey

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.draw.scale
import com.syll.designsystem.components.Eyebrow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.syll.R
import com.syll.app.LocalLearningJourneyStore
import com.syll.app.text
import com.syll.designsystem.components.CardDivider
import com.syll.designsystem.components.IconBadge
import com.syll.designsystem.components.IconBadgeTone
import com.syll.designsystem.components.PageScaffold
import com.syll.designsystem.components.SecondaryButton
import com.syll.designsystem.components.SectionTitle
import com.syll.designsystem.components.SkeletonLine
import com.syll.designsystem.components.StatusPill
import com.syll.designsystem.components.StatusPillTone
import com.syll.designsystem.components.TextLink
import com.syll.designsystem.components.cardSurface
import com.syll.designsystem.components.pressScaleClickable
import com.syll.designsystem.components.skeletonAccessibility
import com.syll.designsystem.components.skeletonSweep
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.journey.JourneyPeriod
import com.syll.domain.journey.LearningJourney
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.heading
import kotlinx.coroutines.coroutineScope
import com.syll.features.words.WordDetailSheet
import com.syll.domain.journey.JourneyWord
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.tokens.Radii
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.Role
import com.syll.designsystem.components.SymbolIcons
import com.syll.designsystem.tokens.Borders

// iOS `LearningJourneyCard` / `LearningJourneyView` (backend FRONTEND_FLOW §17). History only: these start nothing.

/**
 * iOS `LearningJourneyCard`: Home's journey block, after "Learning" (docs/ui-mockup.html, 1.1). This week's study
 * days as a stamp card, then its new words. "See details" (and the whole card) opens the journey page. A
 * failed load shows a retry line and never zeros.
 */
@Composable
fun LearningJourneyCard(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val journey = LocalLearningJourneyStore.current
    val scope = rememberCoroutineScope()
    Column(modifier) {
        val summary = journey.summary
        SectionTitle(stringResource(R.string.your_journey)) {
            if (summary != null) TextLink(stringResource(R.string.see_details), onClick = onOpen)
        }
        when {
            summary != null -> Column(Modifier.fillMaxWidth().cardSurface().pressScaleClickable(onClick = onOpen)) {
                if (summary.hasHistory) {
                    StudyDaysBlock(summary.week)
                    CardDivider()
                    NewWordsBlock(summary.week)
                } else {
                    EmptyJourneyRow()
                }
                if (journey.summaryLoad is LearningJourneyStore.Load.Failed) {
                    Text(
                        stringResource(R.string.not_up_to_date),
                        style = Typography.micro,
                        color = SyllColors.mutedInk,
                        modifier = Modifier.padding(start = Spacing.m, end = Spacing.m, bottom = Spacing.s),
                    )
                }
            }
            journey.summaryLoad is LearningJourneyStore.Load.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.couldn_t_load_your_journey), style = Typography.secondary, color = SyllColors.mutedInk)
                Spacer(Modifier.width(Spacing.xs))
                TextLink(stringResource(R.string.try_again_2), onClick = { scope.launch { journey.refreshSummary(force = true) } })
            }
            else -> JourneyCardSkeleton()
        }
    }
}

@Composable
private fun JourneyCardSkeleton() {
    Column(Modifier.cardSurface().skeletonSweep().skeletonAccessibility()) {
        Column(Modifier.padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                SkeletonLine(Typography.eyebrow, 152.dp)
                SkeletonLine(Typography.screenTitle.copy(fontWeight = FontWeight.ExtraBold), 112.dp)
            }
            StampRow(3) { _, width -> EmptyStampSlot(width) }
        }
        CardDivider()
        Column(Modifier.padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            SkeletonLine(Typography.emphasis, 96.dp)
            SkeletonLine(Typography.secondary)
        }
    }
}

/** The week (it dates the whole card), "2/3 study days", and the stamps that are that count. */
@Composable
private fun StudyDaysBlock(week: LearningJourney.Week) {
    val goal = week.weeklySessionGoal
    val locale = appLocale()
    val summary = if (goal != null) {
        stringResource(R.string.x_of_x_study_days_this_week, week.activeDays, goal)
    } else {
        stringResource(R.string.x_study_days_this_week, week.activeDays)
    }
    val days = week.studiedDays.mapNotNull { it.localDate?.dayOfWeek?.getDisplayName(TextStyle.FULL, locale) }
    val label = if (days.isEmpty()) summary else stringResource(R.string.x_studied_on_x, summary, days.joinToString(", "))
    val figureStyle = Typography.screenTitle.copy(fontWeight = FontWeight.ExtraBold, fontFeatureSettings = "tnum")
    Box(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = label }) {
        Column(Modifier.fillMaxWidth().padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Column(
                Modifier.padding(end = if (week.goalReached) POSTMARK_SIZE * POSTMARK_SCALE else 0.dp),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Eyebrow("${stringResource(R.string.this_week)} · ${weekRange(week)}")
                if (goal != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        Text("${week.activeDays}/$goal", style = figureStyle, color = SyllColors.ink, modifier = Modifier.alignByBaseline())
                        Text(
                            stringResource(R.string.study_days_2),
                            style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold),
                            color = SyllColors.mutedInk,
                            modifier = Modifier.alignByBaseline(),
                        )
                    }
                } else {
                    Text(pluralStringResource(R.plurals.x_study_days, week.activeDays, week.activeDays), style = figureStyle, color = SyllColors.ink)
                }
            }
            StampCard(week)
        }
        if (week.goalReached) {
            Box(Modifier.align(Alignment.TopEnd).padding(Spacing.s).size(POSTMARK_SIZE * POSTMARK_SCALE), contentAlignment = Alignment.Center) {
                Postmark(Modifier.wrapContentSize(unbounded = true).scale(POSTMARK_SCALE))
            }
        }
    }
}

/** "+24 new words", then the newest words by name so the number says what it is made of. */
@Composable
private fun NewWordsBlock(week: LearningJourney.Week) {
    val words = week.recentWords.orEmpty()
    val names = when {
        words.isEmpty() -> null
        week.otherNewWords > 0 -> stringResource(R.string.x_and_x_more, words.joinToString(", ") { it.lemma }, week.otherNewWords)
        else -> words.joinToString(", ") { it.lemma }
    }
    Column(Modifier.fillMaxWidth().padding(Spacing.m).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
        Text(
            if (week.newWords > 0) pluralStringResource(R.plurals.x_new_words_3, week.newWords, week.newWords) else stringResource(R.string.no_new_words_yet_2),
            style = Typography.emphasis.copy(fontFeatureSettings = "tnum"),
            color = SyllColors.ink,
        )
        names?.let { Text(it, style = Typography.secondary, color = SyllColors.mutedInk, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
}

/**
 * One stamp per day learned in as many slots as the goal: never the seven weekdays, so a planned day off is never a
 * miss. Stamps past the goal are green.
 */
@Composable
private fun StampCard(week: LearningJourney.Week) {
    val studied = week.studiedDays
    val goal = week.weeklySessionGoal ?: studied.size
    val locale = appLocale()
    StampRow(maxOf(goal, studied.size)) { index, width ->
        if (index < studied.size) {
            val label = studied[index].localDate?.dayOfWeek?.getDisplayName(TextStyle.SHORT, locale).orEmpty()
            Stamp(label, isBonus = index >= goal, index = index, width = width)
        } else {
            EmptyStampSlot(width)
        }
    }
}

/** Always one row: stamps share the width equally, up to their design size. */
@Composable
private fun StampRow(count: Int, slot: @Composable (index: Int, width: Dp) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = if (count == 0) STAMP_WIDTH else minOf(STAMP_WIDTH, (maxWidth - Spacing.xs * (count - 1)) / count)
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            repeat(count) { slot(it, width) }
        }
    }
}

private val STAMP_WIDTH = 56.dp
private val POSTMARK_SIZE = 72.dp
private const val POSTMARK_SCALE = 0.82f

@Composable
internal fun Stamp(label: String, isBonus: Boolean, index: Int, width: Dp, hole: Color = Color.White) {
    val motion = LocalMotion.current
    val fill = if (isBonus) SyllColors.green500 else SyllColors.blue500
    val tilts = listOf(-4f, 3f, -2f, 4f, -3f, 2f, -1f)
    Box(
        Modifier
            .size(width, width * 1.18f)
            // Pressed by hand: a slight alternating tilt. Upright with reduced motion.
            .rotate(if (motion.reduceMotion) 0f else tilts[index % tilts.size]),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            val radius = size.width / 18f
            val step = size.width / 7f
            drawRect(fill)
            // The perforations: half circles cut into every edge in the colour behind the stamp.
            var x = step / 2
            while (x < size.width) {
                drawCircle(hole, radius, Offset(x, 0f))
                drawCircle(hole, radius, Offset(x, size.height))
                x += step
            }
            var y = step / 2
            while (y < size.height) {
                drawCircle(hole, radius, Offset(0f, y))
                drawCircle(hole, radius, Offset(size.width, y))
                y += step
            }
            val inset = size.width / 9f
            drawRect(Color.White.copy(alpha = 0.55f), Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset), style = Stroke(1.2.dp.toPx()))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (label.isNotEmpty()) Text(label, color = Color.White, fontSize = (width.value * 0.25f).sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(width * 0.24f))
        }
    }
}

@Composable
private fun EmptyStampSlot(width: Dp) {
    val color = SyllColors.ink200
    Canvas(Modifier.size(width, width * 1.18f)) {
        drawRoundRect(
            color,
            cornerRadius = CornerRadius(4.dp.toPx()),
            style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))),
        )
    }
}

/** The round "reached" postmark struck over the stamps. Year in Review strikes the same mark with its own word and ink. */
@Composable
internal fun Postmark(
    modifier: Modifier = Modifier,
    word: String = stringResource(R.string.reached),
    ink: Color = SyllColors.green600,
    textInk: Color = SyllColors.green700,
    accessibilityText: String = stringResource(R.string.weekly_goal_reached),
) {
    Box(
        modifier
            .size(72.dp)
            .rotate(-12f)
            .border(2.5.dp, ink, CircleShape)
            .clearAndSetSemantics { contentDescription = accessibilityText },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("SYLL", color = textInk, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp)
            Text(word.uppercase(appLocale()), color = textInk, fontSize = 12.sp, fontWeight = FontWeight.Black, maxLines = 1)
        }
    }
}

@Composable
private fun EmptyJourneyRow() {
    Row(
        Modifier.fillMaxWidth().padding(Spacing.m).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(Icons.Outlined.Route, IconBadgeTone.ACCENT)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            Text(stringResource(R.string.your_journey_starts_with_one_word), style = Typography.secondary.copy(fontWeight = FontWeight.Bold), color = SyllColors.ink)
            Text(stringResource(R.string.finish_your_first_session_to_begin), style = Typography.micro, color = SyllColors.mutedInk)
        }
    }
}

@Composable
internal fun appLocale(): Locale = LocalConfiguration.current.locales[0]

@Composable
internal fun formatNumber(value: Int): String = NumberFormat.getIntegerInstance(appLocale()).format(value)

@Composable
internal fun longDate(day: String): String {
    val date = runCatching { LocalDate.parse(day) }.getOrNull() ?: return day
    return DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(appLocale()).format(date)
}

@Composable
private fun weekRange(week: LearningJourney.Week): String {
    val start = runCatching { LocalDate.parse(week.startDate) }.getOrNull() ?: return week.startDate
    val end = runCatching { LocalDate.parse(week.endDateExclusive) }.getOrNull()?.minusDays(1) ?: return week.startDate
    val day = DateTimeFormatter.ofPattern("d", appLocale())
    val dayMonth = DateTimeFormatter.ofPattern("d/M", appLocale())
    return if (start.month == end.month) "${day.format(start)}–${dayMonth.format(end)}" else "${dayMonth.format(start)}–${dayMonth.format(end)}"
}
