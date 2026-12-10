package com.syll.features.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syll.R
import com.syll.designsystem.components.CardDivider
import com.syll.designsystem.components.CollectionMarkDot
import com.syll.designsystem.components.FullScreenDialog
import com.syll.designsystem.components.IconBadge
import com.syll.designsystem.components.IconBadgeTone
import com.syll.designsystem.components.ProgressTrack
import com.syll.designsystem.components.SymbolIcons
import com.syll.designsystem.components.TextLink
import com.syll.designsystem.components.cardSurface
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.tokens.Radii
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.CefrLevel
import com.syll.domain.LevelSummary
import com.syll.domain.LevelTopicOrder
import com.syll.domain.LevelTopicProgress
import com.syll.domain.Topic
import com.syll.domain.VocabCollection
import com.syll.features.plan.CollectionMarkColor
import com.syll.features.plan.displayName

private const val COLLAPSED_LEVEL_LIMIT = 3
private const val COLLAPSED_LEVEL_TOPIC_LIMIT = 3

/**
 * iOS `LevelLearningSection`: Home's "Learning" card for a collection divided by level
 * (ios_app docs/scope-and-level-proposal.md 3.2): the collection's bar, the learner's vocabulary level, an optional
 * priority line, then progress per level. Opening a level shows its topics. Reading only.
 */
@Composable
fun LevelLearningSection(
    collection: VocabCollection,
    level: CefrLevel?,
    priorityTopics: List<Topic>,
    onChange: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = LocalMotion.current
    val mark = CollectionMarkColor.color(collection)
    var showsAllLevels by rememberSaveable { mutableStateOf(false) }
    var openLevel by rememberSaveable { mutableStateOf<CefrLevel?>(null) }
    var topicsSheet by remember { mutableStateOf<CefrLevel?>(null) }
    val priorityIds = priorityTopics.mapTo(mutableSetOf()) { it.id }

    Column(modifier) {
        Row(Modifier.padding(bottom = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.learning),
                style = Typography.sectionTitle.copy(letterSpacing = (Typography.tightTracking / 2).sp),
                color = SyllColors.ink,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            TextLink(stringResource(R.string.change), onClick = onChange)
        }

        Column(Modifier.cardSurface()) {
            Header(collection, level, priorityTopics, mark)
            shownLevels(collection.levels, level, showsAllLevels).forEach { summary ->
                CardDivider()
                val isOpen = openLevel == summary.level
                LevelRow(summary, isCurrent = summary.level == level, isOpen = isOpen, mark = mark) {
                    openLevel = if (isOpen) null else summary.level
                }
                AnimatedVisibility(
                    isOpen,
                    enter = expandVertically(motion.animation(MotionTokens.transition), expandFrom = Alignment.Top) +
                        fadeIn(motion.animation(MotionTokens.transition)),
                    exit = shrinkVertically(motion.animation(MotionTokens.transition), shrinkTowards = Alignment.Top) +
                        fadeOut(motion.animation(MotionTokens.transition)),
                ) {
                    OpenTopics(summary, collection, priorityIds, mark, onSeeAll = { topicsSheet = summary.level })
                }
            }
            if (collection.levels.size > COLLAPSED_LEVEL_LIMIT) {
                CardDivider()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = Spacing.minTouchTarget)
                        .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) {
                            showsAllLevels = !showsAllLevels
                        },
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xxs, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (showsAllLevels) stringResource(R.string.show_less) else stringResource(R.string.show_all_x, collection.levels.size),
                        style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold),
                        color = SyllColors.link,
                    )
                    Icon(
                        if (showsAllLevels) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                        contentDescription = null,
                        tint = SyllColors.link,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }

    topicsSheet?.let { shown ->
        LevelTopicsDialog(collection, shown, priorityIds, onDismiss = { topicsSheet = null })
    }
}

/** Three levels starting at the learner's own (the last three for C1 and C2); all of them once expanded. */
internal fun shownLevels(all: List<LevelSummary>, level: CefrLevel?, showsAll: Boolean): List<LevelSummary> {
    if (showsAll || all.size <= COLLAPSED_LEVEL_LIMIT) return all
    val start = level?.let { mine -> all.indexOfFirst { it.level == mine }.takeIf { it >= 0 } } ?: 0
    val from = minOf(start, all.size - COLLAPSED_LEVEL_LIMIT)
    return all.subList(from, from + COLLAPSED_LEVEL_LIMIT)
}

@Composable
private fun Header(collection: VocabCollection, level: CefrLevel?, priorityTopics: List<Topic>, mark: Color) {
    Column(Modifier.fillMaxWidth().padding(Spacing.m).semantics(mergeDescendants = true) {}) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            CollectionMarkDot(mark)
            Text(
                collection.displayName(),
                style = Typography.wordClass.copy(fontWeight = FontWeight.Bold),
                color = SyllColors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // Read-only: the level is changed in Change, not here.
        level?.let {
            Text(
                stringResource(R.string.vocabulary_level_x, it.code),
                style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold),
                color = SyllColors.bodyInk,
                modifier = Modifier.padding(top = Spacing.xxs),
            )
        }
        priorityLine(priorityTopics, collection)?.let {
            Text(
                it,
                style = Typography.secondary,
                color = SyllColors.mutedInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = Spacing.xxs),
            )
        }
        val total = collection.total
        if (total != null && total > 0) {
            val learned = collection.learned ?: 0
            ProgressTrack(
                learned.toFloat() / total,
                Modifier.padding(top = Spacing.s),
                height = 10.dp,
                color = if (learned >= total) SyllColors.success else mark,
            )
            Text(
                stringResource(R.string.x_x_words, learned, total),
                style = Typography.secondary,
                color = SyllColors.mutedInk,
                modifier = Modifier.padding(top = Spacing.xs),
            )
        }
    }
}

/** "Prioritising Travel and 1 other topic": only topics that still have words count; none left, no line. */
@Composable
private fun priorityLine(priorityTopics: List<Topic>, collection: VocabCollection): String? {
    val open = priorityTopics.filter { !it.isFinished }
    val first = open.firstOrNull() ?: return null
    val prefix = stringResource(R.string.prioritising_x, first.displayName(collection))
    if (open.size == 1) return prefix
    val others = pluralStringResource(R.plurals.x_other_topics, open.size - 1, open.size - 1)
    return stringResource(R.string.x_and_x, prefix, others)
}

@Composable
private fun LevelRow(summary: LevelSummary, isCurrent: Boolean, isOpen: Boolean, mark: Color, onClick: () -> Unit) {
    val motion = LocalMotion.current
    val total = summary.totalWords ?: 0
    val learned = summary.learnedWords ?: 0
    val label = stringResource(R.string.x_x_of_x_words_learned, summary.level.code, learned, total)
    val rotation by animateFloatAsState(if (isOpen) 180f else 0f, motion.animation(MotionTokens.transition), label = "levelChevron")
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = Spacing.minTouchTarget)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                selected = isOpen
            }
            .padding(horizontal = Spacing.m, vertical = Spacing.s),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp, 36.dp)
                .background(if (isCurrent) SyllColors.selectedSurface else SyllColors.neutralSurface, RoundedCornerShape(Radii.badge)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                summary.level.code,
                style = Typography.secondary.copy(fontWeight = FontWeight.ExtraBold),
                color = if (isCurrent) SyllColors.selectedInk else SyllColors.ink700,
            )
        }
        if (total > 0) {
            ProgressTrack(learned.toFloat() / total, Modifier.weight(1f), height = 6.dp, color = if (learned >= total) SyllColors.success else mark)
            Text(
                "$learned/$total",
                style = Typography.micro.copy(fontFeatureSettings = "tnum"),
                color = SyllColors.mutedInk,
                modifier = Modifier.widthIn(min = Spacing.xl + Spacing.m),
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = null, tint = SyllColors.ink400, modifier = Modifier.size(18.dp).rotate(rotation))
    }
}

/** Three topics of the level: priority first, then the ones with most words. */
@Composable
private fun OpenTopics(
    summary: LevelSummary,
    collection: VocabCollection,
    priorityIds: Set<String>,
    mark: Color,
    onSeeAll: () -> Unit,
) {
    val ordered = LevelTopicOrder.sorted(summary.topics, priorityIds)
    Column {
        if (ordered.isEmpty()) {
            Text(
                stringResource(R.string.no_topic_details_yet),
                style = Typography.secondary,
                color = SyllColors.mutedInk,
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.m).padding(bottom = Spacing.s),
            )
        } else {
            ordered.take(COLLAPSED_LEVEL_TOPIC_LIMIT).forEach { LevelTopicRow(it, collection, mark) }
            if (ordered.size > COLLAPSED_LEVEL_TOPIC_LIMIT) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = Spacing.minTouchTarget)
                        .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onSeeAll),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xxs, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.see_all_x_topics_of_x, ordered.size, summary.level.code),
                        style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold),
                        color = SyllColors.link,
                    )
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = SyllColors.link, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun LevelTopicRow(item: LevelTopicProgress, collection: VocabCollection, mark: Color) {
    val topic = collection.topics.firstOrNull { it.id == item.topicId }
    val name = topic?.displayName(collection) ?: item.topicId
    val label = stringResource(R.string.x_x_of_x_words_learned, name, item.learnedWords, item.totalWords)
    Row(
        Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = label }
            .padding(horizontal = Spacing.m, vertical = Spacing.s),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(SymbolIcons.icon(topic?.icon ?: "tag"), IconBadgeTone.NEUTRAL, size = Spacing.iconButton)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            Text(name, style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold), color = SyllColors.ink)
            if (item.totalWords > 0) {
                ProgressTrack(
                    item.learnedWords.toFloat() / item.totalWords,
                    height = 6.dp,
                    color = if (item.learnedWords >= item.totalWords) SyllColors.success else mark,
                )
            }
        }
        Text(
            "${item.learnedWords}/${item.totalWords}",
            style = Typography.micro.copy(fontFeatureSettings = "tnum"),
            color = SyllColors.mutedInk,
            modifier = Modifier.widthIn(min = Spacing.xl + Spacing.m),
        )
    }
}

/** Every topic with words at one level. Reading only: nothing is chosen here. */
@Composable
private fun LevelTopicsDialog(collection: VocabCollection, level: CefrLevel, priorityIds: Set<String>, onDismiss: () -> Unit) {
    val items = LevelTopicOrder.sorted(collection.levelSummary(level)?.topics.orEmpty(), priorityIds)
    val mark = CollectionMarkColor.color(collection)
    FullScreenDialog(stringResource(R.string.topics_in_x, level.code), onDismiss) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screenGutter)
                .padding(top = Spacing.s, bottom = Spacing.l),
        ) {
            Column(Modifier.cardSurface()) {
                items.forEachIndexed { index, item ->
                    if (index > 0) CardDivider()
                    LevelTopicRow(item, collection, mark)
                }
            }
        }
    }
}
