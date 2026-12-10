package com.syll.features.profile

import com.syll.designsystem.components.TextLink
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.Icons
import com.syll.features.premium.PaywallReason
import com.syll.features.premium.PaywallView
import androidx.compose.material.icons.outlined.WorkspacePremium

import com.syll.designsystem.components.PrimaryButton
import com.syll.designsystem.components.PinnedActionBar
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import com.syll.designsystem.components.FullScreenDialog
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.ui.unit.dp
import android.icu.text.ListFormatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.syll.R
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.syll.app.LocalAppScope
import com.syll.app.userMessage
import com.syll.network.asApiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.syll.app.LocalAppSettingsStore
import com.syll.app.LocalLearnerStore
import com.syll.app.LocalPlacementTestStore
import com.syll.designsystem.components.Eyebrow
import com.syll.designsystem.components.PlanSectionTitle
import com.syll.designsystem.components.TopicChip
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.CefrLevel
import com.syll.domain.LearningPreferences
import com.syll.domain.TopicCatalog
import com.syll.features.placement.PlacementTestView
import com.syll.features.plan.CatalogState
import com.syll.features.plan.CollectionMarkColor
import com.syll.features.plan.LearningDaysPicker
import com.syll.features.plan.LevelList
import com.syll.features.plan.PlacementTestCard
import com.syll.features.plan.ReminderPicker
import com.syll.features.plan.SessionSizeEditor
import com.syll.features.plan.TopicPicker
import com.syll.features.plan.displayName
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.syll.designsystem.components.CardDivider
import com.syll.designsystem.components.ChoiceCard
import com.syll.designsystem.components.ChoiceRow
import com.syll.designsystem.components.StatusPill
import com.syll.designsystem.components.StatusPillTone
import com.syll.designsystem.components.SymbolIcons
import com.syll.designsystem.components.cardSurface
import com.syll.designsystem.components.pressScaleClickable
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.tokens.Radii
import com.syll.domain.VocabCollection
import com.syll.features.plan.factsLine
import com.syll.features.plan.topicSelectionTotal

/**
 * The plan editors as Material full-screen dialogs: the title and ✕ in the top app bar, the form scrolling, and its
 * notes and "Save changes" pinned at the bottom. Dismissing discards the draft.
 *
 * iOS `PlanSaveButton`: the dialog stays open while [onSave] runs (it can't be closed then) and when it throws, with
 * the error above the button and the draft kept. On success [onSave] itself closes the dialog and confirms.
 */
@Composable
private fun PlanEditorDialog(
    title: String,
    onDismiss: () -> Unit,
    canSave: Boolean,
    requirement: String,
    onSave: suspend () -> Unit,
    /** A page inside the editor (Level, Learning order): back returns to the main page, which alone saves. */
    onBack: (() -> Unit)? = null,
    notes: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val settings = LocalAppSettingsStore.current
    val context = LocalContext.current
    // The save closes this dialog when it succeeds, so it runs in a scope that outlives it (iOS `Task {}`).
    val appScope = LocalAppScope.current
    var isSaving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    FullScreenDialog(
        title = title,
        // A save in flight is bounded by the API timeout; closing then would lose its answer.
        onDismiss = { if (!isSaving) onDismiss() },
        onBack = onBack,
        bottomBar = {
            if (onBack == null) PinnedActionBar {
                notes()
                error?.let {
                    Text(
                        it,
                        style = Typography.micro.copy(fontWeight = FontWeight.SemiBold),
                        color = SyllColors.errorInk,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                PrimaryButton(
                    stringResource(if (isSaving) R.string.saving else R.string.save_changes),
                    // The requirement only explains a button the draft keeps off, not one busy saving.
                    requirement = requirement.takeUnless { isSaving },
                    enabled = canSave && !isSaving,
                    onClick = {
                        isSaving = true
                        appScope.launch {
                            try {
                                onSave()
                                settings.feedback.success()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                error = e.asApiError.userMessage(context)
                                settings.feedback.error()
                            } finally {
                                isSaving = false
                            }
                        }
                    },
                )
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screenGutter)
                .padding(top = Spacing.s, bottom = Spacing.l),
            content = content,
        )
    }
}

/**
 * iOS `LevelChoiceSection`, shared by the Level editor and the Focus editor's level page: the placement test card,
 * the levels (with each level's main topics when the collection describes them) and the test itself.
 */
@Composable
private fun LevelChoiceSection(
    selected: CefrLevel?,
    collection: VocabCollection?,
    onSelect: (CefrLevel) -> Unit,
    /** The test saved a level on the server and the learner accepted it ("Done"). */
    onPlaced: (CefrLevel) -> Unit,
    /** The learner left the test result to choose by hand; the test's own level, if it had one, comes along. */
    onChooseByHand: (CefrLevel?) -> Unit,
) {
    val placement = LocalPlacementTestStore.current
    var isTakingTest by remember { mutableStateOf(false) }
    Text(
        stringResource(R.string.syll_brings_words_at_this_level_and_above_first),
        style = Typography.secondary,
        color = SyllColors.bodyInk,
        modifier = Modifier.padding(bottom = Spacing.l),
    )
    PlacementTestCard(onClick = {
        placement.start()
        isTakingTest = true
    })
    Eyebrow(stringResource(R.string.or_choose_it_yourself), Modifier.padding(top = Spacing.l, bottom = Spacing.xs))
    LevelList(selected, collection) { level -> if (level != selected) onSelect(level) }

    // The test covers the whole screen, over the editor.
    if (isTakingTest) {
        Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            Box(Modifier.fillMaxSize().background(SyllColors.canvas)) {
                PlacementTestView(
                    doneTitle = stringResource(R.string.done),
                    onDone = { result ->
                        isTakingTest = false
                        onPlaced(result.proficiencyLevel)
                    },
                    onChooseLevel = { result ->
                        isTakingTest = false
                        onChooseByHand(result?.proficiencyLevel)
                    },
                    onLeave = { isTakingTest = false },
                )
            }
        }
    }
}

/** iOS `EditLevelView`: take the placement test, or choose the vocabulary level. */
@Composable
fun EditLevelSheet(
    initial: CefrLevel?,
    collection: VocabCollection?,
    onSave: suspend (CefrLevel) -> Unit,
    onPlaced: () -> Unit,
    onDismiss: () -> Unit,
) {
    val settings = LocalAppSettingsStore.current
    /** What the server holds. A finished test changes it while this sheet stays open. */
    var saved by remember { mutableStateOf(initial) }
    var draft by remember { mutableStateOf(initial) }

    PlanEditorDialog(
        stringResource(R.string.vocabulary_level),
        onDismiss,
        canSave = draft != null && draft != saved,
        onSave = { draft?.let { onSave(it) } },
        requirement = stringResource(R.string.choose_your_level),
    ) {
        LevelChoiceSection(
            selected = draft,
            collection = collection,
            onSelect = {
                draft = it
                settings.feedback.selectionChanged()
            },
            onPlaced = { onPlaced() },
            onChooseByHand = { tested ->
                tested?.let {
                    saved = it
                    draft = it
                }
            },
        )
    }
}

/** Names at most this many dropped topics; beyond that the list would swamp the pinned bar. */
private const val NAMED_DROP_LIMIT = 2

private enum class FocusPage { MAIN, LEVEL, ORDER }

/**
 * iOS `EditFocusView`: the collection and what is learned from it; the routine is untouched. What follows the
 * collection depends on how it is divided (ios_app docs/scope-and-level-proposal.md 3.5): by level, the vocabulary
 * level and optional priority topics; by topic, the learning order and the topics themselves. The level and the
 * order are pages inside the editor; only the main page saves.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditFocusSheet(
    initial: LearningPreferences,
    initialLevel: CefrLevel?,
    /** Saves the plan and, when it changed, the level. */
    onSave: suspend (LearningPreferences, CefrLevel?) -> Unit,
    onDismiss: () -> Unit,
) {
    val settings = LocalAppSettingsStore.current
    val learner = LocalLearnerStore.current
    var draft by remember { mutableStateOf(initial) }
    /** The level as the learner has it now; the level page changes it, and the server only hears of it on save. */
    var draftLevel by remember { mutableStateOf(initialLevel) }
    var savedLevel by remember { mutableStateOf(initialLevel) }
    var page by remember { mutableStateOf(FocusPage.MAIN) }
    var paywallReason by remember { mutableStateOf<PaywallReason?>(null) }
    val locale = LocalConfiguration.current.locales[0]
    val selectionChanged = { settings.feedback.selectionChanged() }

    PlanEditorDialog(
        stringResource(
            when (page) {
                FocusPage.MAIN -> R.string.your_focus
                FocusPage.LEVEL -> R.string.vocabulary_level
                FocusPage.ORDER -> R.string.learning_order
            },
        ),
        onDismiss,
        canSave = draft.isComplete && (!draft.isByLevel || draftLevel != null),
        onSave = {
            // The level goes with the plan only when it matters and changed.
            onSave(draft, draftLevel.takeIf { draft.isByLevel && it != savedLevel })
        },
        onBack = if (page == FocusPage.MAIN) null else ({ page = FocusPage.MAIN }),
        notes = {
            val collection = draft.collection
            if (draft.isByLevel) {
                // Choosing every priority topic is the same as choosing none: say so where the learner is looking.
                if (collection != null && collection.topics.isNotEmpty() && draft.priorityTopicIds.size == collection.topics.size) {
                    NoteText(pluralStringResource(R.plurals.prioritising_all_x_topics_same_order_as_no_prior, collection.topics.size, collection.topics.size))
                }
            } else {
                // Topics the draft drops that the learner has learned from: their words stay in review.
                val dropped = if (initial.collectionId == draft.collectionId) {
                    TopicCatalog.topics(initial.topicIds - draft.topicIds).filter { (it.learned ?: 0) > 0 }
                } else {
                    emptyList()
                }
                if (dropped.isNotEmpty()) {
                    val note = if (dropped.size <= NAMED_DROP_LIMIT) {
                        val names = dropped.map { topic -> collection?.let { topic.displayName(it) } ?: topic.name }
                        stringResource(R.string.words_you_learned_in_x_will_still_come_back_for, ListFormatter.getInstance(locale).format(names))
                    } else {
                        stringResource(R.string.words_you_learned_in_the_topics_you_removed_will)
                    }
                    NoteText(note)
                }
                topicSelectionTotal(draft)?.let {
                    Text(
                        it,
                        style = Typography.micro.copy(fontWeight = FontWeight.SemiBold),
                        color = SyllColors.mutedInk,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        requirement = stringResource(if (draft.isByLevel) R.string.choose_a_level_to_save else R.string.choose_at_least_one_topic),
    ) {
        when (page) {
            FocusPage.LEVEL -> LevelChoiceSection(
                selected = draftLevel,
                collection = draft.collection,
                onSelect = {
                    draftLevel = it
                    selectionChanged()
                },
                onPlaced = { placed ->
                    // The server saved the tested level already.
                    savedLevel = placed
                    draftLevel = placed
                    page = FocusPage.MAIN
                },
                onChooseByHand = { tested ->
                    tested?.let {
                        savedLevel = it
                        draftLevel = it
                    }
                },
            )
            FocusPage.ORDER -> FocusOrderPage(draft, onChange = {
                draft = it
                selectionChanged()
            })
            FocusPage.MAIN -> Column(verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    PlanSectionTitle(stringResource(R.string.collection))
                    // Switching collection resets what was chosen inside it. A free learner stays on the saved collection.
                    val locked = learner.lockedCollectionId(initial.collectionId)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        CatalogState.collections.forEach { collection ->
                            val isLocked = locked?.let { it != collection.id } ?: false
                            TopicChip(
                                title = collection.displayName(),
                                isSelected = collection.id == draft.collectionId,
                                onClick = {
                                    // A free learner stays on the saved collection: the others offer Premium.
                                    if (isLocked) paywallReason = PaywallReason.Collection
                                    if (!isLocked && collection.id != draft.collectionId) {
                                        draft = draft.selectCollection(collection.id)
                                        selectionChanged()
                                    }
                                },
                                mark = CollectionMarkColor.color(collection),
                                isLocked = isLocked,
                            )
                        }
                    }
                    // Which way this collection is divided, so the part below is no surprise.
                    draft.collection?.let {
                        Text(it.factsLine(), style = Typography.micro.copy(fontWeight = FontWeight.SemiBold), color = SyllColors.mutedInk)
                    }
                }
                draft.collection?.let { collection ->
                    if (collection.isByLevel) {
                        FocusNavigationRow(
                            title = stringResource(R.string.vocabulary_level),
                            onClick = { page = FocusPage.LEVEL },
                            value = draftLevel?.code,
                            placeholder = stringResource(R.string.choose_a_level),
                        )
                        PriorityTopics(collection, draft, onToggle = {
                            draft = draft.togglePriorityTopic(it)
                            selectionChanged()
                        })
                    } else {
                        LearningOrderSection(draft, onOpen = { page = FocusPage.ORDER })
                        TopicPicker(
                            collection = collection,
                            selectedIds = draft.topicIds,
                            onToggleTopic = { id ->
                                draft = draft.toggleTopic(id)
                                selectionChanged()
                            },
                            onToggleAll = {
                                draft = draft.toggleAllTopics()
                                selectionChanged()
                            },
                            countsSelection = true,
                            showsWordCounts = true,
                            order = if (draft.canLearnSequentially && draft.sequentialTopics) {
                                draft.orderedTopicIds.withIndex().associate { (index, id) -> id to index + 1 }
                            } else {
                                emptyMap()
                            },
                        )
                    }
                }
            }
        }
    }
    paywallReason?.let { PaywallView(it, onDismiss = { paywallReason = null }) }
}

@Composable
private fun NoteText(text: String) {
    Text(text, style = Typography.micro, color = SyllColors.mutedInk, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

/** A card row that opens a page of the editor: title, its current value (or a Blue prompt) and a chevron. */
@Composable
private fun FocusNavigationRow(
    title: String,
    onClick: () -> Unit,
    value: String? = null,
    placeholder: String? = null,
    detail: String? = null,
    enabled: Boolean = true,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.4f)
            .pressScaleClickable(enabled = enabled, onClick = onClick)
            .cardSurface()
            .padding(Spacing.m),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            Text(title, style = Typography.emphasis, color = SyllColors.ink)
            detail?.let { Text(it, style = Typography.micro, color = SyllColors.mutedInk, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        when {
            value != null -> Text(value, style = Typography.emphasis, color = SyllColors.ink)
            placeholder != null -> Text(placeholder, style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold), color = SyllColors.link)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = SyllColors.ink400)
    }
}

/** One row above the chips, so a long topic list never pushes it off screen; dimmed with its reason below two topics. */
@Composable
private fun LearningOrderSection(draft: LearningPreferences, onOpen: () -> Unit) {
    val canOrder = draft.canLearnSequentially
    val isSequential = canOrder && draft.sequentialTopics
    val collection = draft.collection
    val first = draft.orderedTopicIds.asSequence().mapNotNull { TopicCatalog.topic(it) }.firstOrNull { !it.isFinished }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        PlanSectionTitle(stringResource(R.string.learning_order))
        FocusNavigationRow(
            title = stringResource(if (isSequential) R.string.one_topic_at_a_time else R.string.mix_topics),
            onClick = onOpen,
            detail = when {
                !canOrder -> stringResource(R.string.choose_at_least_2_topics_to_set_an_order)
                isSequential && first != null -> stringResource(R.string.first_x, collection?.let { first.displayName(it) } ?: first.name)
                else -> stringResource(R.string.common_words_first)
            },
            enabled = canOrder,
        )
    }
}

/** Optional: the chosen topics' new words come first, then all the others. Nothing is chosen by default. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PriorityTopics(collection: VocabCollection, draft: LearningPreferences, onToggle: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        PlanSectionTitle(stringResource(R.string.prioritise_topics))
        Text(stringResource(R.string.optional_the_topics_you_choose_come_first_then_o), style = Typography.micro, color = SyllColors.mutedInk)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            (collection.topics.filter { !it.isFinished } + collection.topics.filter { it.isFinished }).forEach { topic ->
                TopicChip(
                    title = topic.displayName(collection),
                    isSelected = topic.id in draft.priorityTopicIds,
                    onClick = { onToggle(topic.id) },
                    icon = SymbolIcons.icon(topic.icon),
                    progress = topic.total?.let { (topic.learned ?: 0) to it },
                    wordCount = topic.totalWords,
                    isFinished = topic.isFinished,
                )
            }
        }
    }
}

/**
 * iOS `FocusOrderPage`: the two ways to learn, both named (DESIGN_SYSTEM 3.12); one by one, the chosen topics that
 * still have words reorder by their handle (5.9), and finished ones sit below and don't move.
 */
@Composable
private fun FocusOrderPage(draft: LearningPreferences, onChange: (LearningPreferences) -> Unit) {
    val ids = draft.orderedTopicIds
    val active = ids.filter { TopicCatalog.topic(it)?.isFinished != true }
    val finished = ids.filter { TopicCatalog.topic(it)?.isFinished == true }
    val collection = draft.collection
    Column {
        ChoiceCard(listOf(false, true)) { sequential ->
            ChoiceRow(draft.sequentialTopics == sequential, onClick = {
                if (draft.sequentialTopics != sequential) {
                    onChange(if (sequential) draft.copy(sequentialTopics = true, topicOrder = draft.orderedTopicIds) else draft.copy(sequentialTopics = false))
                }
            }) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                    Text(
                        stringResource(if (sequential) R.string.one_topic_at_a_time else R.string.mix_topics),
                        style = Typography.secondary.copy(fontWeight = FontWeight.Bold),
                        color = SyllColors.ink,
                    )
                    Text(
                        stringResource(if (sequential) R.string.finish_one_topic_before_the_next else R.string.common_words_first),
                        style = Typography.micro,
                        color = SyllColors.mutedInk,
                    )
                }
            }
        }
        if (draft.sequentialTopics) {
            Text(
                stringResource(R.string.drag_to_change_the_order_it_takes_effect_from_th),
                style = Typography.secondary,
                color = SyllColors.bodyInk,
                modifier = Modifier.padding(top = Spacing.l, bottom = Spacing.s),
            )
            // Moves are among the active rows; finished topics keep their place at the end.
            ReorderableTopics(active, collection, onMove = { from, to ->
                val moved = active.toMutableList().apply { add(to, removeAt(from)) }
                onChange(draft.copy(topicOrder = moved + finished))
            })
            if (finished.isNotEmpty()) {
                Eyebrow(stringResource(R.string.finished_topics), Modifier.padding(top = Spacing.l, bottom = Spacing.xs))
                Column(Modifier.cardSurface()) {
                    finished.forEachIndexed { index, id ->
                        if (index > 0) CardDivider()
                        OrderRow(id, collection, number = null, isCurrent = false)
                    }
                }
            }
        }
    }
}

/** DESIGN_SYSTEM 5.9: only the ≡ handle drags; the lifted row has a soft shadow; TalkBack gets Move up / Move down. */
@Composable
private fun ReorderableTopics(ids: List<String>, collection: VocabCollection?, onMove: (Int, Int) -> Unit) {
    val motion = LocalMotion.current
    val currentIds by rememberUpdatedState(ids)
    val currentOnMove by rememberUpdatedState(onMove)
    var dragging by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val heights = remember { mutableStateMapOf<String, Int>() }
    val moveUp = stringResource(R.string.move_up)
    val moveDown = stringResource(R.string.move_down)
    Column(Modifier.cardSurface()) {
        ids.forEachIndexed { index, id ->
            key(id) {
                if (index > 0) CardDivider()
                val isDragging = dragging == id
                OrderRow(
                    id,
                    collection,
                    number = index + 1,
                    isCurrent = index == 0 && dragging == null,
                    modifier = Modifier
                        .onSizeChanged { heights[id] = it.height }
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (isDragging) offset else 0f
                            val scale = if (isDragging && !motion.reduceMotion) 1.02f else 1f
                            scaleX = scale
                            scaleY = scale
                        }
                        .then(if (isDragging) Modifier.shadow(8.dp, RoundedCornerShape(Radii.card)) else Modifier)
                        .background(if (isDragging) SyllColors.surface else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(Radii.card))
                        .semantics {
                            customActions = listOfNotNull(
                                CustomAccessibilityAction(moveUp) { currentOnMove(index, index - 1); true }.takeIf { index > 0 },
                                CustomAccessibilityAction(moveDown) { currentOnMove(index, index + 1); true }.takeIf { index < ids.lastIndex },
                            )
                        },
                    handle = Modifier.pointerInput(id) {
                        detectDragGestures(
                            onDragStart = {
                                dragging = id
                                offset = 0f
                            },
                            onDragEnd = {
                                dragging = null
                                offset = 0f
                            },
                            onDragCancel = {
                                dragging = null
                                offset = 0f
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                offset += amount.y
                                val current = currentIds.indexOf(id)
                                val step = heights[id]?.toFloat() ?: return@detectDragGestures
                                if (offset > step / 2 && current < currentIds.lastIndex) {
                                    currentOnMove(current, current + 1)
                                    offset -= step
                                } else if (offset < -step / 2 && current > 0) {
                                    currentOnMove(current, current - 1)
                                    offset += step
                                }
                            },
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun OrderRow(
    id: String,
    collection: VocabCollection?,
    number: Int?,
    isCurrent: Boolean,
    modifier: Modifier = Modifier,
    handle: Modifier? = null,
) {
    val topic = TopicCatalog.topic(id)
    Row(
        modifier.fillMaxWidth().defaultMinSize(minHeight = Spacing.minTouchTarget).padding(start = Spacing.m, end = Spacing.xs, top = Spacing.s, bottom = Spacing.s),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null) {
            Box(Modifier.size(20.dp).background(SyllColors.interactive, CircleShape), contentAlignment = Alignment.Center) {
                Text("$number", style = Typography.micro.copy(fontWeight = FontWeight.ExtraBold, fontSize = 11.sp), color = androidx.compose.ui.graphics.Color.White)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            Text(
                topic?.let { t -> collection?.let { t.displayName(it) } ?: t.name } ?: id,
                style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold),
                color = SyllColors.ink,
            )
            val total = topic?.total
            if (total != null && total > 0) {
                Text("${topic.learned ?: 0}/$total", style = Typography.micro.copy(fontFeatureSettings = "tnum"), color = SyllColors.mutedInk)
            }
        }
        if (isCurrent) StatusPill(stringResource(R.string.learning_now), StatusPillTone.ACCENT)
        if (handle != null) {
            Box(Modifier.size(Spacing.minTouchTarget).then(handle), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.DragHandle, contentDescription = stringResource(R.string.drag_to_reorder), tint = SyllColors.ink400)
            }
        }
    }
}

/**
 * iOS `EditRoutineView`: session size, learning days and reminder; topics are untouched. Speaking practice and
 * "Learn more meanings" are switches on the Profile card instead.
 */
@Composable
fun EditRoutineSheet(initial: LearningPreferences, onSave: suspend (LearningPreferences) -> Unit, onDismiss: () -> Unit) {
    val settings = LocalAppSettingsStore.current
    var draft by remember { mutableStateOf(initial) }
    PlanEditorDialog(
        stringResource(R.string.your_routine),
        onDismiss,
        canSave = draft.isComplete,
        onSave = { onSave(draft) },
        requirement = stringResource(R.string.choose_at_least_one_learning_day),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
            SessionSizeEditor(draft, onChange = { draft = it }, onSelectionChanged = settings.feedback::selectionChanged)
            LearningDaysPicker(
                draft.learningDays,
                onToggleDay = {
                    draft = draft.toggleDay(it)
                    settings.feedback.selectionChanged()
                },
                onToggleEveryDay = {
                    draft = draft.toggleEveryDay()
                    settings.feedback.selectionChanged()
                },
            )
            ReminderPicker(draft, onChange = { draft = it })
        }
    }
}
