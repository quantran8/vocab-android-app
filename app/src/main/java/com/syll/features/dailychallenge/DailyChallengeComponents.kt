package com.syll.features.dailychallenge

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.syll.R
import com.syll.app.LocalAppScope
import com.syll.app.LocalDailyChallengeStore
import com.syll.designsystem.components.ActionButton
import com.syll.designsystem.components.ActionButtonKind
import com.syll.designsystem.components.PrimaryButton
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.dailychallenge.DailyChallengeSet
import kotlinx.coroutines.launch

// Pieces of the Puzzle Challenge shared by the play screen and the main screen.

/** iOS `Segment.title` / `Segment.name`: the round's name, also used inside a sentence. */
@Composable
fun DailyChallengeSet.Segment.title(): String = stringResource(
    when (this) {
        DailyChallengeSet.Segment.MATCH -> R.string.match_the_pairs
        DailyChallengeSet.Segment.STRESS -> R.string.word_stress
        DailyChallengeSet.Segment.SPELLING -> R.string.fix_the_spelling
    },
)

/** iOS `Segment.instruction`. */
@Composable
fun DailyChallengeSet.Segment.instruction(): String = stringResource(
    when (this) {
        DailyChallengeSet.Segment.MATCH -> R.string.tap_a_word_then_its_meaning
        DailyChallengeSet.Segment.STRESS -> R.string.tap_the_stressed_syllable
        DailyChallengeSet.Segment.SPELLING -> R.string.tap_the_wrong_letter
    },
)

/** iOS `Segment.systemImage`. */
val DailyChallengeSet.Segment.icon: ImageVector
    get() = when (this) {
        DailyChallengeSet.Segment.MATCH -> Icons.Outlined.Style
        DailyChallengeSet.Segment.STRESS -> Icons.Outlined.GraphicEq
        DailyChallengeSet.Segment.SPELLING -> Icons.Outlined.ContentCut
    }

/** iOS `ReplayRoundText`: what a replay plays: the round the hearts ran out in, or (from an older backend) the whole turn again. */
@Composable
fun ReplayRoundText(
    segment: DailyChallengeSet.Segment?,
    modifier: Modifier = Modifier,
    style: TextStyle = Typography.secondary,
    color: Color = SyllColors.bodyInk,
    textAlign: TextAlign = TextAlign.Center,
) {
    val text = if (segment != null) {
        stringResource(R.string.play_the_x_round_again_with_3_new_hearts_rounds, segment.title())
    } else {
        stringResource(R.string.same_words_3_new_hearts_clear_all_three_rounds_t)
    }
    Text(text, style = style, color = color, textAlign = textAlign, modifier = modifier)
}

/** iOS `ReplayButton`: "Watch an ad to play again", or "Play again" for Premium (and anyone the ad isn't asked of). */
@Composable
fun ReplayButton(modifier: Modifier = Modifier) {
    val store = LocalDailyChallengeStore.current
    val scope = LocalAppScope.current
    val status = store.status
    if (status is DailyChallengeStore.Status.Replay && status.needsAd) {
        ActionButton(
            ActionButtonKind.PRACTICE,
            onClick = { scope.launch { store.askForReplay() } },
            modifier = modifier.fillMaxWidth(),
            enabled = !store.isOpening,
        ) {
            Icon(Icons.Outlined.OndemandVideo, contentDescription = null, Modifier.size(18.dp))
            Text(stringResource(R.string.watch_an_ad_to_play_again), textAlign = TextAlign.Center)
        }
    } else {
        PrimaryButton(
            stringResource(R.string.play_again),
            onClick = { scope.launch { store.askForReplay() } },
            modifier = modifier,
            enabled = !store.isOpening,
            kind = ActionButtonKind.PRACTICE,
        )
    }
}

/** iOS `SampleAdView`: stands in for the rewarded ad; the Lab loads no ads. Full screen, closed only by its button. */
@Composable
fun SampleAdView(onClose: () -> Unit) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(SyllColors.quietSurface)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = Spacing.screenGutter)
                .padding(bottom = Spacing.m),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.l),
        ) {
            Spacer(Modifier.weight(1f))
            Icon(Icons.Outlined.OndemandVideo, contentDescription = null, tint = SyllColors.ink400, modifier = Modifier.size(56.dp))
            Text(stringResource(R.string.sample_ad), style = Typography.screenTitle, color = SyllColors.ink)
            Spacer(Modifier.weight(1f))
            PrimaryButton(stringResource(R.string.s_continue), onClick = onClose)
        }
    }
}
