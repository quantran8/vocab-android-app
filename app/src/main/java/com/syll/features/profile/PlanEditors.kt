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
        bottomBar = {
            PinnedActionBar {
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

/** iOS `EditLevelView`: take the placement test, or choose the level. */
@Composable
fun EditLevelSheet(initial: CefrLevel?, onSave: suspend (CefrLevel) -> Unit, onPlaced: () -> Unit, onDismiss: () -> Unit) {
    val settings = LocalAppSettingsStore.current
    val placement = LocalPlacementTestStore.current
    /** What the server holds. A finished test changes it while this sheet stays open. */
    var saved by remember { mutableStateOf(initial) }
    var draft by remember { mutableStateOf(initial) }
    var isTakingTest by remember { mutableStateOf(false) }

    PlanEditorDialog(
        stringResource(R.string.your_level),
        onDismiss,
        canSave = draft != null && draft != saved,
        onSave = { draft?.let { onSave(it) } },
        requirement = stringResource(R.string.choose_your_level),
    ) {
        PlacementTestCard(onClick = {
            placement.start()
            isTakingTest = true
        })
        Eyebrow(stringResource(R.string.or_choose_it_yourself), Modifier.padding(top = Spacing.l, bottom = Spacing.xs))
        LevelList(draft) { level ->
            if (level != draft) {
                draft = level
                settings.feedback.selectionChanged()
            }
        }
    }

    // The test covers the whole screen, over the sheet.
    if (isTakingTest) {
        Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            Box(Modifier.fillMaxSize().background(SyllColors.canvas)) {
                PlacementTestView(
                    doneTitle = stringResource(R.string.done),
                    onDone = {
                        isTakingTest = false
                        onPlaced()
                    },
                    onChooseLevel = { result ->
                        result?.let {
                            saved = it.proficiencyLevel
                            draft = it.proficiencyLevel
                        }
                        isTakingTest = false
                    },
                    onLeave = { isTakingTest = false },
                )
            }
        }
    }
}

/** Names at most this many dropped topics; beyond that the list would swamp the pinned bar. */
private const val NAMED_DROP_LIMIT = 2

/** iOS `EditFocusView`: the collection and its topics; the routine is untouched. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditFocusSheet(initial: LearningPreferences, onSave: suspend (LearningPreferences) -> Unit, onDismiss: () -> Unit) {
    val settings = LocalAppSettingsStore.current
    val learner = LocalLearnerStore.current
    var draft by remember { mutableStateOf(initial) }
    var paywallReason by remember { mutableStateOf<PaywallReason?>(null) }
    val maxTopics = learner.maxTopics
    val withinLimit = maxTopics?.let { draft.topicIds.size <= it } ?: true
    // Topics the draft drops that the learner has learned from: their words stay in review.
    val dropped = TopicCatalog.topics(initial.topicIds - draft.topicIds).filter { (it.learned ?: 0) > 0 }
    val locale = LocalConfiguration.current.locales[0]

    PlanEditorDialog(
        stringResource(R.string.your_focus),
        onDismiss,
        canSave = draft.isComplete && withinLimit,
        onSave = { onSave(draft) },
        notes = {
            if (dropped.isNotEmpty()) {
                val note = if (dropped.size <= NAMED_DROP_LIMIT) {
                    val collection = initial.collection
                    val names = dropped.map { topic -> collection?.let { topic.displayName(it) } ?: topic.name }
                    stringResource(R.string.words_you_learned_in_x_will_still_come_back_for, ListFormatter.getInstance(locale).format(names))
                } else {
                    stringResource(R.string.words_you_learned_in_the_topics_you_removed_will)
                }
                Text(note, style = Typography.micro, color = SyllColors.mutedInk, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
            if (!withinLimit && maxTopics != null) {
                // A scope kept from Premium can stay, but saving needs it within the free limit.
                Text(
                    stringResource(R.string.the_free_plan_includes_x_topics_remove_some_to_s, maxTopics),
                    style = Typography.micro.copy(fontWeight = FontWeight.SemiBold),
                    color = SyllColors.errorInk,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextLink(
                    stringResource(R.string.get_premium),
                    onClick = { paywallReason = PaywallReason.Topics(maxTopics) },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    color = SyllColors.grape600,
                    icon = Icons.Outlined.WorkspacePremium,
                )
            } else if (draft.topicIds.isNotEmpty()) {
                Text(
                    stringResource(R.string.x_topics_selected, draft.topicIds.size),
                    style = Typography.micro.copy(fontWeight = FontWeight.SemiBold),
                    color = SyllColors.mutedInk,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        requirement = stringResource(R.string.choose_at_least_one_topic),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                PlanSectionTitle(stringResource(R.string.collection))
                // Switching collection clears the topics. A free learner stays on the saved collection.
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
                                    settings.feedback.selectionChanged()
                                }
                            },
                            mark = CollectionMarkColor.color(collection),
                            isLocked = isLocked,
                        )
                    }
                }
            }
            draft.collection?.let { collection ->
                TopicPicker(
                    collection = collection,
                    selectedIds = draft.topicIds,
                    onToggleTopic = { id ->
                        val toggled = draft.toggleTopic(id, maxTopics)
                        if (toggled != null) {
                            draft = toggled
                            settings.feedback.selectionChanged()
                        } else if (maxTopics != null) {
                            paywallReason = PaywallReason.Topics(maxTopics)
                        }
                    },
                    onToggleAll = {
                        draft = draft.toggleAllTopics(maxTopics)
                        settings.feedback.selectionChanged()
                    },
                    maxTopics = maxTopics,
                )
            }
        }
    }
    paywallReason?.let { PaywallView(it, onDismiss = { paywallReason = null }) }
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
