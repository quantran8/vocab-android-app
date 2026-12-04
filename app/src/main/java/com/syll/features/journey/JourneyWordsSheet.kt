package com.syll.features.journey

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.syll.R
import com.syll.app.LocalLearningJourneyStore
import com.syll.designsystem.components.CardDivider
import com.syll.designsystem.components.FullScreenDialog
import com.syll.designsystem.components.SkeletonBlock
import com.syll.designsystem.components.SkeletonLine
import com.syll.designsystem.components.SymbolIcons
import com.syll.designsystem.components.TextLink
import com.syll.designsystem.components.cardSurface
import com.syll.designsystem.components.chipSurface
import com.syll.designsystem.components.pressScaleClickable
import com.syll.designsystem.components.skeletonAccessibility
import com.syll.designsystem.components.skeletonSweep
import com.syll.designsystem.tokens.Radii
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.TopicCatalog
import com.syll.domain.journey.JourneyPeriod
import com.syll.domain.journey.JourneyWord
import com.syll.domain.journey.JourneyWordGroup
import com.syll.domain.journey.LearningJourney
import com.syll.features.words.WordDetailSheet
import kotlinx.coroutines.launch

/**
 * iOS `JourneyWordsSheet`: every new word of the period (docs/ui-mockup.html, 7.3–7.5), opened from the journey's
 * word card. Filter chips scroll sideways ("All N", then the period's topics, most words first; the topic's icon in its
 * colour is the only colour on a chip). The glossary is grouped by time (Week → day, Month → week, All → month): each
 * group a card under its own pinned label, open by default; a tap on the label folds or unfolds that group, never
 * saved. A word row opens the word. Pages of [LearningJourneyStore.WORD_PAGE], the next asked for near the end; a
 * failed page keeps the loaded rows. iOS's large sheet is a full-screen dialog here.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun JourneyWordsSheet(period: JourneyPeriod, total: Int, topics: List<LearningJourney.TopicNewWords>, onDismiss: () -> Unit) {
    val journey = LocalLearningJourneyStore.current
    val scope = rememberCoroutineScope()
    val locale = appLocale()
    /** Null: every topic. */
    var topic by remember { mutableStateOf<String?>(null) }
    val folded = remember { mutableStateListOf<java.time.LocalDate>() }
    var openWord by remember { mutableStateOf<JourneyWord?>(null) }
    val key = LearningJourneyStore.TopicWordsKey(period, topic)
    val selectedTopic = topics.firstOrNull { it.wordsQueryKey == topic }
    val words = journey.topicWords[key].orEmpty()
    val expected = journey.topicWordTotals[key] ?: (selectedTopic?.count ?: total)
    val load = journey.topicWordLoads[key]
    val groups = JourneyWordGroup.make(words, period, locale)
    val list = rememberLazyListState()

    // A session committed since the last open may have added words.
    LaunchedEffect(key) {
        folded.clear()
        journey.loadTopicWords(key, force = true)
    }
    LaunchedEffect(key) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index to list.layoutInfo.totalItemsCount }
            .collect { (last, count) ->
                if (last != null && last >= count - PREFETCH_DISTANCE && journey.canLoadMoreTopicWords(key)) {
                    journey.loadTopicWords(key, more = true)
                }
            }
    }

    FullScreenDialog(title = stringResource(JourneyCopy.newWordsTitle(period)), onDismiss = onDismiss) { padding ->
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxWidth().padding(padding),
            contentPadding = PaddingValues(bottom = Spacing.l),
        ) {
            item(key = "subtitle") {
                val count = selectedTopic?.count ?: total
                val words = stringResource(R.string.x_words, count)
                Text(
                    if (selectedTopic != null) "$words · ${topicName(selectedTopic)}" else words,
                    style = Typography.secondary.copy(fontFeatureSettings = "tnum"),
                    color = SyllColors.mutedInk,
                    modifier = Modifier.padding(horizontal = Spacing.screenGutter),
                )
            }
            if (topics.isNotEmpty()) {
                item(key = "chips") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = Spacing.screenGutter, vertical = Spacing.s),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        FilterChip(stringResource(R.string.all), total, isSelected = topic == null, onClick = { topic = null })
                        topics.forEach { item ->
                            FilterChip(topicName(item), item.count, isSelected = topic == item.wordsQueryKey, onClick = { topic = item.wordsQueryKey }) {
                                Icon(
                                    if (item.isOwnWords) Icons.Outlined.EditNote else SymbolIcons.icon(TopicCatalog.symbol(item.iosIcon, item.topicId)),
                                    contentDescription = null,
                                    tint = item.iconHex?.let { Color(0xFF000000 or it.toLong()) } ?: SyllColors.ink600,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
            groups.forEachIndexed { index, group ->
                // The last group may still grow with the next page: no count until it's complete.
                val complete = index < groups.size - 1 || words.size >= expected
                val isFolded = group.start in folded
                stickyHeader(key = "h-${group.start}") {
                    GroupHeader(group, count = if (complete) group.words.size else null, isFolded = isFolded) {
                        if (isFolded) folded.remove(group.start) else folded.add(group.start)
                    }
                }
                if (!isFolded) {
                    item(key = "g-${group.start}") {
                        Column(Modifier.padding(horizontal = Spacing.screenGutter).fillMaxWidth().cardSurface().padding(horizontal = Spacing.m)) {
                            group.words.forEachIndexed { row, word ->
                                if (row > 0) CardDivider()
                                WordRow(word, onClick = { openWord = word })
                            }
                        }
                    }
                }
            }
            item(key = "footer") {
                Box(Modifier.padding(horizontal = Spacing.screenGutter)) {
                    when {
                        load is LearningJourneyStore.Load.Failed -> {
                            val retryMore = words.isNotEmpty() && words.size < expected
                            Row(
                                Modifier.padding(top = Spacing.s),
                                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(stringResource(R.string.couldn_t_load), style = Typography.secondary, color = SyllColors.mutedInk)
                                Text("·", style = Typography.secondary, color = SyllColors.ink300, modifier = Modifier.clearAndSetSemantics {})
                                TextLink(stringResource(R.string.try_again_2), onClick = {
                                    scope.launch { journey.loadTopicWords(key, more = retryMore, force = !retryMore) }
                                })
                            }
                        }
                        load == LearningJourneyStore.Load.Loaded && words.isEmpty() -> Text(
                            stringResource(JourneyCopy.noNewWords(period)),
                            style = Typography.secondary,
                            color = SyllColors.mutedInk,
                            modifier = Modifier.padding(vertical = Spacing.s),
                        )
                        load != LearningJourneyStore.Load.Loaded && (words.isEmpty() || words.size < expected) ->
                            if (words.isEmpty()) {
                                WordRowsCardSkeleton(count = 8, showsHeader = true)
                            } else {
                                WordRowsCardSkeleton(count = 2, showsHeader = false, Modifier.padding(top = Spacing.s))
                            }
                    }
                }
            }
        }
    }
    openWord?.let { word ->
        WordDetailSheet(wordId = word.wordId, lemma = word.lemma, ipa = null, onDismiss = { openWord = null })
    }
}

private val SKELETON_WORD_WIDTHS = listOf(72.dp, 96.dp, 64.dp, 88.dp)

/** A group's label and its card of words; the next page only needs the card. */
@Composable
private fun WordRowsCardSkeleton(count: Int, showsHeader: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.skeletonAccessibility()) {
        if (showsHeader) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = Spacing.minTouchTarget)
                    .padding(top = Spacing.s, bottom = Spacing.xxs)
                    .skeletonSweep(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkeletonBlock(28.dp, width = 28.dp, radius = Radii.badge)
                SkeletonLine(Typography.wordClass, 144.dp)
            }
        }
        Column(Modifier.cardSurface().skeletonSweep().padding(horizontal = Spacing.m)) {
            repeat(count) { index ->
                if (index > 0) CardDivider()
                Row(Modifier.fillMaxWidth().padding(vertical = Spacing.s), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Box(Modifier.width(96.dp)) { SkeletonLine(Typography.body, SKELETON_WORD_WIDTHS[index % SKELETON_WORD_WIDTHS.size]) }
                    SkeletonLine(Typography.secondary, 176.dp)
                }
            }
        }
    }
}

@Composable
private fun FilterChip(title: String, count: Int, isSelected: Boolean, onClick: () -> Unit, icon: (@Composable () -> Unit)? = null) {
    Row(
        Modifier
            .chipSurface(isSelected)
            .pressScaleClickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { selected = isSelected },
        horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.invoke()
        val style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold)
        Text(title, style = style, color = if (isSelected) SyllColors.selectedInk else SyllColors.ink, maxLines = 1)
        Text(
            formatNumber(count),
            style = style.copy(fontFeatureSettings = "tnum"),
            color = if (isSelected) SyllColors.selectedInk else SyllColors.mutedInk,
        )
    }
}

@Composable
private fun GroupHeader(group: JourneyWordGroup, count: Int?, isFolded: Boolean, onToggle: () -> Unit) {
    val state = stringResource(if (isFolded) R.string.collapsed else R.string.expanded)
    Row(
        Modifier
            .fillMaxWidth()
            .background(SyllColors.canvas)
            .defaultMinSize(minHeight = Spacing.minTouchTarget)
            .pressScaleClickable(role = Role.Button, onClick = onToggle)
            .semantics(mergeDescendants = true) { stateDescription = state }
            .padding(horizontal = Spacing.screenGutter)
            .padding(top = Spacing.s, bottom = Spacing.xxs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).background(SyllColors.ink100, RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.CalendarMonth, null, tint = SyllColors.ink700, modifier = Modifier.size(16.dp))
        }
        Text(group.title, style = Typography.wordClass, color = SyllColors.ink, modifier = Modifier.weight(1f))
        if (count != null) {
            Text(
                pluralStringResource(R.plurals.x_words_2, count, count),
                style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                color = SyllColors.mutedInk,
            )
        }
        Icon(
            if (isFolded) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowUp,
            contentDescription = null,
            tint = SyllColors.ink400,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** A word in a 96 dp column, its meanings joined by an Ink 300 " · " (a meaning's own synonyms keep their commas). */
@Composable
private fun WordRow(word: JourneyWord, onClick: () -> Unit) {
    // TalkBack reads every meaning, never the clamped text.
    val description = if (word.meaningTexts.isEmpty()) word.lemma else "${word.lemma}, ${word.glossary}"
    val meanings = buildAnnotatedString {
        word.meaningTexts.forEachIndexed { index, meaning ->
            if (index > 0) withStyle(SpanStyle(color = SyllColors.ink300, fontWeight = FontWeight.Bold)) { append(JourneyWord.MEANING_SEPARATOR) }
            append(meaning)
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .pressScaleClickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = description }
            .padding(vertical = Spacing.s),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        Text(
            word.lemma,
            style = Typography.body.copy(fontWeight = FontWeight.SemiBold),
            color = SyllColors.ink,
            modifier = Modifier.width(96.dp).alignByBaseline(),
        )
        Text(
            meanings,
            style = Typography.secondary,
            color = SyllColors.ink600,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).alignByBaseline(),
        )
    }
}

/** The topic's name; the learner's own words have none. */
@Composable
internal fun topicName(topic: LearningJourney.TopicNewWords): String =
    if (topic.isOwnWords) {
        stringResource(R.string.your_own_words)
    } else {
        topic.title ?: topic.topicId?.let(TopicCatalog::topic)?.name.orEmpty()
    }

/** Rows from the end at which the next page is asked for. */
private const val PREFETCH_DISTANCE = 5
