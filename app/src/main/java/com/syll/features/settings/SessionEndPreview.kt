package com.syll.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.syll.R
import com.syll.designsystem.components.ActionContext
import com.syll.designsystem.components.FullScreenDialog
import com.syll.designsystem.components.LocalActionContext
import com.syll.designsystem.components.PinnedActionBar
import com.syll.designsystem.components.PrimaryButton
import com.syll.designsystem.components.TopicChip
import com.syll.features.plan.SyllSwitch
import com.syll.designsystem.components.cardSurface
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.practice.CelebrationMilestone
import com.syll.domain.practice.CelebrationVariant
import com.syll.domain.practice.ResultLabFixture
import com.syll.domain.ranking.TierKey
import com.syll.features.practice.results.PracticeResultsView
import com.syll.features.practice.results.SessionCelebration
import com.syll.features.ranking.nameRes
import com.syll.network.ApiJson
import java.text.NumberFormat

/**
 * iOS `SessionEndPreviewView`, a Settings test tool: the real end-of-session screen with example results and any
 * celebration: a session picks a short one at random, a milestone has its own (ios_app docs/celebration-milestones.md).
 * No session, no API. Variant names are the Rive enum keys, so they're shown as data.
 */
@Composable
fun SessionEndPreview(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val fixtures = remember {
        ResultLabFixture.decode(ApiJson, context.assets.open("results_lab.json").bufferedReader().use { it.readText() })
    }
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    var variant by remember { mutableStateOf(CelebrationVariant.RISE) }
    var perfect by remember { mutableStateOf(false) }
    var words by remember { mutableStateOf(100) }
    var tier by remember { mutableStateOf(TierKey.STEADY_EFFORT) }
    var playing by remember { mutableStateOf<SessionCelebration?>(null) }

    val celebration = when (variant) {
        CelebrationVariant.COUNT -> SessionCelebration(CelebrationMilestone.Words(words), earnedLP = 45)
        CelebrationVariant.COMPLETE -> SessionCelebration(CelebrationMilestone.Collection, collectionName = "Everyday", earnedLP = 45)
        CelebrationVariant.UNLOCK -> SessionCelebration(CelebrationMilestone.Tier(tier.ordinal + 1, tier), earnedLP = 45)
        else -> SessionCelebration(perfect = perfect, earnedLP = 45)
    }

    FullScreenDialog(
        title = stringResource(R.string.end_of_session),
        onDismiss = onDismiss,
        bottomBar = { PinnedActionBar { PrimaryButton(stringResource(R.string.play_animation), onClick = { playing = celebration }) } },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = Spacing.screenGutter, vertical = Spacing.m),
            verticalArrangement = Arrangement.spacedBy(Spacing.l),
        ) {
            Text(stringResource(R.string.plays_the_real_end_screen_with_example_results_a), style = Typography.secondary, color = SyllColors.mutedInk)
            Chips(stringResource(R.string.most_sessions), CelebrationVariant.short, variant, { it.raw }) { variant = it }
            Chips(stringResource(R.string.milestones), CelebrationVariant.entries.filter { !it.isShort }, variant, { it.raw }) { variant = it }
            when (variant) {
                CelebrationVariant.COUNT ->
                    Chips(stringResource(R.string.words_learned), listOf(50, 100, 1000, 10000), words, { numbers.format(it) }) { words = it }
                CelebrationVariant.UNLOCK ->
                    Chips(stringResource(R.string.tier), TierKey.entries.filter { it != TierKey.UNKNOWN }, tier, { stringResource(it.nameRes) }) { tier = it }
                CelebrationVariant.COMPLETE -> Unit
                else -> {
                    val label = stringResource(R.string.perfect_session)
                    Row(Modifier.fillMaxWidth().cardSurface().padding(Spacing.m), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, style = Typography.body.copy(fontWeight = FontWeight.SemiBold), color = SyllColors.ink, modifier = Modifier.weight(1f))
                        SyllSwitch(perfect, { perfect = it }, label)
                    }
                }
            }
        }
    }

    playing?.let { played ->
        // Example results that agree with the title: nothing missed for a perfect session.
        val fixture = fixtures.firstOrNull { it.id == if (played.perfect) "daily-review-only" else "daily-chain" } ?: fixtures.first()
        Dialog(onDismissRequest = { playing = null }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            Box(Modifier.fillMaxSize().background(SyllColors.canvas)) {
                CompositionLocalProvider(LocalActionContext provides ActionContext.PRACTICE) {
                    PracticeResultsView(
                        result = fixture.result,
                        scopeEvents = null,
                        onChooseTopics = null,
                        firstTryCount = 0,
                        onPracticeAgain = null,
                        onDone = { playing = null },
                        fixedVariant = variant,
                        sampleCelebration = played,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Chips(title: String, items: List<T>, selection: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text(title, style = Typography.emphasis, color = SyllColors.ink, modifier = Modifier.semantics { heading() })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            items.forEach { item -> TopicChip(label(item), item == selection, onClick = { onSelect(item) }) }
        }
    }
}
