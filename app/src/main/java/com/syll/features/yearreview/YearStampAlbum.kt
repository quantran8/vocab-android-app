package com.syll.features.yearreview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syll.R
import com.syll.app.LocalYearReviewStore
import com.syll.designsystem.components.ActionButtonKind
import com.syll.designsystem.components.FullScreenDialog
import com.syll.designsystem.components.PageScaffold
import com.syll.designsystem.components.PrimaryButton
import com.syll.designsystem.components.SecondaryButton
import com.syll.designsystem.components.SectionTitle
import com.syll.designsystem.components.SkeletonBlock
import com.syll.designsystem.components.StatusPill
import com.syll.designsystem.components.StatusPillTone
import com.syll.designsystem.components.StatusScreen
import com.syll.designsystem.components.TextLink
import com.syll.designsystem.components.cardSurface
import com.syll.designsystem.components.pressScaleClickable
import com.syll.designsystem.components.skeletonAccessibility
import com.syll.designsystem.components.skeletonSweep
import com.syll.designsystem.tokens.Radii
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.yearreview.YearEdition
import com.syll.domain.yearreview.YearPeriod
import com.syll.domain.yearreview.YearReview
import com.syll.domain.yearreview.YearReviewResponse
import com.syll.features.journey.formatNumber
import kotlinx.coroutines.launch
import com.syll.features.journey.appLocale

// iOS `YearStampAlbum.swift`: the stamp album (ios_app docs/ui-mockup.html 11.A1–11.A3, docs/year-in-review.md §6),
// every year's set, kept after the season.

/** The strip's stamps keep one height; a square 2028 stamp is as tall as a 2027 one. */
private val SHELF_STAMP_HEIGHT = 80.dp
private const val SHELF_YEARS = 3
private val SHELF_TILTS = listOf(-3f, 2f, -1f)

/** iOS `YearAlbumShelf`, the Profile block (11.A1): the newest years' big stamps, at most three, then "+N". */
@Composable
fun YearAlbumShelf(onSeeAll: () -> Unit, onOpen: (Int) -> Unit, modifier: Modifier = Modifier) {
    val store = LocalYearReviewStore.current
    val entries = store.years.take(SHELF_YEARS)
    val extra = store.years.size - entries.size
    LaunchedEffect(entries.map { it.year }) { store.loadMissing(entries.map { it.year }) }
    Column(modifier.fillMaxWidth()) {
        val sets = pluralStringResource(R.plurals.x_sets, store.years.size, store.years.size)
        SectionTitle(stringResource(R.string.stamp_album) + "  " + sets) {
            TextLink(stringResource(R.string.see_all), onSeeAll)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radii.card))
                .albumStrip()
                .padding(start = Spacing.m, end = Spacing.m, top = Spacing.m, bottom = Spacing.s),
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            verticalAlignment = Alignment.Bottom,
        ) {
            entries.forEachIndexed { index, entry ->
                val label = stringResource(R.string.your_x_stamp_set, "${entry.year}")
                Column(
                    Modifier
                        .pressScaleClickable { onOpen(entry.year) }
                        .clearAndSetSemantics { contentDescription = label },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    YearAlbumStamp(entry, SHELF_STAMP_HEIGHT, Modifier.rotate(SHELF_TILTS[index % SHELF_TILTS.size]))
                    Text("${entry.year}", style = Typography.micro.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"), color = SyllColors.ink)
                }
            }
            if (extra > 0) {
                Column(
                    Modifier.clearAndSetSemantics { },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    Box(
                        Modifier
                            .size(60.dp, SHELF_STAMP_HEIGHT - 6.dp)
                            .background(Color.White.copy(alpha = 0.7f), RoundedCornerShape(Radii.badge)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("+" + formatNumber(extra), style = Typography.secondary.copy(fontWeight = FontWeight.Bold), color = SyllColors.bodyInk)
                    }
                    // Keeps "+N" level with the stamps above their years.
                    Text(" ", style = Typography.micro.copy(fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}

/** The ivory album paper behind the shelf, ruled like the 2027 album page. */
private fun Modifier.albumStrip(): Modifier = background(SyllColors.galleryWall).drawBehind {
    var y = 23.dp.toPx()
    while (y < size.height) {
        drawRect(SyllColors.galleryShadow.copy(alpha = 0.05f), Offset(0f, y), Size(size.width, 1.dp.toPx()))
        y += 24.dp.toPx()
    }
}

/** A year as the album can draw it: loaded, or from the entry's figures if it failed; null while it loads. */
@Composable
private fun albumReview(entry: YearReviewResponse.YearEntry): YearReview? {
    val store = LocalYearReviewStore.current
    return store.reviews[entry.year]
        ?: if (store.yearLoads[entry.year] is YearReviewStore.Load.Failed) YearReview.stampOf(entry) else null
}

/** One year's big stamp at album size, in that year's own issue; a skeleton while its pages load. */
@Composable
private fun YearAlbumStamp(entry: YearReviewResponse.YearEntry, height: Dp, modifier: Modifier = Modifier) {
    val width = height * YearEdition.of(entry.edition).bigStampAspect
    val review = albumReview(entry)
    if (review != null) {
        YearBigStamp(review, width, modifier)
    } else {
        SkeletonBlock(height, modifier.skeletonSweep().skeletonAccessibility(), width = width, radius = Radii.badge)
    }
}

/** iOS `YearAlbumView`, the album page (11.A2): one row per year, newest first, each that year's album page in miniature. */
@Composable
fun YearAlbumView(onBack: () -> Unit) {
    val store = LocalYearReviewStore.current
    var opened by remember { mutableStateOf<Int?>(null) }
    PageScaffold(stringResource(R.string.stamp_album), onBack) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = Spacing.screenGutter, end = Spacing.screenGutter, bottom = Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            item {
                Text(
                    stringResource(R.string.one_stamp_set_a_year_since_the_year_you_started),
                    Modifier.padding(bottom = Spacing.xs),
                    style = Typography.body,
                    color = SyllColors.bodyInk,
                )
            }
            items(store.years, key = { it.year }) { entry ->
                AlbumRow(entry, isNew = entry.year == store.season) { opened = entry.year }
            }
        }
    }
    opened?.let { year -> YearAlbumYearView(year) { opened = null } }
}

@Composable
private fun AlbumRow(entry: YearReviewResponse.YearEntry, isNew: Boolean, onOpen: () -> Unit) {
    val store = LocalYearReviewStore.current
    LaunchedEffect(entry.year) { store.loadMissing(listOf(entry.year)) }
    Row(
        Modifier
            .cardSurface()
            .pressScaleClickable(onClick = onOpen)
            .padding(Spacing.m)
            .semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        YearAlbumThumbnail(entry)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                Text("${entry.year}", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = SyllColors.ink)
                if (isNew) StatusPill(stringResource(R.string.s_new), StatusPillTone.ACCENT)
            }
            Text(
                YearDay.period(YearPeriod.of(entry.year), appLocale()),
                style = Typography.caption.copy(fontWeight = FontWeight.SemiBold),
                color = SyllColors.mutedInk,
            )
            Text(stringResource(R.string.x_new_words, entry.newWords), style = Typography.secondary, color = SyllColors.bodyInk)
            Text(pluralStringResource(R.plurals.x_study_days, entry.activeDays, entry.activeDays), style = Typography.secondary, color = SyllColors.bodyInk)
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = SyllColors.ink400, modifier = Modifier.size(20.dp))
    }
}

private const val THUMBNAIL_SCALE = 0.38f

/** The year's album page, the share image itself, at 0.38. */
@Composable
private fun YearAlbumThumbnail(entry: YearReviewResponse.YearEntry) {
    val format = YearStampSetFormat.STORY
    val width = format.width * THUMBNAIL_SCALE
    val height = format.height * THUMBNAIL_SCALE
    val review = albumReview(entry)
    Box(
        Modifier
            .size(width, height)
            .shadow(2.dp, RoundedCornerShape(Radii.badge), ambientColor = SyllColors.galleryShadow, spotColor = SyllColors.galleryShadow)
            .clip(RoundedCornerShape(Radii.badge))
            .clearAndSetSemantics { },
    ) {
        if (review != null) {
            YearStampSetCard(
                review,
                format,
                Modifier
                    .wrapContentSize(Alignment.TopStart, unbounded = true)
                    .requiredSize(format.width, format.height)
                    .graphicsLayer {
                        scaleX = THUMBNAIL_SCALE
                        scaleY = THUMBNAIL_SCALE
                        transformOrigin = TransformOrigin(0f, 0f)
                    },
            )
        } else {
            SkeletonBlock(height, Modifier.skeletonSweep(), width = width, radius = Radii.badge)
        }
    }
}

/**
 * iOS `YearAlbumYearView`, one year of the album (11.A3): the set at full size, the year's flow again (in its own
 * issue), share or save. A full-screen dialog, its actions pinned at the bottom.
 */
@Composable
fun YearAlbumYearView(year: Int, onClose: () -> Unit) {
    val store = LocalYearReviewStore.current
    val scope = rememberCoroutineScope()
    val review = store.reviews[year]
    var isReplaying by remember { mutableStateOf(false) }
    LaunchedEffect(year) { if (store.reviews[year] == null) store.load(year) }
    val isLoading = review == null && store.yearLoads[year] !is YearReviewStore.Load.Failed

    FullScreenDialog(
        title = stringResource(R.string.your_x_stamp_set, "$year"),
        onDismiss = onClose,
        bottomBar = { if (review != null) AlbumYearActions(review) { isReplaying = true } },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            when {
                review != null -> Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.screenGutter),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    YearStampSetCard(
                        review,
                        YearStampSetFormat.STORY,
                        Modifier.shadow(15.dp, RoundedCornerShape(Radii.tile), ambientColor = SyllColors.galleryShadow, spotColor = SyllColors.galleryShadow),
                    )
                }
                isLoading -> SkeletonBlock(
                    YearStampSetFormat.STORY.height,
                    Modifier.skeletonSweep().skeletonAccessibility(),
                    width = YearStampSetFormat.STORY.width,
                    radius = Radii.tile,
                )
                else -> StatusScreen(stringResource(R.string.couldn_t_load_your_year)) {
                    PrimaryButton(stringResource(R.string.try_again_2), onClick = { scope.launch { store.load(year) } })
                }
            }
        }
    }
    if (isReplaying && review != null) {
        YearReviewDialog(onDismiss = { isReplaying = false }) {
            YearReviewView(review) { isReplaying = false }
        }
    }
}

/** "Look back at 2027", then Share and Save image side by side. */
@Composable
private fun AlbumYearActions(review: YearReview, onReplay: () -> Unit) {
    val export = rememberYearStampSetExport(review)
    val format = YearStampSetFormat.STORY
    Column(
        Modifier
            .fillMaxWidth()
            .background(SyllColors.canvas)
            .navigationBarsPadding()
            .padding(horizontal = Spacing.screenGutter, vertical = Spacing.m),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        export.Capture(format)
        if (export.couldNotSave) CouldNotSaveText()
        PrimaryButton(stringResource(R.string.look_back_at_x, "${review.year}"), onClick = onReplay, icon = Icons.Outlined.Replay)
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.gridGutter)) {
            SecondaryButton(
                stringResource(R.string.share),
                onClick = export::share,
                modifier = Modifier.weight(1f),
                icon = Icons.Outlined.Share,
                kind = ActionButtonKind.OUTLINE,
            )
            val isSaved = format in export.savedFormats
            SecondaryButton(
                stringResource(if (isSaved) R.string.image_saved else R.string.save_image),
                onClick = { export.save(format) },
                modifier = Modifier.weight(1f),
                icon = if (isSaved) Icons.Filled.Check else Icons.Outlined.FileDownload,
                kind = ActionButtonKind.OUTLINE,
            )
        }
    }
}
