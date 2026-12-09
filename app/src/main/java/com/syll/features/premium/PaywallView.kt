package com.syll.features.premium

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.syll.BuildConfig
import com.syll.R
import com.syll.app.LocalAppScope
import com.syll.app.LocalLearnerStore
import com.syll.app.LocalPurchaseStore
import com.syll.app.text
import com.syll.designsystem.components.ActionButtonKind
import com.syll.designsystem.components.BackButton
import com.syll.designsystem.components.CardDivider
import com.syll.designsystem.components.FieldErrorText
import com.syll.designsystem.components.PremiumGradient
import com.syll.designsystem.components.PremiumWash
import com.syll.designsystem.components.PremiumWord
import com.syll.designsystem.components.PrimaryButton
import com.syll.designsystem.components.SkeletonBlock
import com.syll.designsystem.components.SkeletonLine
import com.syll.designsystem.components.cardSurface
import com.syll.designsystem.components.skeletonAccessibility
import com.syll.designsystem.components.skeletonSweep
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.motion.MotionSpec
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.tokens.Borders
import com.syll.designsystem.tokens.Radii
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.premium.PremiumOffer
import com.syll.domain.premium.PaywallPlanList
import com.syll.domain.premium.yearlySavingPercent
import kotlinx.coroutines.launch

/** iOS `PaywallReason`: why the paywall opened; it picks the subtitle, so the learner sees the limit they just met. */
sealed interface PaywallReason {
    data object General : PaywallReason
    /** Tried to choose more topics than the free plan allows. */
    data class Topics(val max: Int) : PaywallReason
    /** Tried to switch collection: the free plan keeps the first one saved (`FREE_COLLECTION_LOCKED`). */
    data object Collection : PaywallReason
    /** The free plan's new words are used up. */
    data class Words(val max: Int) : PaywallReason
    /** A free take was checked on the device, without a pronunciation score. */
    data object Speaking : PaywallReason
}

/** iOS `PremiumLinks`: the subscription's terms and privacy policy (`-PtermsUrl`, `-PprivacyPolicyUrl`); empty leaves a link out. */
object PremiumLinks {
    val terms: String? = BuildConfig.TERMS_URL.ifEmpty { null }
    val privacy: String? = BuildConfig.PRIVACY_POLICY_URL.ifEmpty { null }

    /** Google Play's subscription centre, on [productId]'s page when there is one. */
    fun manage(productId: String?, packageName: String): String =
        "https://play.google.com/store/account/subscriptions" + (productId?.let { "?sku=$it&package=$packageName" } ?: "")
}

private enum class PaywallStep { OFFER, COMPARE, PLANS }

/**
 * iOS `PaywallView`: Premium in two steps (redesign v1, 6.1 and 6.2). Step 1 compares Free and Premium (the Premium
 * column a flat Grape block); step 2 lists the plans as rows. Out of free words with the limit offer open, the offer
 * (6.2b) replaces step 1. A full-screen dialog (Android's form of the iOS `.large` sheet): ✕ at the top right, the
 * back arrow on step 2, the Sun Premium button pinned at the bottom. Prices, the trial and the offer's first-year
 * price come from Google Play. It closes itself once the server says the learner is Premium.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaywallView(reason: PaywallReason, onDismiss: () -> Unit) {
    val purchases = LocalPurchaseStore.current
    val learner = LocalLearnerStore.current
    val appScope = LocalAppScope.current
    val motion = LocalMotion.current
    /** Null until the learner moves: the paywall then opens on the offer or the comparison. */
    var chosenStep by rememberSaveable { mutableStateOf<PaywallStep?>(null) }
    var offersLoaded by remember { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var isRedeeming by remember { mutableStateOf(false) }

    val openOffer = learner.openLimitOffer()
    // The limit offer's yearly plan, shown while it lasts and Play gives this account its first-year price.
    val limitOffer = openOffer?.let { open -> purchases.offers.firstOrNull { it.id == open.productId && it.introPrice != null } }
    // Opens on the offer only when the free words ran out. While the products load it holds the offer's place;
    // without a first-year price for this account it falls back to the comparison.
    val firstStep = when {
        reason !is PaywallReason.Words || openOffer == null -> PaywallStep.COMPARE
        !offersLoaded || limitOffer != null -> PaywallStep.OFFER
        else -> PaywallStep.COMPARE
    }
    val step = chosenStep ?: firstStep
    val plans = PaywallPlanList(purchases.offers, learner.paywallProductIds, openOffer?.productId)

    LaunchedEffect(Unit) {
        purchases.clearNotice()
        purchases.loadOffers()
        offersLoaded = true
        if (selectedId == null) {
            val loaded = PaywallPlanList(purchases.offers, learner.paywallProductIds, learner.openLimitOffer()?.productId)
            selectedId = (loaded.subscriptions.firstOrNull { it.period == PremiumOffer.Period.YEAR } ?: loaded.subscriptions.firstOrNull() ?: loaded.lifetime)?.id
        }
    }
    LaunchedEffect(purchases.didUnlock) {
        if (purchases.didUnlock) {
            purchases.acknowledgeUnlock()
            onDismiss()
        }
    }
    // A redeem keeps the paywall up until its own "You’re Premium!" screen is closed.
    LaunchedEffect(learner.isPremium, isRedeeming) {
        if (learner.isPremium && !isRedeeming) onDismiss()
    }
    val listed = plans.subscriptions + listOfNotNull(plans.lifetime)
    val selectedOffer = listed.firstOrNull { it.id == selectedId } ?: listed.firstOrNull()

    Dialog(
        onDismissRequest = { if (step == PaywallStep.PLANS) chosenStep = firstStep else onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize().background(SyllColors.surface)) {
            PremiumWash()
            Scaffold(
                containerColor = Color.Transparent,
                topBar = {
                    TopAppBar(
                        title = {},
                        navigationIcon = { if (step == PaywallStep.PLANS) BackButton({ chosenStep = firstStep }) },
                        actions = {
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.close), tint = SyllColors.ink)
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
                    )
                },
                bottomBar = {
                    // Only the main action is pinned: the Sun Premium button. Restore and redeem sit in the content.
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(SyllColors.surface)
                            .navigationBarsPadding(),
                    ) {
                        CardDivider()
                        Column(
                            Modifier.padding(horizontal = Spacing.screenGutter).padding(top = Spacing.s, bottom = Spacing.xs),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                        ) {
                            val busy = purchases.activity != PurchaseStore.Activity.Idle &&
                                purchases.activity != PurchaseStore.Activity.LoadingOffers
                            when (step) {
                                PaywallStep.COMPARE -> PrimaryButton(
                                    stringResource(R.string.see_plans),
                                    onClick = { chosenStep = PaywallStep.PLANS },
                                    icon = Icons.Filled.WorkspacePremium,
                                    kind = ActionButtonKind.PREMIUM,
                                )
                                PaywallStep.OFFER -> {
                                    if (busy) CircularProgressIndicator(Modifier.size(24.dp), color = SyllColors.mutedInk, strokeWidth = 2.5.dp)
                                    PrimaryButton(
                                        stringResource(R.string.claim_offer),
                                        onClick = { limitOffer?.let { offer -> appScope.launch { purchases.purchase(offer) } } },
                                        icon = Icons.Filled.WorkspacePremium,
                                        enabled = limitOffer != null && purchases.activity == PurchaseStore.Activity.Idle,
                                        kind = ActionButtonKind.PREMIUM,
                                    )
                                }
                                PaywallStep.PLANS -> {
                                    if (busy) CircularProgressIndicator(Modifier.size(24.dp), color = SyllColors.mutedInk, strokeWidth = 2.5.dp)
                                    PrimaryButton(
                                        stringResource(actionTitle(selectedOffer)),
                                        onClick = { selectedOffer?.let { offer -> appScope.launch { purchases.purchase(offer) } } },
                                        icon = Icons.Filled.WorkspacePremium,
                                        enabled = selectedOffer != null && purchases.activity == PurchaseStore.Activity.Idle,
                                        kind = ActionButtonKind.PREMIUM,
                                    )
                                }
                            }
                        }
                    }
                },
            ) { padding ->
                AnimatedContent(
                    step,
                    modifier = Modifier.padding(padding),
                    transitionSpec = { motion.stepTransition(isMovingBack = targetState != PaywallStep.PLANS) },
                    label = "paywallStep",
                ) { shown ->
                    when (shown) {
                        PaywallStep.OFFER -> OfferStep(limitOffer, openOffer?.expiresAt, onOtherPlans = { chosenStep = PaywallStep.PLANS })
                        PaywallStep.COMPARE -> CompareStep(reason)
                        PaywallStep.PLANS -> PlansStep(plans, selectedOffer?.id, onSelect = { selectedId = it }, onRedeem = { isRedeeming = true })
                    }
                }
            }
        }
    }
    if (isRedeeming) RedeemCodeSheet(onDismiss = { isRedeeming = false })
}

/** The pinned action follows the chosen plan. */
private fun actionTitle(offer: PremiumOffer?): Int = when {
    offer?.period == PremiumOffer.Period.LIFETIME -> R.string.buy_lifetime
    offer?.introPrice != null -> R.string.claim_offer
    offer?.freeTrialPeriod != null -> R.string.start_free_trial
    else -> R.string.subscribe
}

// Key visual

/**
 * A fan of vocabulary cards, no Syllie: three solid cards (Grape 500, Coral 400, Sun 400, each on its 700 edge)
 * tilted behind a white word card ("unlimited", its IPA and meaning), with two small Sun sparkles. The cards spread
 * out when the paywall opens; with reduced motion they are already spread.
 */
private enum class KeyVisualSize(val height: androidx.compose.ui.unit.Dp, val scale: Float) {
    FULL(150.dp, 0.8f),
    COMPACT(132.dp, 0.72f),
    /** The plan step, which keeps four plans on one screen. */
    SMALL(72.dp, 0.4f),
}

@Composable
private fun PremiumKeyVisual(size: KeyVisualSize = KeyVisualSize.FULL) {
    val motion = LocalMotion.current
    var spread by remember { mutableStateOf(motion.reduceMotion) }
    LaunchedEffect(Unit) { spread = true }
    val amount by animateFloatAsState(
        if (spread) 1f else 0.15f,
        motion.animation(MotionSpec.Spring(0.55, 0.7)),
        label = "keyVisualSpread",
    )
    Box(
        Modifier
            .fillMaxWidth()
            .height(size.height)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.requiredSize(260.dp, 170.dp).scale(size.scale), contentAlignment = Alignment.Center) {
            BackCard(SyllColors.grape500, SyllColors.grape700, -16f, -44, 6, amount)
            BackCard(SyllColors.coral400, SyllColors.coral700, 13f, 46, 4, amount)
            BackCard(SyllColors.sun400, SyllColors.sun700, -5f, -10, -10, amount)
            WordCard()
            Icon(Icons.Filled.AutoAwesome, null, tint = SyllColors.sun500, modifier = Modifier.offset(108.dp, (-66).dp).size(22.dp))
            Icon(Icons.Filled.AutoAwesome, null, tint = SyllColors.sun500, modifier = Modifier.offset((-104).dp, 60.dp).size(14.dp))
        }
    }
}

@Composable
private fun BackCard(face: Color, edge: Color, rotation: Float, x: Int, y: Int, amount: Float) {
    val shape = RoundedCornerShape(Radii.card)
    Box(
        Modifier
            .offset((x * amount).dp, (y * amount).dp)
            .rotate(rotation * amount)
            .size(168.dp, 113.dp),
    ) {
        Box(Modifier.offset(y = 5.dp).size(168.dp, 108.dp).background(edge, shape))
        Box(Modifier.size(168.dp, 108.dp).background(face, shape))
    }
}

@Composable
private fun WordCard() {
    val shape = RoundedCornerShape(Radii.card)
    Box(Modifier.offset(y = 6.dp).rotate(3f)) {
        // The Stroke edge, 5 dp under the card.
        Box(Modifier.matchParentSize().offset(y = 5.dp).background(SyllColors.stroke, shape))
        Column(
            Modifier
                .width(176.dp)
                .background(SyllColors.surface, shape)
                .border(Borders.card, SyllColors.stroke, shape)
                .padding(horizontal = Spacing.m, vertical = Spacing.m),
        ) {
            Text("unlimited", style = Typography.body.copy(fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp), color = SyllColors.ink)
            Text("/ʌnˈlɪmɪtɪd/", style = Typography.secondary.copy(fontSize = 13.sp), color = SyllColors.mutedInk, modifier = Modifier.padding(top = Spacing.xxs))
            CardDivider(Modifier.padding(top = Spacing.xs))
            Text(
                stringResource(R.string.without_limits),
                style = Typography.secondary.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                color = SyllColors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = Spacing.xs),
            )
        }
    }
}

/** A benefit Premium (or Free) includes: a flat Grape 500 disc with a white check. A missing one: a white ✕ on Ink 200. */
@Composable
private fun BenefitMark(included: Boolean) {
    if (included) {
        Box(Modifier.size(28.dp).background(SyllColors.grape500, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
    } else {
        Box(Modifier.size(24.dp).background(SyllColors.ink200, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Close, null, tint = Color.White, modifier = Modifier.size(13.dp))
        }
    }
}

// Step 1: Free vs Premium

private class BenefitRow(val title: String, val detail: String?, val free: Boolean, val isReason: Boolean = false)

private val rowHeight = 54.dp
private val freeWidth = 78.dp
private val premiumWidth = 96.dp
/** The Grape band around the Premium column's white inside. */
private val band = 7.dp

@Composable
private fun CompareStep(reason: PaywallReason) {
    val learner = LocalLearnerStore.current
    val purchases = LocalPurchaseStore.current
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.screenGutter)
            .padding(bottom = Spacing.l),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PremiumKeyVisual()
        Text(
            "SYLL PREMIUM",
            style = Typography.eyebrow.copy(letterSpacing = Typography.eyebrowTracking.sp),
            color = SyllColors.grape700,
        )
        val headline = stringResource(R.string.learn_without_limits_with)
        Column(
            Modifier.padding(top = Spacing.xs).semantics(mergeDescendants = true) { heading() },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val style = Typography.display.copy(letterSpacing = Typography.displayTracking.sp, textAlign = TextAlign.Center)
            Text(headline, style = style, color = SyllColors.ink)
            PremiumWord(style)
        }
        reasonLine(reason)?.let {
            Text(
                it,
                style = Typography.body,
                color = SyllColors.bodyInk,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = Spacing.xs),
            )
        }
        BenefitTable(rows(reason, learner.freeLimits?.maxNewWords, learner.freeLimits?.maxTopics, learner.profile?.features?.adEverySessions ?: 0), Modifier.padding(top = Spacing.m))
        purchases.notice?.let { FieldErrorText(it.text(), Modifier.padding(top = Spacing.s)) }
    }
}

/** The limit that opened the paywall; nothing for a general upgrade. */
@Composable
private fun reasonLine(reason: PaywallReason): String? = when (reason) {
    PaywallReason.General -> null
    is PaywallReason.Topics -> stringResource(R.string.the_free_plan_includes_x_topics_upgrade_to_learn, reason.max)
    PaywallReason.Collection -> stringResource(R.string.the_free_plan_keeps_the_first_collection_you_cho_2)
    is PaywallReason.Words -> stringResource(R.string.you_ve_learned_your_x_free_words_upgrade_to_keep, reason.max)
    PaywallReason.Speaking -> stringResource(R.string.upgrade_to_get_a_pronunciation_score_and_see_how)
}

/** From what Free has to what it doesn't (✓ before ✕); among the ✕ rows the limit just met leads, in bold with its free amount. */
@Composable
private fun rows(reason: PaywallReason, maxNewWords: Int?, maxTopics: Int?, adEverySessions: Int): List<BenefitRow> {
    val rows = buildList {
        add(BenefitRow(stringResource(R.string.daily_lessons_and_reviews), null, free = true))
        add(
            BenefitRow(
                stringResource(R.string.unlimited_new_words),
                maxNewWords?.let { stringResource(R.string.free_x_words, it) },
                free = false,
                isReason = reason is PaywallReason.Words,
            ),
        )
        // Scope: the free plan keeps one collection and `maxTopics` of its topics.
        add(
            BenefitRow(
                stringResource(R.string.every_collection_and_topic),
                maxTopics?.let { stringResource(R.string.free_1_collection_x_topics, it) },
                free = false,
                isReason = reason is PaywallReason.Topics || reason == PaywallReason.Collection,
            ),
        )
        add(BenefitRow(stringResource(R.string.pronunciation_score), stringResource(R.string.for_every_syllable), free = false, isReason = reason == PaywallReason.Speaking))
        if (adEverySessions > 0) add(BenefitRow(stringResource(R.string.no_ads), null, free = false))
    }
    return rows.filter { it.free } + rows.filter { !it.free && it.isReason } + rows.filter { !it.free && !it.isReason }
}

@Composable
private fun BenefitTable(rows: List<BenefitRow>, modifier: Modifier = Modifier) {
    val summary = stringResource(R.string.premium_includes_every_benefit_in_the_list_the_f)
    Row(
        modifier
            .fillMaxWidth()
            .padding(bottom = band)
            .clearAndSetSemantics { contentDescription = summary },
        verticalAlignment = Alignment.Bottom,
    ) {
        // Benefits
        Column(Modifier.weight(1f)) {
            Box(Modifier.fillMaxWidth().defaultMinSize(minHeight = 44.dp).padding(bottom = Spacing.xs), contentAlignment = Alignment.BottomStart) {
                Text(stringResource(R.string.benefits), style = Typography.body.copy(fontWeight = FontWeight.ExtraBold), color = SyllColors.ink)
            }
            rows.forEach { row ->
                Column(Modifier.fillMaxWidth().height(rowHeight)) {
                    CardDivider()
                    Column(Modifier.fillMaxSize().padding(end = Spacing.xs), verticalArrangement = Arrangement.Center) {
                        Text(
                            row.title,
                            style = Typography.secondary.copy(fontWeight = if (row.isReason) FontWeight.Bold else FontWeight.Normal),
                            color = SyllColors.ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (row.isReason && row.detail != null) {
                            Text(row.detail, style = Typography.caption, color = SyllColors.mutedInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // Free: an Ink 50 strip, a little shorter than Premium.
        Column(
            Modifier
                .width(freeWidth)
                .background(SyllColors.ink50, RoundedCornerShape(topStart = Radii.tile + 2.dp, topEnd = Radii.tile + 2.dp)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth().defaultMinSize(minHeight = 40.dp).padding(bottom = Spacing.xs), contentAlignment = Alignment.BottomCenter) {
                Text(stringResource(R.string.free), style = Typography.secondary.copy(fontWeight = FontWeight.Bold), color = SyllColors.mutedInk, maxLines = 1)
            }
            rows.forEach { row ->
                Column(Modifier.fillMaxWidth().height(rowHeight)) {
                    Box(Modifier.fillMaxWidth().height(Borders.hairline).background(SyllColors.surface))
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { BenefitMark(row.free) }
                }
            }
        }

        // Premium: a taller flat Grape 500 block, its title in white on the band, a white inside for the checks.
        Column(
            Modifier
                .width(premiumWidth)
                .offset(y = band)
                .background(SyllColors.grape500, RoundedCornerShape(Radii.card)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth().defaultMinSize(minHeight = 54.dp).padding(bottom = Spacing.xs), contentAlignment = Alignment.BottomCenter) {
                Text("Premium", style = Typography.body.copy(fontWeight = FontWeight.ExtraBold), color = Color.White, maxLines = 1)
            }
            Column(
                Modifier
                    .padding(start = band, end = band, bottom = band)
                    .background(SyllColors.surface, RoundedCornerShape(Radii.card - band)),
            ) {
                rows.forEachIndexed { index, _ ->
                    Column(Modifier.fillMaxWidth().height(rowHeight)) {
                        if (index > 0) CardDivider()
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { BenefitMark(true) }
                    }
                }
            }
        }
    }
}

// Step 2: plans

@Composable
private fun PlansStep(plans: PaywallPlanList, selectedId: String?, onSelect: (String) -> Unit, onRedeem: () -> Unit) {
    val purchases = LocalPurchaseStore.current
    val learner = LocalLearnerStore.current
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.screenGutter)
            .padding(bottom = Spacing.l),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PremiumKeyVisual(KeyVisualSize.SMALL)
        Text(
            premiumTitle(stringResource(R.string.choose_your_x_plan)),
            style = Typography.display.copy(letterSpacing = Typography.displayTracking.sp),
            color = SyllColors.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = Spacing.xxs).semantics { heading() },
        )
        Text(
            stringResource(R.string.learn_without_limits_cancel_anytime),
            style = Typography.body,
            color = SyllColors.bodyInk,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = Spacing.xs),
        )

        val listed = plans.subscriptions + listOfNotNull(plans.lifetime)
        if (listed.isEmpty()) {
            if (purchases.activity == PurchaseStore.Activity.LoadingOffers) {
                PlanRowsSkeleton(Modifier.padding(top = Spacing.m))
            }
        } else {
            val selected = listed.firstOrNull { it.id == selectedId } ?: listed.first()
            // The real yearly saving, against the plans the paywall lists (not the limit offer's product).
            val yearlySaving = purchases.offers.filter { it.id in learner.paywallProductIds }.yearlySavingPercent
            Column(Modifier.padding(top = Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                plans.subscriptions.forEach { offer ->
                    PlanRow(offer, yearlySaving, isOn = offer.id == selected.id, onClick = { onSelect(offer.id) })
                }
                plans.lifetime?.let { lifetime ->
                    PayOnceDivider()
                    PlanRow(lifetime, null, isOn = lifetime.id == selected.id, onClick = { onSelect(lifetime.id) })
                }
            }
        }

        purchases.notice?.let { FieldErrorText(it.text(), Modifier.padding(top = Spacing.s)) }

        Column(Modifier.padding(top = Spacing.m), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Text(
                stringResource(
                    if (plans.lifetime != null) R.string.subscriptions_renew_automatically_google_play_lifetime
                    else R.string.subscriptions_renew_automatically_google_play,
                ),
                style = Typography.caption,
                color = SyllColors.mutedInk,
                textAlign = TextAlign.Center,
            )
            PaywallLinks(onRedeem)
        }
    }
}

/** Restore, redeem (while the server allows it), Terms and Privacy. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaywallLinks(onRedeem: (() -> Unit)?) {
    val purchases = LocalPurchaseStore.current
    val learner = LocalLearnerStore.current
    val appScope = LocalAppScope.current
    val context = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.m, Alignment.CenterHorizontally)) {
        LegalLink(stringResource(R.string.restore_purchases), enabled = purchases.activity == PurchaseStore.Activity.Idle) {
            appScope.launch { purchases.restore() }
        }
        if (learner.canRedeem && onRedeem != null) LegalLink(stringResource(R.string.have_a_code), onClick = onRedeem)
        PremiumLinks.terms?.let { url -> LegalLink(stringResource(R.string.terms_of_use)) { context.openUrl(url) } }
        PremiumLinks.privacy?.let { url -> LegalLink(stringResource(R.string.privacy_policy)) { context.openUrl(url) } }
    }
}

@Composable
private fun PayOnceDivider() {
    Row(Modifier.padding(top = Spacing.xxs), horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
        CardDivider(Modifier.weight(1f))
        Text(stringResource(R.string.or_pay_once), style = Typography.caption.copy(fontWeight = FontWeight.SemiBold), color = SyllColors.mutedInk, maxLines = 1)
        CardDivider(Modifier.weight(1f))
    }
}

/** "Choose your Premium plan" with "Premium" in the signature gradient. */
private fun premiumTitle(template: String): AnnotatedString {
    val parts = template.split("%1\$s", limit = 2)
    return buildAnnotatedString {
        append(parts[0])
        withStyle(SpanStyle(brush = PremiumGradient.accent)) { append("Premium") }
        if (parts.size > 1) append(parts[1])
    }
}

@Composable
private fun LegalLink(
    title: String,
    enabled: Boolean = true,
    style: androidx.compose.ui.text.TextStyle = Typography.caption.copy(fontWeight = FontWeight.SemiBold),
    onClick: () -> Unit,
) {
    Text(
        title,
        style = style,
        color = SyllColors.link,
        modifier = Modifier
            .defaultMinSize(minHeight = Spacing.minTouchTarget)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = enabled, onClick = onClick)
            .padding(vertical = Spacing.s),
    )
}

fun android.content.Context.openUrl(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** The plan rows while Google Play answers. */
@Composable
private fun PlanRowsSkeleton(modifier: Modifier = Modifier) {
    Column(modifier.skeletonAccessibility(), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        repeat(3) {
            Row(
                Modifier.fillMaxWidth().cardSurface().skeletonSweep().padding(horizontal = Spacing.m, vertical = Spacing.s),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkeletonBlock(28.dp, width = 28.dp, radius = 14.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                    SkeletonLine(Typography.wordClass, 96.dp)
                    SkeletonLine(Typography.caption, 128.dp)
                }
                SkeletonLine(Typography.stat, 88.dp)
            }
        }
    }
}

/**
 * One plan per row so four fit without scrolling: the tick leading, name and one detail line, the price per month
 * trailing. Chosen: Grape 50 with a 2 dp Grape 500 border and a Grape check; the others white, Stroke, an empty ring.
 * Only the yearly row carries a Coral saving pill over its top edge (the offer's row: its first-year discount).
 */
@Composable
private fun PlanRow(offer: PremiumOffer, yearlySaving: Int?, isOn: Boolean, onClick: () -> Unit) {
    val motion = LocalMotion.current
    val locale = LocalConfiguration.current.locales[0]
    val shape = RoundedCornerShape(Radii.card)
    val saving = when {
        offer.period != PremiumOffer.Period.YEAR -> null
        offer.introPrice != null -> offer.introSavingPercent
        else -> yearlySaving
    }
    val fill by androidx.compose.animation.animateColorAsState(
        if (isOn) SyllColors.grape50 else SyllColors.surface,
        motion.animation(MotionTokens.snap),
        label = "planFill",
    )
    Box(Modifier.padding(top = if (saving == null) 0.dp else Spacing.xs)) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(fill, shape)
                .border(Borders.card, if (isOn) SyllColors.grape500 else SyllColors.stroke, shape)
                .selectable(selected = isOn, onClick = onClick)
                .padding(horizontal = Spacing.m, vertical = Spacing.s),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isOn) BenefitMark(true) else Box(Modifier.size(28.dp).border(Borders.card, SyllColors.ink300, CircleShape))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(planName(offer), style = Typography.wordClass.copy(fontWeight = FontWeight.Bold), color = SyllColors.ink)
                planDetail(offer)?.let {
                    Text(it, style = Typography.caption.copy(fontFeatureSettings = "tnum"), color = SyllColors.mutedInk)
                }
                offer.freeTrialPeriod?.let { PremiumText.trialLength(it, locale) }?.let { trial ->
                    Text(
                        stringResource(R.string.x_free_then_x, trial, offer.displayPrice),
                        style = Typography.micro.copy(fontWeight = FontWeight.Bold),
                        color = SyllColors.grape800,
                        modifier = Modifier
                            .padding(top = Spacing.xxs)
                            .background(SyllColors.grape100, CircleShape)
                            .padding(horizontal = Spacing.xs, vertical = Spacing.xxs),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    PremiumText.introMonthlyPrice(offer, locale) ?: PremiumText.monthlyPrice(offer, locale),
                    style = Typography.body.copy(fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp, fontFeatureSettings = "tnum"),
                    color = SyllColors.ink,
                    maxLines = 1,
                )
                when (offer.period) {
                    PremiumOffer.Period.LIFETIME -> stringResource(R.string.one_time)
                    PremiumOffer.Period.OTHER -> null
                    else -> stringResource(R.string.month_2)
                }?.let { Text(it, style = Typography.caption.copy(fontWeight = FontWeight.SemiBold), color = SyllColors.mutedInk) }
            }
        }
        if (saving != null) SavingPill(saving, Modifier.align(Alignment.TopEnd).offset(x = -Spacing.m, y = (-14).dp))
    }
}

@Composable
private fun SavingPill(percent: Int, modifier: Modifier) {
    Box(
        modifier
            .height(28.dp)
            .widthIn(min = 28.dp)
            .background(SyllColors.coral500, CircleShape)
            .padding(horizontal = Spacing.s),
        contentAlignment = Alignment.Center,
    ) {
        Text(stringResource(R.string.save_x_x, percent), style = Typography.micro.copy(fontWeight = FontWeight.Bold), color = Color.White)
    }
}

@Composable
private fun planName(offer: PremiumOffer): String = when (offer.period) {
    PremiumOffer.Period.YEAR -> stringResource(R.string.yearly)
    PremiumOffer.Period.SIX_MONTHS -> stringResource(R.string.s_6_months)
    PremiumOffer.Period.MONTH -> stringResource(R.string.monthly)
    PremiumOffer.Period.LIFETIME -> stringResource(R.string.lifetime)
    PremiumOffer.Period.OTHER -> offer.displayName
}

@Composable
private fun planDetail(offer: PremiumOffer): String? {
    offer.introPrice?.let { return stringResource(R.string.x_first_year_then_x_year, it.displayPrice, offer.displayPrice) }
    return when (offer.period) {
        PremiumOffer.Period.YEAR -> stringResource(R.string.x_year, offer.displayPrice)
        PremiumOffer.Period.SIX_MONTHS -> stringResource(R.string.x_6_months, offer.displayPrice)
        PremiumOffer.Period.MONTH -> stringResource(R.string.billed_monthly)
        PremiumOffer.Period.LIFETIME -> stringResource(R.string.no_renewal)
        PremiumOffer.Period.OTHER -> null
    }
}

// The limit offer (6.2b)

/**
 * Shown once the free words run out, while the server's deadline lasts: one plan, the first year at its introductory
 * price against the plan's own price, the deadline as a real time (never a ticking countdown), and the way to every
 * plan. [offer] is null while Google Play answers.
 */
@Composable
private fun OfferStep(offer: PremiumOffer?, expiresAt: java.time.Instant?, onOtherPlans: () -> Unit) {
    val learner = LocalLearnerStore.current
    val purchases = LocalPurchaseStore.current
    val locale = LocalConfiguration.current.locales[0]
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.screenGutter)
            .padding(bottom = Spacing.l),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PremiumKeyVisual(KeyVisualSize.COMPACT)
        Text(
            stringResource(R.string.an_offer_for_you).uppercase(locale),
            style = Typography.eyebrow.copy(letterSpacing = Typography.eyebrowTracking.sp),
            color = SyllColors.grape700,
        )
        val saving = offer?.introSavingPercent
        Text(
            premiumTitle(
                if (saving != null) stringResource(R.string.your_first_year_of_x_x_x_off, "%1\$s", saving)
                else stringResource(R.string.your_first_year_of_x_for_less),
            ),
            style = Typography.display.copy(letterSpacing = Typography.displayTracking.sp),
            color = SyllColors.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = Spacing.xs).semantics { heading() },
        )
        learner.freeLimits?.maxNewWords?.let { max ->
            Text(
                stringResource(R.string.you_ve_learned_your_x_free_words_keep_learning_w, max),
                style = Typography.body,
                color = SyllColors.bodyInk,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = Spacing.xs),
            )
        }

        val intro = offer?.introPrice
        if (offer != null && intro != null) {
            OfferCard(offer, intro, Modifier.padding(top = Spacing.l))
        } else {
            PlanRowsSkeleton(Modifier.padding(top = Spacing.l))
        }

        expiresAt?.let { deadline ->
            Row(
                Modifier.padding(top = Spacing.m),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Schedule, null, tint = SyllColors.bodyInk, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(R.string.offer_ends_x, offerDeadline(deadline, locale)),
                    style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold),
                    color = SyllColors.bodyInk,
                )
            }
        }

        purchases.notice?.let { FieldErrorText(it.text(), Modifier.padding(top = Spacing.s)) }

        LegalLink(stringResource(R.string.see_other_plans), style = Typography.body.copy(fontWeight = FontWeight.SemiBold), onClick = onOtherPlans)

        offer?.let {
            Text(
                stringResource(R.string.renews_at_x_a_year_google_play, it.displayPrice),
                style = Typography.caption,
                color = SyllColors.mutedInk,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = Spacing.xs),
            )
        }
        Box(Modifier.padding(top = Spacing.s)) { PaywallLinks(onRedeem = null) }
    }
}

/** The one plan, chosen: Grape 50, 2 dp Grape 500. The struck price is what the learner pays without the offer. */
@Composable
private fun OfferCard(offer: PremiumOffer, intro: PremiumOffer.IntroPrice, modifier: Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    val shape = RoundedCornerShape(Radii.card)
    Box(modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(SyllColors.grape50, shape)
                .border(Borders.card, SyllColors.grape500, shape)
                .padding(Spacing.m)
                .semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
        ) {
            Text(stringResource(R.string.yearly_first_year), style = Typography.wordClass.copy(fontWeight = FontWeight.Bold), color = SyllColors.ink)
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalAlignment = Alignment.Bottom) {
                Text(
                    intro.displayPrice,
                    style = Typography.body.copy(fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1).sp, fontFeatureSettings = "tnum"),
                    color = SyllColors.ink,
                    maxLines = 1,
                )
                Text(
                    offer.displayPrice,
                    style = Typography.body.copy(textDecoration = TextDecoration.LineThrough, fontFeatureSettings = "tnum"),
                    color = SyllColors.ink400,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = Spacing.xxs),
                )
            }
            PremiumText.introMonthlyPrice(offer, locale)?.let {
                Text(stringResource(R.string.just_x_month, it), style = Typography.secondary.copy(fontFeatureSettings = "tnum"), color = SyllColors.bodyInk)
            }
            CardDivider(Modifier.padding(top = Spacing.xs))
            Text(
                stringResource(R.string.from_the_second_year_x_year_cancel_anytime, offer.displayPrice),
                style = Typography.caption.copy(fontFeatureSettings = "tnum"),
                color = SyllColors.mutedInk,
                modifier = Modifier.padding(top = Spacing.xxs),
            )
        }
        offer.introSavingPercent?.let { SavingPill(it, Modifier.align(Alignment.TopEnd).offset(x = -Spacing.m, y = (-14).dp)) }
    }
}

/** "21:30, Thursday 10 Dec" in the learner's language and zone. */
private fun offerDeadline(instant: java.time.Instant, locale: java.util.Locale): String {
    val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "HHmmEEEEdMMM")
    return java.time.format.DateTimeFormatter.ofPattern(pattern, locale).format(instant.atZone(java.time.ZoneId.systemDefault()))
}
