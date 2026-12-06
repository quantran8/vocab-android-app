package com.syll.features.dailychallenge

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.syll.R
import com.syll.app.LocalAppSettingsStore
import com.syll.app.LocalDailyChallengeStore
import com.syll.designsystem.components.FullScreenDialog
import com.syll.designsystem.components.PageScaffold
import com.syll.designsystem.components.TopicChip
import com.syll.designsystem.components.pressScaleClickable
import com.syll.designsystem.tokens.Radii
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.dailychallenge.PuzzleBoard

/**
 * iOS `PuzzleCollectionView`: every set begun, finished or not, newest first. A full-screen dialog over the game's
 * main screen ("See all", closed by ✕, [isSheet]), or the page the game opens on from the Profile (left by back).
 * A finished picture opens the gallery wall.
 */
@Composable
fun PuzzleCollectionView(onBack: () -> Unit, isSheet: Boolean = false) {
    val title = stringResource(R.string.picture_collection)
    if (isSheet) {
        FullScreenDialog(title = title, onDismiss = onBack) { padding -> CollectionContent(padding) }
    } else {
        PageScaffold(title = title, onBack = onBack) { padding -> CollectionContent(padding) }
    }
}

@Composable
private fun CollectionContent(padding: PaddingValues) {
    val store = LocalDailyChallengeStore.current
    /** The wall opened over the collection: which set, and which picture it opened on. */
    var opened by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val sets = store.collection ?: listOfNotNull(store.board)
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(padding)
            .padding(horizontal = Spacing.screenGutter, vertical = Spacing.m),
        verticalArrangement = Arrangement.spacedBy(Spacing.l),
    ) {
        if (sets.isNotEmpty()) {
            // One set at a time, so the page stays 12 pictures long however many years pass. Newest first.
            val index = sets.indexOfFirst { it.id == store.collectionYear }.takeIf { it >= 0 } ?: 0
            if (sets.size > 1) YearChips(sets, index) { store.collectionYear = it }
            Summary(sets[index])
            Grid(sets[index]) { picture -> opened = index to picture }
        } else if (store.collectionFailed) {
            Text(
                stringResource(R.string.couldn_t_load_the_challenge_check_your_connectio),
                style = Typography.body,
                color = SyllColors.bodyInk,
            )
        }
    }
    opened?.let { (set, picture) ->
        PuzzleGalleryView(set = set, start = picture, onClose = { opened = null })
    }
}

/** A chip per year; a finished set carries the trophy. */
@Composable
private fun YearChips(sets: List<PuzzleBoard>, selected: Int, onSelect: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        sets.forEachIndexed { index, board ->
            TopicChip(
                title = board.id,
                isSelected = index == selected,
                onClick = { onSelect(board.id) },
                icon = if (board.isComplete) Icons.Filled.EmojiEvents else null,
            )
        }
    }
}

@Composable
private fun Summary(board: PuzzleBoard) {
    Text(
        if (board.isComplete) {
            stringResource(R.string.you_ve_collected_the_whole_x_set, board.id)
        } else {
            stringResource(R.string.x_of_x_pictures_finished, board.completedCount, board.pictures.size)
        },
        style = Typography.body,
        color = SyllColors.bodyInk,
    )
}

@Composable
private fun Grid(board: PuzzleBoard, onOpen: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
        board.pictures.indices.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.gridGutter), verticalAlignment = Alignment.Top) {
                row.forEach { index -> Box(Modifier.weight(1f)) { Tile(board, index, onOpen) } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Tile(board: PuzzleBoard, index: Int, onOpen: (Int) -> Unit) {
    val picture = board.pictures[index]
    val language = LocalAppSettingsStore.current.language
    val base = if (picture.isComplete) {
        Modifier.pressScaleClickable { onOpen(index) }
    } else {
        Modifier.semantics(mergeDescendants = true) { }
    }
    Column(base.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(Radii.card)).background(SyllColors.ink100),
        ) {
            if (picture.art != null) PuzzlePictureView(picture, picture.placed, maxWidth)
        }
        val style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold)
        when {
            picture.isComplete -> Text(
                picture.name(language), style = style.copy(fontWeight = FontWeight.Bold), color = SyllColors.ink,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            index == board.current -> Text(
                stringResource(R.string.pieces_x_of_x, picture.placed.size, picture.pieces), style = style, color = SyllColors.rewardInk,
                textAlign = TextAlign.Center,
            )
            else -> Text(
                pluralStringResource(R.plurals.x_pieces, picture.pieces, picture.pieces), style = style, color = SyllColors.mutedInk,
                textAlign = TextAlign.Center,
            )
        }
    }
}
