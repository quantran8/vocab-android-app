package com.syll.features.journey

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.EmojiEvents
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syll.R
import com.syll.app.LocalLearningJourneyStore
import com.syll.app.text
import com.syll.designsystem.components.CardDivider
import com.syll.designsystem.components.IconBadge
import com.syll.designsystem.components.IconBadgeTone
import com.syll.designsystem.components.PageScaffold
import com.syll.designsystem.components.SecondaryButton
import com.syll.designsystem.components.SectionTitle
import com.syll.designsystem.components.SkeletonBlock
import com.syll.designsystem.components.SkeletonLine
import com.syll.designsystem.components.cardSurface
import com.syll.designsystem.components.pressScaleClickable
import com.syll.designsystem.components.skeletonAccessibility
import com.syll.designsystem.components.skeletonSweep
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.tokens.Borders
import com.syll.designsystem.tokens.Radii
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.journey.JourneyBar
import com.syll.domain.journey.JourneyPeriod
import com.syll.domain.journey.JourneyScale
import com.syll.domain.journey.JourneyWord
import com.syll.domain.journey.LearningJourney
import com.syll.features.words.WordDetailSheet
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * iOS `LearningJourneyView`: pushed from Home's journey card (docs/ui-mockup.html, 7.1). The period control under
 * the title scopes the whole page: the vocabulary (total + one bar of new words per bucket), the period's newest words
 * as tiles (the whole list opens in [JourneyWordsSheet], 7.3), and three activity highlights. Every block keeps its
 * shape in Week, Month and All; nothing is drawn once per day or per topic (DESIGN_SYSTEM 3.11). History only.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LearningJourneyView(onBack: () -> Unit) {
    val journey = LocalLearningJourneyStore.current
    var period by rememberSaveable { mutableStateOf(JourneyPeriod.MONTH) }
    var isRefreshing by remember { mutableStateOf(false) }
    var isShowingWords by remember { mutableStateOf(false) }
    var openWord by remember { mutableStateOf<JourneyWord?>(null) }
    val scope = rememberCoroutineScope()
    val allWords = LearningJourneyStore.TopicWordsKey(period, null)
    LaunchedEffect(period) {
        journey.load(period)
        // The tiles are the first page of the sheet's list: the newest words come first.
        journey.loadTopicWords(allWords, force = true)
    }

    PageScaffold(title = stringResource(R.string.learning_journey), onBack = onBack) { padding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                scope.launch {
                    isRefreshing = true
                    journey.load(period, force = true)
                    journey.loadTopicWords(allWords, force = true)
                    isRefreshing = false
                }
            },
            modifier = Modifier.padding(padding),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.screenGutter)
                    .padding(bottom = Spacing.l),
            ) {
                val data = journey.periods[period]
                if (data != null && !data.hasHistory) {
                    EmptyJourneyCard(Modifier.padding(top = Spacing.s))
                    return@Column
                }
                PeriodControl(period, onChange = { period = it }, Modifier.padding(top = Spacing.xs))
                data?.historyAvailableFrom?.let { from ->
                    Text(
                        stringResource(R.string.tracking_since_x, longDate(from)),
                        style = Typography.micro,
                        color = SyllColors.mutedInk,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = Spacing.xs),
                    )
                }

                SectionTitle(stringResource(R.string.your_vocabulary), Modifier.padding(top = Spacing.xl))
                VocabularyCard(period, data, journey.periodLoads[period], onRetry = { scope.launch { journey.load(period, force = true) } })

                if (data != null) {
                    val total = data.period.newWords ?: 0
                    SectionTitle(stringResource(JourneyCopy.newWordsTitle(period)), Modifier.padding(top = Spacing.xl)) {
                        if (total > 0) {
                            Text(
                                "+${formatNumber(total)}",
                                style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                                color = SyllColors.mutedInk,
                            )
                        }
                    }
                    WordPreview(period, total, onOpenWord = { openWord = it }, onSeeAll = { isShowingWords = true })

                    SectionTitle(stringResource(JourneyCopy.activityTitle(period)), Modifier.padding(top = Spacing.xl))
                    JourneyActivityCard(period, data)
                } else if (journey.periodLoads[period] !is LearningJourneyStore.Load.Failed) {
                    SectionTitle(stringResource(JourneyCopy.newWordsTitle(period)), Modifier.padding(top = Spacing.xl))
                    Box(Modifier.cardSurface().padding(Spacing.m)) { JourneyTilesSkeleton() }

                    SectionTitle(stringResource(JourneyCopy.activityTitle(period)), Modifier.padding(top = Spacing.xl))
                    JourneyActivitySkeleton()
                }
            }
        }
    }
    if (isShowingWords) {
        journey.periods[period]?.let { data ->
            JourneyWordsSheet(
                period = period,
                total = data.period.newWords ?: 0,
                topics = data.period.newWordsByTopic.orEmpty(),
                onDismiss = { isShowingWords = false },
            )
        }
    }
    openWord?.let { word ->
        WordDetailSheet(wordId = word.wordId, lemma = word.lemma, ipa = null, onDismiss = { openWord = null })
    }
}

/** Week / Month / All time. iOS uses its segmented control; Android's is the Material segmented button row. */
@Composable
private fun PeriodControl(period: JourneyPeriod, onChange: (JourneyPeriod) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        val options = listOf(JourneyPeriod.WEEK to R.string.week, JourneyPeriod.MONTH to R.string.month, JourneyPeriod.ALL to R.string.all_time)
        options.forEachIndexed { index, (value, title) ->
            SegmentedButton(
                selected = period == value,
                onClick = { onChange(value) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = SyllColors.selectedSurface,
                    activeContentColor = SyllColors.selectedInk,
                    inactiveContainerColor = SyllColors.surface,
                    inactiveContentColor = SyllColors.ink,
                ),
            ) { Text(stringResource(title), style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold)) }
        }
    }
}

// Vocabulary

@Composable
private fun VocabularyCard(period: JourneyPeriod, data: LearningJourney?, load: LearningJourneyStore.Load?, onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth().cardSurface().padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        when {
            data != null -> Vocabulary(period, data.period)
            load is LearningJourneyStore.Load.Failed -> Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Text(load.message.text(), style = Typography.secondary, color = SyllColors.errorInk)
                SecondaryButton(stringResource(R.string.try_again_2), onClick = onRetry, icon = Icons.Filled.Refresh)
            }
            else -> JourneyVocabularySkeleton()
        }
    }
}

/** The whole vocabulary leads (it never goes down); the period's new words under it, then the bars. */
@Composable
private fun Vocabulary(period: JourneyPeriod, data: LearningJourney.Period) {
    Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
        data.wordsAtEnd?.let { end ->
            Text(
                stringResource(R.string.x_words, end),
                style = Typography.display.copy(fontFeatureSettings = "tnum", letterSpacing = Typography.tightTracking.sp),
                color = SyllColors.ink,
                maxLines = 1,
            )
        }
        val added = data.newWords ?: 0
        // Meanings learned in the period that weren't a word's first: exactly the new meanings of known words.
        val extraMeanings = maxOf(0, (data.newMeanings ?: added) - added)
        val words = if (added > 0) {
            pluralStringResource(JourneyCopy.newWordsLine(period), added, added)
        } else {
            stringResource(JourneyCopy.noNewWords(period))
        }
        val meanings = stringResource(R.string.x_new_meanings, extraMeanings)
        Text(
            when {
                extraMeanings > 0 && added > 0 -> "$words · $meanings"
                // "No new words this month yet." would read oddly before a count.
                extraMeanings > 0 -> meanings
                else -> words
            },
            style = Typography.secondary.copy(fontFeatureSettings = "tnum"),
            color = SyllColors.mutedInk,
        )
    }
    key(period) { JourneyBars(JourneyBar.make(data, period, appLocale())) }
}

/**
 * One bar of new words per bucket over a y-axis. Blue 300, the bucket in progress Blue 500; a tap on a column shows its
 * count in the band above the plot (Blue 700 bar), a second tap hides it. A bucket with nothing learned is a 4 dp Ink
 * 200 stub, a day still ahead only its label.
 */
@Composable
private fun JourneyBars(bars: List<JourneyBar>) {
    val motion = LocalMotion.current
    var selectedStart by remember { mutableStateOf<LocalDate?>(null) }
    val ticks = JourneyScale.ticks(bars.mapNotNull { it.words }.maxOrNull() ?: 0)
    val top = maxOf(ticks.last(), 1)
    val title = stringResource(R.string.new_words_per_period)
    Row(
        Modifier.fillMaxWidth().height(BARS_FRAME_HEIGHT).semantics { contentDescription = title },
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Box(Modifier.clearAndSetSemantics {}, contentAlignment = Alignment.TopEnd) {
            ticks.forEach { tick ->
                Text(
                    formatNumber(tick),
                    style = Typography.caption.copy(fontFeatureSettings = "tnum"),
                    color = SyllColors.mutedInk,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .offset(y = lineY(tick, top) - BAR_LABEL_HEIGHT / 2)
                        .height(BAR_LABEL_HEIGHT)
                        .wrapContentSize(unbounded = true),
                )
            }
        }
        Box(Modifier.weight(1f)) {
            ticks.forEach { tick ->
                Box(
                    Modifier
                        .offset(y = lineY(tick, top))
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(if (tick == 0) SyllColors.ink200 else SyllColors.ink100),
                )
            }
            Row(Modifier.fillMaxSize()) {
                bars.forEach { bar ->
                    val isSelected = bar.start == selectedStart
                    BarColumn(bar, top, isSelected, isDense = bars.size > 8, Modifier.weight(1f)) {
                        selectedStart = if (isSelected || bar.words == null) null else bar.start
                    }
                }
            }
            Crossfade(
                bars.indexOfFirst { it.start == selectedStart },
                animationSpec = motion.animation(MotionTokens.press),
                label = "barCallout",
            ) { index ->
                bars.getOrNull(index)?.let { BarCallout(it, center = (index + 0.5f) / bars.size) }
            }
        }
    }
}

/** Distance of a value's line from the top of the frame. */
private fun lineY(value: Int, top: Int): Dp = CALLOUT_BAND + BAR_HEIGHT * (1 - value.toFloat() / top)

@Composable
private fun BarColumn(bar: JourneyBar, top: Int, isSelected: Boolean, isDense: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val words = bar.words
    val value = pluralStringResource(R.plurals.x_words_2, words ?: 0, words ?: 0)
    val tap = Modifier.clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)
    Column(
        modifier.then(
            if (words == null) {
                Modifier.clearAndSetSemantics {}.then(tap)
            } else {
                tap.clearAndSetSemantics {
                    contentDescription = bar.title
                    stateDescription = value
                }
            },
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.fillMaxWidth().height(CALLOUT_BAND + BAR_HEIGHT), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.width(1.dp).weight(1f).background(if (isSelected) SyllColors.ink300 else Color.Transparent))
            val mark = Modifier.padding(horizontal = if (isDense) Spacing.xxs / 2 else Spacing.xxs).widthIn(max = 28.dp).fillMaxWidth()
            when (words) {
                null -> Unit
                0 -> Box(mark.height(4.dp).background(if (isSelected) SyllColors.ink400 else SyllColors.ink200, CircleShape))
                else -> Box(
                    mark
                        .height(maxOf(6.dp, BAR_HEIGHT * (words.toFloat() / top)))
                        .background(
                            when {
                                isSelected -> SyllColors.blue700
                                bar.isCurrent -> SyllColors.blue500
                                else -> SyllColors.blue300
                            },
                            RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp),
                        ),
                )
            }
        }
        Spacer(Modifier.height(Spacing.xxs))
        // Unbounded: a long label spills over its neighbours without widening the column.
        Text(
            bar.label,
            style = Typography.caption,
            color = SyllColors.mutedInk,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.height(BAR_LABEL_HEIGHT).wrapContentSize(unbounded = true),
        )
    }
}

/** "+40 words · 16–22/11", centred on its bar ([center] is a share of the width) and kept inside both edges. */
@Composable
private fun BarCallout(bar: JourneyBar, center: Float) {
    val count = bar.words ?: return
    val words = pluralStringResource(R.plurals.x_words_2, count, count)
    Layout(
        content = {
            Box(
                Modifier
                    .height(24.dp)
                    .background(SyllColors.ink800, RoundedCornerShape(Radii.badge))
                    .padding(horizontal = Spacing.xs),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(words) }
                        append(" · ${bar.title}")
                    },
                    style = Typography.caption.copy(fontFeatureSettings = "tnum"),
                    color = SyllColors.surface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
    ) { measurables, constraints ->
        val label = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val x = (constraints.maxWidth * center - label.width / 2f).toInt().coerceIn(0, constraints.maxWidth - label.width)
        layout(constraints.maxWidth, label.height) { label.placeRelative(x, 0) }
    }
}

private val BAR_HEIGHT = 112.dp
private val BAR_LABEL_HEIGHT = 16.dp
/** Always reserved, so the callout never covers a bar or moves the page. */
private val CALLOUT_BAND = 32.dp
private val BARS_FRAME_HEIGHT = CALLOUT_BAND + BAR_HEIGHT + Spacing.xxs + BAR_LABEL_HEIGHT

// Loading

@Composable
private fun JourneyVocabularySkeleton() {
    Column(Modifier.fillMaxWidth().skeletonSweep().skeletonAccessibility(), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            SkeletonLine(Typography.display, 176.dp)
            SkeletonLine(Typography.secondary, 208.dp)
        }
        Row(
            Modifier.fillMaxWidth().height(BARS_FRAME_HEIGHT),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalAlignment = Alignment.Bottom,
        ) {
            listOf(48.dp, 80.dp, 64.dp, 112.dp, 72.dp).forEach { height ->
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
                ) {
                    SkeletonBlock(height, width = 28.dp, radius = Radii.highlight)
                    SkeletonBlock(Spacing.s, width = 28.dp, radius = Spacing.xxs)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JourneyTilesSkeleton() {
    FlowRow(
        Modifier.fillMaxWidth().skeletonSweep().skeletonAccessibility(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        listOf(88.dp, 112.dp, 72.dp, 96.dp, 120.dp, 80.dp, 104.dp, 64.dp).forEach { width ->
            SkeletonBlock(32.dp + Spacing.tileDepth, width = width, radius = Radii.tile)
        }
    }
}

@Composable
private fun JourneyActivitySkeleton() {
    Column(Modifier.cardSurface().skeletonSweep().skeletonAccessibility()) {
        repeat(3) { index ->
            if (index > 0) CardDivider()
            Row(
                Modifier.fillMaxWidth().padding(Spacing.m),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkeletonBlock(44.dp, width = 48.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                    SkeletonLine(Typography.wordClass, 160.dp)
                    SkeletonLine(Typography.secondary, 112.dp)
                }
            }
        }
    }
}

// New words

/**
 * The newest words as tiles (word only); "+N" and "See all N words" when there are more, "See meanings" when every
 * word is already on the card: the sheet is where the meanings are.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordPreview(period: JourneyPeriod, total: Int, onOpenWord: (JourneyWord) -> Unit, onSeeAll: () -> Unit) {
    val journey = LocalLearningJourneyStore.current
    val key = LearningJourneyStore.TopicWordsKey(period, null)
    val words = journey.topicWords[key].orEmpty().take(LearningJourneyStore.PREVIEW_WORDS)
    if (total == 0) {
        Text(
            stringResource(JourneyCopy.noNewWords(period)),
            style = Typography.secondary,
            color = SyllColors.mutedInk,
            modifier = Modifier.fillMaxWidth().cardSurface().padding(Spacing.m),
        )
        return
    }
    val more = maxOf(0, total - words.size)
    Column(Modifier.fillMaxWidth().cardSurface()) {
        Box(Modifier.fillMaxWidth().padding(Spacing.m)) {
            when {
                words.isNotEmpty() -> FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    words.forEach { word -> WordTile(word.lemma, Modifier.pressScaleClickable { onOpenWord(word) }) }
                    if (more > 0) {
                        val label = pluralStringResource(R.plurals.x_more_words, more, more)
                        Box(
                            Modifier
                                .padding(bottom = Spacing.tileDepth)
                                .defaultMinSize(minHeight = 32.dp)
                                .background(SyllColors.ink100, RoundedCornerShape(Radii.tile))
                                .padding(horizontal = Spacing.s)
                                .clearAndSetSemantics { contentDescription = label },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("+${formatNumber(more)}", style = Typography.tile.copy(fontFeatureSettings = "tnum"), color = SyllColors.ink600)
                        }
                    }
                }
                journey.topicWordLoads[key] is LearningJourneyStore.Load.Failed ->
                    Text(stringResource(R.string.couldn_t_load), style = Typography.secondary, color = SyllColors.mutedInk)
                else -> JourneyTilesSkeleton()
            }
        }
        CardDivider()
        Row(
            Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = Spacing.fieldHeight)
                .pressScaleClickable(role = Role.Button, onClick = onSeeAll),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xxs, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (more > 0) pluralStringResource(R.plurals.see_all_x_words, total, total) else stringResource(R.string.see_meanings),
                style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold),
                color = SyllColors.link,
            )
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = SyllColors.link, modifier = Modifier.size(18.dp))
        }
    }
}

/** iOS `WordTileLabel`: the practice word tile's look (2 dp Ink 200 border, depth edge), the word only. */
@Composable
internal fun WordTile(lemma: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(Radii.tile)
    Box(modifier.padding(bottom = Spacing.tileDepth)) {
        // The depth edge, as the practice word tile draws it.
        Box(Modifier.matchParentSize().offset(y = Spacing.tileDepth).background(SyllColors.ink200, shape))
        Box(
            Modifier
                .defaultMinSize(minHeight = 32.dp)
                .background(SyllColors.surface, shape)
                .border(Borders.card, SyllColors.ink200, shape)
                .padding(horizontal = Spacing.s),
            contentAlignment = Alignment.Center,
        ) {
            Text(lemma, style = Typography.tile, color = SyllColors.ink, maxLines = 1)
        }
    }
}

// Activity

private class ActivityRow(val art: @Composable () -> Unit, val title: String, val detail: String?)

/**
 * Three highlights, each a small piece of art and one sentence; a row with nothing to say is left out, and with nothing
 * at all one quiet line stands in. Numbers sit in the sentence, so 4–5 digits never overflow a tile.
 */
@Composable
private fun JourneyActivityCard(period: JourneyPeriod, data: LearningJourney) {
    val p = data.period
    val rows = buildList {
        val days = p.activeDays
        if (days != null && days > 0) {
            add(ActivityRow({ DaysArt() }, pluralStringResource(R.plurals.x_days_learned, days, days), goalLine(period, data)))
        }
        val peak = p.peakDay
        val typical = p.typicalDaySessions
        if (peak != null && typical != null && peak.sessions > typical) {
            add(ActivityRow({ TrophyArt() }, pluralStringResource(R.plurals.busiest_day_x_sessions, peak.sessions, peak.sessions), longDate(peak.date)))
        }
        val reviewed = p.reviewedWords
        if (reviewed != null && reviewed > 0) {
            val sessions = p.studySessions ?: p.completedSessions
            add(
                ActivityRow(
                    { ReviewArt() },
                    pluralStringResource(R.plurals.reviewed_x_words, reviewed, reviewed),
                    sessions?.let { pluralStringResource(R.plurals.in_x_sessions, it, it) },
                ),
            )
        }
    }
    if (rows.isEmpty()) {
        Text(
            stringResource(JourneyCopy.noActivity(period)),
            style = Typography.secondary,
            color = SyllColors.mutedInk,
            modifier = Modifier.fillMaxWidth().cardSurface().padding(Spacing.m),
        )
        return
    }
    Column(Modifier.fillMaxWidth().cardSurface()) {
        rows.forEachIndexed { index, row ->
            if (index > 0) CardDivider()
            Row(
                Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {}
                    .padding(horizontal = Spacing.m, vertical = Spacing.m),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(48.dp, 44.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) { row.art() }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                    Text(row.title, style = Typography.wordClass.copy(fontFeatureSettings = "tnum"), color = SyllColors.ink)
                    row.detail?.let { Text(it, style = Typography.secondary.copy(fontFeatureSettings = "tnum"), color = SyllColors.mutedInk) }
                }
            }
        }
    }
}

/** Weeks on the study-day goal; the week itself counts its days. Nothing without a goal. */
@Composable
private fun goalLine(period: JourneyPeriod, data: LearningJourney): String? {
    if (period == JourneyPeriod.WEEK) {
        val goal = data.week.weeklySessionGoal?.takeIf { it > 0 } ?: return null
        return stringResource(R.string.x_x_goal_days, data.week.activeDays, goal)
    }
    val weeks = data.period.goalWeeks?.takeIf { it.total > 0 } ?: return null
    return stringResource(R.string.x_x_weeks_on_goal, weeks.reached, weeks.total)
}

/** Days learned: Home's stamp, two of them, small and tilted, on white. */
@Composable
private fun DaysArt() {
    Box(Modifier.size(48.dp, 44.dp)) {
        Box(Modifier.align(Alignment.BottomStart).alpha(0.5f)) { Stamp("", isBonus = false, index = 1, width = 26.dp, hole = SyllColors.surface) }
        Box(Modifier.align(Alignment.BottomStart).offset(x = 16.dp, y = (-3).dp)) {
            Stamp("", isBonus = false, index = 0, width = 30.dp, hole = SyllColors.surface)
        }
    }
}

/** Busiest day: a cup in Sun. */
@Composable
private fun TrophyArt() {
    Box(contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.EmojiEvents, null, tint = SyllColors.sun400, modifier = Modifier.size(34.dp))
        Icon(Icons.Outlined.EmojiEvents, null, tint = SyllColors.sun700, modifier = Modifier.size(34.dp))
    }
}

/** Reviews: a meaning card on a loop of two arrows, in Green (drawn on a 50 × 44 grid). */
@Composable
private fun ReviewArt() {
    val arrow = SyllColors.green400
    val card = SyllColors.green50
    val ink = SyllColors.green700
    Canvas(Modifier.size(50.dp, 44.dp)) {
        val u = size.width / 50f
        fun p(x: Float, y: Float) = Offset(x * u, y * u)
        val round = Stroke(width = 3 * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        // Two arcs of radius 17 round the card, each ending in an arrowhead.
        val upper = Rect(p(25f - 17f, 24.6f - 17f), p(25f + 17f, 24.6f + 17f))
        val lower = Rect(p(25f - 17f, 21.4f - 17f), p(25f + 17f, 21.4f + 17f))
        drawArc(arrow, startAngle = 182f, sweepAngle = 143.6f, useCenter = false, topLeft = upper.topLeft, size = upper.size, style = round)
        drawArc(arrow, startAngle = 2f, sweepAngle = 143.6f, useCenter = false, topLeft = lower.topLeft, size = lower.size, style = round)
        drawPath(Path().apply { moveTo(33 * u, 13 * u); lineTo(40 * u, 15 * u); lineTo(41 * u, 8 * u) }, arrow, style = round)
        drawPath(Path().apply { moveTo(17 * u, 33 * u); lineTo(10 * u, 31 * u); lineTo(9 * u, 38 * u) }, arrow, style = round)
        drawRoundRect(card, topLeft = p(17f, 14f), size = Size(16 * u, 17 * u), cornerRadius = CornerRadius(3 * u))
        drawRoundRect(ink, topLeft = p(17f, 14f), size = Size(16 * u, 17 * u), cornerRadius = CornerRadius(3 * u), style = Stroke(2 * u))
        drawLine(ink, p(21f, 20f), p(29f, 20f), strokeWidth = 2 * u, cap = StrokeCap.Round)
        drawLine(ink, p(21f, 25f), p(26f, 25f), strokeWidth = 2 * u, cap = StrokeCap.Round)
    }
}

@Composable
private fun EmptyJourneyCard(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().cardSurface().padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        IconBadge(Icons.Outlined.Route, IconBadgeTone.ACCENT)
        Text(stringResource(R.string.your_journey_starts_with_one_word), style = Typography.emphasis, color = SyllColors.ink)
        Text(stringResource(R.string.finish_your_first_session_to_begin), style = Typography.secondary, color = SyllColors.mutedInk)
    }
}

/** iOS `JourneyCopy`: the period-dependent copy of the page and its sheet. */
internal object JourneyCopy {
    fun newWordsTitle(period: JourneyPeriod) = when (period) {
        JourneyPeriod.WEEK -> R.string.new_words_this_week
        JourneyPeriod.MONTH -> R.string.new_words_this_month
        JourneyPeriod.ALL -> R.string.new_words_since_you_started
    }

    fun activityTitle(period: JourneyPeriod) = when (period) {
        JourneyPeriod.WEEK -> R.string.activity_this_week
        JourneyPeriod.MONTH -> R.string.activity_this_month
        JourneyPeriod.ALL -> R.string.activity_since_you_started
    }

    /** "+128 new words this month" (plurals). */
    fun newWordsLine(period: JourneyPeriod) = when (period) {
        JourneyPeriod.WEEK -> R.plurals.x_new_words_this_week
        JourneyPeriod.MONTH -> R.plurals.x_new_words_this_month
        JourneyPeriod.ALL -> R.plurals.x_new_words_since_you_started
    }

    fun noNewWords(period: JourneyPeriod) = when (period) {
        JourneyPeriod.WEEK -> R.string.no_new_words_this_week_yet
        JourneyPeriod.MONTH -> R.string.no_new_words_this_month_yet
        JourneyPeriod.ALL -> R.string.no_new_words_yet
    }

    fun noActivity(period: JourneyPeriod) = when (period) {
        JourneyPeriod.WEEK -> R.string.no_sessions_this_week_yet_finish_one_and_your_ac
        JourneyPeriod.MONTH -> R.string.no_sessions_this_month_yet_finish_one_and_your_a
        JourneyPeriod.ALL -> R.string.no_sessions_yet_finish_one_and_your_activity_sho
    }
}
