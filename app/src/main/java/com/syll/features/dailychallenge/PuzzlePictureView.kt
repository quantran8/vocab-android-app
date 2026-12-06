package com.syll.features.dailychallenge

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import com.syll.R
import com.syll.app.LocalAppSettingsStore
import com.syll.app.LocalDailyChallengeStore
import com.syll.designsystem.components.SectionTitle
import com.syll.designsystem.components.TextLink
import com.syll.designsystem.components.cardSurface
import com.syll.designsystem.components.pressScaleClickable
import com.syll.designsystem.components.skeletonSweep
import com.syll.designsystem.tokens.Radii
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.dailychallenge.PuzzleArt
import com.syll.domain.dailychallenge.PuzzleBoard
import com.syll.domain.dailychallenge.PuzzleCut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

// region Shapes

/** The outline of [piece] as a path: [frameX]/[frameY] (picture units) land at 0, and [scale] is pixels per picture unit. */
fun puzzlePiecePath(piece: PuzzleCut.Piece, scale: Float, frameX: Double = 0.0, frameY: Double = 0.0): Path {
    fun x(value: Double) = ((value - frameX) * scale).toFloat()
    fun y(value: Double) = ((value - frameY) * scale).toFloat()
    return Path().apply {
        moveTo(x(piece.start.x), y(piece.start.y))
        for (curve in piece.curves) {
            cubicTo(
                x(curve.control1.x), y(curve.control1.y),
                x(curve.control2.x), y(curve.control2.y),
                x(curve.end.x), y(curve.end.y),
            )
        }
        close()
    }
}

private fun piecesPath(pieces: List<PuzzleCut.Piece>, scale: Float): Path =
    Path().apply { pieces.forEach { addPath(puzzlePiecePath(it, scale)) } }

// endregion

// region Paintings

/** A painting ready to draw: the whole bitmap and the square of it that is the picture. */
class PuzzlePaintingSource(val bitmap: ImageBitmap, val srcOffset: IntOffset, val srcSize: IntSize)

/**
 * iOS `PuzzleImages`: the server's paintings, loaded once and kept in memory (one picture is drawn many times, once per
 * placed piece), plus the Lab's demo painting. OkHttp's disk cache keeps the downloads across launches.
 */
object PuzzleImages {
    private val images = mutableStateMapOf<String, ImageBitmap>()
    private val loading = mutableSetOf<String>()
    private var demo: ImageBitmap? = null
    private var client: OkHttpClient? = null

    fun demo(context: Context): ImageBitmap = demo ?: BitmapFactory.decodeResource(context.resources, R.drawable.puzzle_demo)
        .asImageBitmap().also { demo = it }

    /** Null until loaded; reading it from a composable recomposes once it arrives. */
    fun image(url: String): ImageBitmap? = images[url]

    suspend fun load(context: Context, url: String) {
        if (images.containsKey(url) || !loading.add(url)) return
        try {
            val bitmap = withContext(Dispatchers.IO) {
                val http = client ?: OkHttpClient.Builder()
                    .cache(Cache(File(context.cacheDir, "puzzle_images"), 64L * 1024 * 1024))
                    .build()
                    .also { client = it }
                runCatching {
                    http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                        response.body?.bytes()?.takeIf { response.isSuccessful }?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                    }
                }.getOrNull()
            }
            if (bitmap != null) images[url] = bitmap.asImageBitmap()
        } finally {
            loading.remove(url)
        }
    }
}

/** The painting of [art], or null while it loads (a remote one starts loading here). */
@Composable
fun rememberPainting(art: PuzzleArt?): PuzzlePaintingSource? {
    val context = LocalContext.current
    return when (art) {
        is PuzzleArt.Demo -> {
            val bitmap = remember { PuzzleImages.demo(context) }
            remember(art, bitmap) {
                val crop = art.crop
                val full = bitmap.width
                val side = (crop.side * full).toInt().coerceIn(1, full)
                val x = (crop.x * full).toInt().coerceIn(0, full - side)
                val y = (crop.y * full).toInt().coerceIn(0, bitmap.height - side)
                PuzzlePaintingSource(bitmap, IntOffset(x, y), IntSize(side, side))
            }
        }
        is PuzzleArt.Remote -> {
            LaunchedEffect(art.url) { PuzzleImages.load(context, art.url) }
            PuzzleImages.image(art.url)?.let { PuzzlePaintingSource(it, IntOffset.Zero, IntSize(it.width, it.height)) }
        }
        null -> null
    }
}

private fun DrawScope.drawPainting(source: PuzzlePaintingSource, side: Float) {
    drawImage(source.bitmap, source.srcOffset, source.srcSize, dstSize = IntSize(side.toInt(), side.toInt()))
}

/** iOS `PuzzlePainting`: the whole painting of one picture. */
@Composable
fun PuzzlePainting(art: PuzzleArt?, side: Dp, modifier: Modifier = Modifier) {
    val source = rememberPainting(art)
    val base = modifier.size(side).clearAndSetSemantics { }
    when {
        source != null -> Canvas(base) { drawPainting(source, size.width) }
        art is PuzzleArt.Remote -> Box(base.background(SyllColors.neutralSurface).skeletonSweep())
        else -> Box(base.background(SyllColors.neutralSurface))
    }
}

// endregion

/**
 * iOS `PuzzlePictureView`: a picture with the pieces placed so far. Empty places keep their outline, so the count
 * shows but not the picture. [shownPlace] is lit up for a learner who is stuck.
 */
@Composable
fun PuzzlePictureView(
    picture: PuzzleBoard.Picture,
    placed: List<Int>,
    side: Dp,
    modifier: Modifier = Modifier,
    radius: Dp = Radii.card,
    shownPlace: Int? = null,
) {
    val cut = PuzzleCut.cut(picture.pieces)
    val source = rememberPainting(picture.art)
    // Too small for outlines: places are only separated.
    val isSmall = side < 150.dp
    val density = LocalDensity.current
    val radiusPx = with(density) { radius.toPx() }
    val lineScale = density.density
    Canvas(modifier.size(side).clip(RoundedCornerShape(radius))) {
        val scale = size.width / PuzzleCut.SIDE.toFloat()
        if (placed.size == picture.pieces) {
            if (source != null) drawPainting(source, size.width) else drawRect(SyllColors.neutralSurface)
            return@Canvas
        }
        for (piece in cut.pieces) {
            if (piece.id in placed || piece.id == shownPlace) continue
            val path = puzzlePiecePath(piece, scale)
            drawPath(path, if (isSmall) SyllColors.ink100 else SyllColors.ink50)
            drawPath(path, if (isSmall) Color.White else SyllColors.ink300, style = Stroke((if (isSmall) 1.2f else 1.8f) * lineScale))
        }
        if (shownPlace != null && shownPlace in cut.pieces.indices) {
            val path = puzzlePiecePath(cut.pieces[shownPlace], scale)
            drawPath(path, SyllColors.sun100)
            drawPath(path, SyllColors.sun600, style = Stroke(3f * lineScale))
        }
        val placedPath = piecesPath(placed.mapNotNull { cut.pieces.getOrNull(it) }, scale)
        clipPath(placedPath) {
            if (source != null) drawPainting(source, size.width) else drawRect(SyllColors.neutralSurface)
        }
        drawPath(placedPath, Color.White.copy(alpha = 0.7f), style = Stroke((if (isSmall) 0.75f else 1.4f) * lineScale))
        // The picture's own edge, rounded corners included, wherever a place is still empty: the clip would cut those
        // outlines in half.
        if (!isSmall) {
            val empty = piecesPath(cut.pieces.filter { it.id !in placed }, scale)
            val width = 1.8f * lineScale
            clipPath(empty) {
                drawRoundRect(
                    SyllColors.ink300,
                    topLeft = Offset(width / 2, width / 2),
                    size = Size(size.width - width, size.height - width),
                    cornerRadius = CornerRadius(maxOf(0f, radiusPx - width / 2)),
                    style = Stroke(width),
                )
            }
        }
    }
}

/** iOS `FaceDownPiece`: a piece lying face down, its shape but never its part of the picture. [scale] is dp per picture unit. */
@Composable
fun FaceDownPiece(piece: PuzzleCut.Piece, scale: Float, modifier: Modifier = Modifier) {
    val box = piece.box
    val depth = 2.5f
    Canvas(
        modifier
            .size((box.width * scale).dp, ((box.height + depth) * scale).dp)
            .clearAndSetSemantics { },
    ) {
        val px = scale * density
        val path = puzzlePiecePath(piece, px, box.x, box.y)
        translate(top = depth * px) { drawPath(path, SyllColors.sun600) }
        drawPath(path, SyllColors.sun300)
        drawPath(path, SyllColors.sun600, style = Stroke(maxOf(1f, 1.2f * scale) * density))
    }
}

/** iOS `PuzzlePieceIcon`: a single piece standing for "a piece of the picture". */
@Composable
fun PuzzlePieceIcon(width: Dp, modifier: Modifier = Modifier) {
    val piece = PuzzleCut.cut(15).pieces[8]
    FaceDownPiece(piece, scale = width.value / piece.box.width.toFloat(), modifier = modifier)
}

/** iOS `PuzzlePiecesPill`: pieces at stake or still to place, in a Sun pill. */
@Composable
fun PuzzlePiecesPill(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .defaultMinSize(minHeight = 32.dp)
            .background(SyllColors.sun100, CircleShape)
            .padding(horizontal = Spacing.s)
            .semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PuzzlePieceIcon(18.dp)
        Text(text, style = Typography.actionSmall, color = SyllColors.sun900, maxLines = 1)
    }
}

/** iOS `PuzzleCaption`: "Pieces: 3 of 5", or the name of a finished picture, which nobody sees before. */
@Composable
fun PuzzleCaption(picture: PuzzleBoard.Picture, placed: Int, modifier: Modifier = Modifier) {
    if (placed == picture.pieces) {
        val language = LocalAppSettingsStore.current.language
        Text(
            "“${picture.name(language)}”",
            modifier,
            style = Typography.wordClass.copy(fontWeight = FontWeight.Bold),
            color = SyllColors.ink,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    } else {
        Text(
            stringResource(R.string.pieces_x_of_x, placed, picture.pieces),
            modifier,
            style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold),
            color = SyllColors.rewardInk,
        )
    }
}

/** iOS `PuzzleShelf`: the collection in four tiles around the current picture. On the game's main screen and on the Profile. */
@Composable
fun PuzzleShelf(board: PuzzleBoard, onSeeAll: () -> Unit, modifier: Modifier = Modifier) {
    val count = 4
    val done = board.completedCount
    val shown = minOf(count, board.pictures.size)
    val first = maxOf(0, minOf(done - 2, board.pictures.size - shown))
    val description = stringResource(R.string.x_of_x_pictures_finished, done, board.pictures.size)
    Column(modifier.fillMaxWidth()) {
        SectionTitle(stringResource(R.string.picture_collection)) {
            TextLink(stringResource(R.string.see_all), onSeeAll)
        }
        Row(
            Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description },
            horizontalArrangement = Arrangement.spacedBy(Spacing.gridGutter),
        ) {
            for (index in first until first + shown) {
                BoxWithConstraints(
                    Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(Radii.tile)).background(SyllColors.ink100),
                ) {
                    val picture = board.pictures[index]
                    if (picture.art != null) PuzzlePictureView(picture, picture.placed, maxWidth, radius = Radii.tile)
                }
            }
            repeat(count - shown) { Spacer(Modifier.weight(1f).aspectRatio(1f)) }
        }
    }
}

/**
 * iOS `PuzzleEntryCard`: the way in, on Home under today's lesson (and in the Practice Lab): the picture so far, what
 * is next, and the piece count. Reads [LocalDailyChallengeStore] (the Lab provides its own store there).
 */
@Composable
fun PuzzleEntryCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val store = LocalDailyChallengeStore.current
    val status = store.status
    val isLocked = status is DailyChallengeStore.Status.Locked
    val board = store.board
    Row(
        modifier
            .fillMaxWidth()
            .pressScaleClickable(enabled = !isLocked, onClick = onClick)
            .cardSurface()
            .padding(Spacing.m)
            .semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EntryThumbnail(store)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            Text(stringResource(R.string.puzzle_challenge), style = Typography.emphasis, color = SyllColors.ink)
            if (board != null && board.isComplete) {
                Text(
                    stringResource(R.string.you_ve_collected_the_whole_x_set, board.id),
                    style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold),
                    color = SyllColors.rewardInk,
                )
            } else {
                EntryNext(status)
                val picture = board?.current
                if (board != null && picture != null && !isLocked) {
                    Text(
                        stringResource(R.string.pieces_x_of_x, board.pictures[picture].placed.size, board.pictures[picture].pieces),
                        style = Typography.micro.copy(fontWeight = FontWeight.SemiBold),
                        color = SyllColors.rewardInk,
                    )
                }
            }
        }
        if (!isLocked) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = SyllColors.ink400,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun EntryThumbnail(store: DailyChallengeStore) {
    val board = store.board
    val shape = RoundedCornerShape(Radii.tile)
    when {
        board != null && board.isComplete ->
            PuzzlePoster(board, width = 64.dp, columns = 2, count = 4, gap = 2.dp, radius = 0.dp, modifier = Modifier.clip(shape))
        board != null && store.currentPicture in board.pictures.indices -> {
            val picture = board.pictures[store.currentPicture]
            PuzzlePictureView(picture, picture.placed, 64.dp, radius = Radii.tile)
        }
        else -> Box(Modifier.size(64.dp).background(SyllColors.neutralSurface, shape))
    }
}

@Composable
private fun EntryNext(status: DailyChallengeStore.Status) {
    val strong = Typography.secondary.copy(fontWeight = FontWeight.SemiBold)
    when (status) {
        DailyChallengeStore.Status.PlacePiece ->
            Text(stringResource(R.string.a_piece_is_waiting_for_its_place), style = strong, color = SyllColors.ink)
        DailyChallengeStore.Status.InProgress -> Text(stringResource(R.string.turn_in_progress), style = strong, color = SyllColors.ink)
        DailyChallengeStore.Status.Ready, DailyChallengeStore.Status.Hidden ->
            Text(stringResource(R.string.new_turn_ready), style = strong, color = SyllColors.ink)
        is DailyChallengeStore.Status.Replay -> Text(stringResource(R.string.one_more_try_left), style = strong, color = SyllColors.ink)
        is DailyChallengeStore.Status.Locked -> Text(
            pluralStringResource(R.plurals.learn_x_more_words_to_unlock, status.wordsNeeded, status.wordsNeeded),
            style = Typography.secondary,
            color = SyllColors.bodyInk,
        )
        is DailyChallengeStore.Status.Waiting -> Text(
            studyDaysText(status.days, status.studyTodayCounts),
            style = Typography.secondary,
            color = SyllColors.bodyInk,
        )
    }
}

/** iOS `StudyDaysText`: how the next turn opens. */
@Composable
fun studyDaysText(days: Int?, studyTodayCounts: Boolean = false): String = when {
    days != null && days > 1 -> pluralStringResource(R.plurals.study_x_more_days_to_play_again, days, days)
    days == 1 && studyTodayCounts -> stringResource(R.string.study_today_to_play_again)
    days == 1 -> pluralStringResource(R.plurals.study_x_more_days_to_play_again, 1, 1)
    else -> stringResource(R.string.no_new_turn_for_now)
}

/** iOS `StudyDaysText` as a view. */
@Composable
fun StudyDaysText(
    days: Int?,
    modifier: Modifier = Modifier,
    studyTodayCounts: Boolean = false,
    style: androidx.compose.ui.text.TextStyle = Typography.secondary,
    color: Color = SyllColors.bodyInk,
) {
    Text(studyDaysText(days, studyTodayCounts), modifier, style = style, color = color)
}

/** iOS `PuzzlePoster`: finished pictures side by side, like one poster. */
@Composable
fun PuzzlePoster(
    board: PuzzleBoard,
    width: Dp,
    modifier: Modifier = Modifier,
    columns: Int = 3,
    count: Int = Int.MAX_VALUE,
    gap: Dp = Spacing.xxs,
    radius: Dp = Radii.badge,
) {
    val side = (width - gap * (columns - 1)) / columns
    val pictures = board.pictures.take(count)
    // A poster reads the same way in every language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(modifier.width(width).clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(gap)) {
            pictures.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { PuzzlePainting(it.art, side, Modifier.clip(RoundedCornerShape(radius))) }
                }
            }
        }
    }
}
