package com.syll.features.ranking

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syll.R
import com.syll.designsystem.components.CardDivider
import com.syll.designsystem.components.Illustration
import com.syll.designsystem.components.ProgressTrack
import com.syll.designsystem.components.SyllieMood
import com.syll.designsystem.components.cardSurface
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.motion.symbolBounceOnce
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.ranking.NextTier
import com.syll.domain.ranking.SessionEffort
import com.syll.domain.ranking.TierBadge
import com.syll.domain.ranking.TierKey
import com.syll.domain.ranking.TierSummary
import com.syll.features.practice.SyllieReactionView

// region Tier presentation

/** iOS `TierKey.name`. */
val TierKey.nameRes: Int
    get() = when (this) {
        TierKey.FIRST_STEPS -> R.string.first_steps
        TierKey.IN_MOTION -> R.string.in_motion
        TierKey.BUILDING_UP -> R.string.building_up
        TierKey.STEADY_EFFORT -> R.string.steady_effort
        TierKey.COMMITTED -> R.string.committed
        TierKey.DEDICATED -> R.string.dedicated
        TierKey.LASTING_MARK -> R.string.lasting_mark
        TierKey.UNKNOWN -> R.string.new_milestone
    }

/** iOS `TierKey.story`: recognises the effort; never claims a level of English or words remembered. */
val TierKey.storyRes: Int
    get() = when (this) {
        TierKey.FIRST_STEPS -> R.string.you_ve_started_putting_effort_into_your_learning
        TierKey.IN_MOTION -> R.string.your_sessions_are_adding_up_into_your_first_stre
        TierKey.BUILDING_UP -> R.string.small_sessions_have_added_up_to_a_clear_achievem
        TierKey.STEADY_EFFORT -> R.string.you_ve_learned_on_many_different_days_at_your_ow
        TierKey.COMMITTED -> R.string.you_ve_put_in_real_effort_and_keep_building_this
        TierKey.DEDICATED -> R.string.a_milestone_for_the_long_stretch_you_ve_given_to
        TierKey.LASTING_MARK -> R.string.your_effort_has_become_a_lasting_mark_on_your_jo
        TierKey.UNKNOWN -> R.string.keep_going_at_your_own_pace
    }

/** iOS `Illustration.tierBadge(level:key:)`. A key this build doesn't know (a Tier added on the server) falls back to its level. */
fun Illustration.Companion.tierBadge(level: Int, key: TierKey?): Illustration {
    if (level <= 0) return Illustration.TIER_NONE
    return when (key) {
        TierKey.FIRST_STEPS -> Illustration.TIER_1
        TierKey.IN_MOTION -> Illustration.TIER_2
        TierKey.BUILDING_UP -> Illustration.TIER_3
        TierKey.STEADY_EFFORT -> Illustration.TIER_4
        TierKey.COMMITTED -> Illustration.TIER_5
        TierKey.DEDICATED -> Illustration.TIER_6
        TierKey.LASTING_MARK -> Illustration.TIER_7
        TierKey.UNKNOWN, null -> {
            val byLevel = listOf(
                Illustration.TIER_1, Illustration.TIER_2, Illustration.TIER_3, Illustration.TIER_4,
                Illustration.TIER_5, Illustration.TIER_6, Illustration.TIER_7,
            )
            byLevel[minOf(level, byLevel.size) - 1]
        }
    }
}

val TierKey.mood: SyllieMood
    get() = when (this) {
        TierKey.FIRST_STEPS, TierKey.IN_MOTION, TierKey.UNKNOWN -> SyllieMood.HAPPY
        TierKey.BUILDING_UP, TierKey.STEADY_EFFORT -> SyllieMood.HAPPY_PUFF
        TierKey.COMMITTED, TierKey.DEDICATED, TierKey.LASTING_MARK -> SyllieMood.PROUD
    }

// endregion

// region Avatar

/** iOS `AvatarPattern`: the background behind the name's first letter. [letter] is white on dark patterns, ink on light ones. */
class AvatarPattern(@DrawableRes val drawable: Int, val letter: Color)

/** Avatar keys come from the server's allowlist. The first twelve kept the names of the art they replaced. */
object AvatarStyle {
    val byKey: Map<String, AvatarPattern> = mapOf(
        "syllie_sunny" to AvatarPattern(R.drawable.avatar_arc, Color.White),
        "syllie_sleepy" to AvatarPattern(R.drawable.avatar_half, SyllColors.ink950),
        "syllie_curious" to AvatarPattern(R.drawable.avatar_wave, Color.White),
        "syllie_brave" to AvatarPattern(R.drawable.avatar_steps, SyllColors.ink950),
        "syllie_calm" to AvatarPattern(R.drawable.avatar_ring, Color.White),
        "syllie_cheerful" to AvatarPattern(R.drawable.avatar_leaf, SyllColors.ink950),
        "syllie_thinker" to AvatarPattern(R.drawable.avatar_bands, SyllColors.ink950),
        "syllie_explorer" to AvatarPattern(R.drawable.avatar_lens, Color.White),
        "syllie_reader" to AvatarPattern(R.drawable.avatar_disc, SyllColors.ink950),
        "syllie_artist" to AvatarPattern(R.drawable.avatar_peak, Color.White),
        "syllie_sporty" to AvatarPattern(R.drawable.avatar_scallop, SyllColors.ink950),
        "syllie_starry" to AvatarPattern(R.drawable.avatar_columns, SyllColors.ink950),
        "pattern_sunrise" to AvatarPattern(R.drawable.avatar_sunrise, SyllColors.ink950),
        "pattern_hills" to AvatarPattern(R.drawable.avatar_hills, SyllColors.ink950),
        "pattern_weave" to AvatarPattern(R.drawable.avatar_weave, Color.White),
        "pattern_diamond" to AvatarPattern(R.drawable.avatar_diamond, SyllColors.ink950),
        "pattern_orbit" to AvatarPattern(R.drawable.avatar_orbit, Color.White),
        "pattern_sash" to AvatarPattern(R.drawable.avatar_sash, SyllColors.ink950),
        "pattern_sunburst" to AvatarPattern(R.drawable.avatar_sunburst, SyllColors.ink950),
        "pattern_tide" to AvatarPattern(R.drawable.avatar_tide, Color.White),
        "pattern_arch" to AvatarPattern(R.drawable.avatar_arch, SyllColors.ink950),
        "pattern_corners" to AvatarPattern(R.drawable.avatar_corners, Color.White),
        "pattern_sparkles" to AvatarPattern(R.drawable.avatar_sparkles, SyllColors.ink950),
        "pattern_dunes" to AvatarPattern(R.drawable.avatar_dunes, Color.White),
    )
}

/**
 * iOS `AvatarView`: the first letter of the learner's public [name] on the pattern they chose. A missing or unknown key
 * shows the letter on plain Blue 100. [cornerRadius] null draws a circle.
 */
@Composable
fun AvatarView(key: String, name: String, modifier: Modifier = Modifier, size: Dp = Spacing.iconBadge, cornerRadius: Dp? = null) {
    val shape: Shape = cornerRadius?.let { RoundedCornerShape(it) } ?: CircleShape
    val pattern = AvatarStyle.byKey[key]
    Box(
        modifier.size(size).clip(shape).background(SyllColors.blue100).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        pattern?.let { Image(painterResource(it.drawable), contentDescription = null, modifier = Modifier.fillMaxSize()) }
        // In dp, not the font scale: the pattern keeps exactly this much room clear behind the letter.
        val fontSize = with(LocalDensity.current) { (size * 0.46f).toSp() }
        Text(
            name.take(1).uppercase(),
            style = Typography.body.copy(fontSize = fontSize, lineHeight = fontSize, fontWeight = FontWeight.ExtraBold),
            color = pattern?.letter ?: SyllColors.blue700,
        )
    }
}

// endregion

/** iOS `ProfileTierCard`: current Tier, LP toward the next one and a Sun progress bar. */
@Composable
fun ProfileTierCard(summary: TierSummary, next: NextTier?, modifier: Modifier = Modifier) {
    val key = summary.key.takeIf { summary.level > 0 }
    Column(
        modifier.cardSurface().padding(Spacing.m).semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            Image(
                painterResource(Illustration.tierBadge(summary.level, key).drawable),
                contentDescription = null,
                modifier = Modifier.size(Spacing.iconBadge),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                Text(stringResource(key?.nameRes ?: R.string.no_tier_yet), style = Typography.emphasis, color = SyllColors.ink)
                Text(
                    if (next != null) stringResource(R.string.progress_to_x, stringResource((next.key ?: TierKey.UNKNOWN).nameRes)) else stringResource(R.string.current_tier),
                    style = Typography.micro,
                    color = SyllColors.mutedInk,
                )
            }
            if (next != null) {
                Text(
                    stringResource(R.string.x_x_lp, summary.lifetimeLP, next.minLifetimeLP),
                    style = Typography.secondary.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                    color = SyllColors.ink,
                    maxLines = 1,
                )
            }
        }
        if (next != null) {
            val fraction = if (next.minLifetimeLP > 0) minOf(summary.lifetimeLP.toFloat() / next.minLifetimeLP, 1f) else 1f
            ProgressTrack(fraction, height = Spacing.s - 2.dp, color = SyllColors.reward)
        } else if (key != null) {
            Text(stringResource(R.string.you_ve_reached_the_highest_tier_your_lp_keeps_ad), style = Typography.micro, color = SyllColors.mutedInk)
        }
    }
}

/** iOS `TierBadgeIcon`: the lifetime-Tier badge beside a name on a leaderboard row. Level 0 shows nothing. */
@Composable
fun TierBadgeIcon(badge: TierBadge) {
    if (badge.level <= 0) return
    Image(
        painterResource(Illustration.tierBadge(badge.level, badge.key).drawable),
        contentDescription = stringResource((badge.key ?: TierKey.UNKNOWN).nameRes),
        modifier = Modifier.size(Spacing.l),
    )
}

/** iOS Home `lpPill`: the learner's lifetime LP, the only number at the top of Home. */
@Composable
fun LifetimeLPPill(lp: Int, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.x_lp, lp)
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    Row(
        modifier
            .height(Spacing.l + Spacing.xs)
            .background(SyllColors.rewardSurface, CircleShape)
            .padding(horizontal = Spacing.s)
            .clearAndSetSemantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Bolt, null, tint = SyllColors.reward, modifier = Modifier.size(14.dp))
        com.syll.designsystem.motion.RollingNumber(
            value = lp,
            text = { java.text.NumberFormat.getIntegerInstance(locale).format(it) },
            style = Typography.secondary.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
            color = SyllColors.rewardInk,
        )
    }
}
