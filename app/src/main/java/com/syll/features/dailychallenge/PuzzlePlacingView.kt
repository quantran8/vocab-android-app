package com.syll.features.dailychallenge

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import com.syll.R
import com.syll.app.LocalDailyChallengeStore
import com.syll.designsystem.components.PrimaryButton
import com.syll.designsystem.components.pinnedBarBottom
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.tokens.Radii
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.dailychallenge.PuzzleArt
import com.syll.domain.dailychallenge.PuzzleBoard
import com.syll.domain.dailychallenge.PuzzleCut
import com.syll.features.challenge.CloseRunButton
import com.syll.features.challenge.ConfettiBurst
import com.syll.features.challenge.rememberAssistiveTechEnabled
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.min

/**
 * iOS `PuzzlePlacingView`: placing the pieces just earned. Three lie face down, every empty place shows its outline,
 * and the learner finds which fits where by its shape. Drag a piece, or tap it and then a place. TalkBack places the
 * chosen piece by itself.
 */
@Composable
fun PuzzlePlacingView(modifier: Modifier = Modifier) {
    val store = LocalDailyChallengeStore.current
    val motion = LocalMotion.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val board = store.board
    val picture = board?.pictures?.getOrNull(store.shownPicture) ?: PuzzleBoard.Picture(pieces = 5, placed = emptyList())
    val cut = PuzzleCut.cut(picture.pieces)
    val waiting = store.snapshot?.waitingPieces ?: 0
    val isPlacing = store.completedPicture == null && waiting > 0

    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    var boardRect by remember { mutableStateOf(Rect.Zero) }
    var lifted by remember { mutableStateOf<Lifted?>(null) }
    var selected by remember { mutableStateOf<Int?>(null) }
    /** The piece has finished turning over and belongs to the picture. */
    var settledPiece by remember { mutableStateOf<Int?>(null) }
    val returning = remember { Animatable(Offset.Zero, Offset.VectorConverter) }

    LaunchedEffect(store.freshPiece) {
        val piece = store.freshPiece
        settledPiece = null
        if (piece == null) return@LaunchedEffect
        delay(((if (motion.reduceMotion) 0.2 else MotionTokens.pieceFlip + 0.2) * 1000).toLong())
        settledPiece = piece
    }

    Announce(store.hint)

    fun onPicture(point: Offset): PuzzleCut.Point {
        if (boardRect.width <= 0f) return PuzzleCut.Point(0.0, 0.0)
        val scale = PuzzleCut.SIDE / boardRect.width
        return PuzzleCut.Point((point.x - boardRect.left) * scale, (point.y - boardRect.top) * scale)
    }

    /** The piece is held by the middle of its outline; its place is judged by the middle of its cell. */
    fun drop(piece: PuzzleCut.Piece, location: Offset) {
        val point = onPicture(location).let {
            PuzzleCut.Point(it.x + piece.center.x - (piece.box.x + piece.box.width / 2), it.y + piece.center.y - (piece.box.y + piece.box.height / 2))
        }
        val place = cut.place(point, picture.placed)
        if (place != null && store.place(piece.id, place)) {
            lifted = null
            return
        }
        val start = lifted?.start
        if (start == null || motion.reduceMotion) {
            lifted = null
            return
        }
        scope.launch {
            returning.snapTo(location)
            returning.animateTo(start, MotionTokens.returnToOrigin.spec())
            lifted = null
        }
    }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(SyllColors.canvas)
            .safeDrawingPadding()
            .onGloballyPositioned { rootOrigin = it.positionInRoot() },
    ) {
        val side = maxOf(200.dp, min(min((maxWidth - Spacing.screenGutter * 2).value, (maxHeight - 380.dp).value), 480f).dp)
        val sidePx = with(density) { side.toPx() }
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            // Header
            Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.screenGutter), verticalAlignment = Alignment.CenterVertically) {
                CloseRunButton(stringResource(R.string.close), onClick = { store.goHome() })
                Spacer(Modifier.weight(1f))
                if (isPlacing) PuzzlePiecesPill(pluralStringResource(R.plurals.x_pieces_to_place, waiting, waiting))
            }
            // Title
            Column(
                Modifier.padding(horizontal = Spacing.screenGutter),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text(
                    stringResource(if (store.completedPicture == null) R.string.build_the_picture else R.string.picture_complete),
                    style = Typography.sheetTitle,
                    color = SyllColors.ink,
                    textAlign = TextAlign.Center,
                )
                val instruction = stringResource(
                    when {
                        !isPlacing -> R.string.the_other_pieces_stay_here_for_next_time
                        store.hint == DailyChallengeStore.PlacingHint.WRONG_PLACE -> R.string.it_doesn_t_fit_there_try_another_place
                        store.hint == DailyChallengeStore.PlacingHint.SHOWN_PLACE -> R.string.the_right_place_is_lit_up
                        store.hint == DailyChallengeStore.PlacingHint.NOT_SAVED -> R.string.that_piece_couldn_t_be_saved_so_it_s_back_in_the
                        else -> R.string.pick_a_piece_then_drag_it_to_the_place_it_fits
                    },
                )
                Text(
                    instruction,
                    Modifier
                        .defaultMinSize(minHeight = 40.dp)
                        .alpha(if (store.completedPicture == null) 1f else 0f)
                        .then(if (store.completedPicture != null) Modifier.clearAndSetSemantics { } else Modifier),
                    style = Typography.secondary,
                    color = SyllColors.bodyInk,
                    textAlign = TextAlign.Center,
                )
            }
            // Board
            val placed = picture.placed
            val fresh = store.freshPiece?.takeIf { it in placed && settledPiece != it }
            val boardDescription = stringResource(R.string.pieces_x_of_x, placed.size, picture.pieces)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box(
                    Modifier
                        .size(side)
                        .onGloballyPositioned { boardRect = it.boundsInRoot().translate(-rootOrigin) }
                        .pointerInput(isPlacing, selected, placed, cut) {
                            detectTapGestures { point ->
                                val piece = selected ?: return@detectTapGestures
                                if (!isPlacing) return@detectTapGestures
                                val scale = PuzzleCut.SIDE / size.width
                                val target = cut.pieces.firstOrNull {
                                    it.id !in placed && it.contains(PuzzleCut.Point(point.x * scale, point.y * scale))
                                } ?: return@detectTapGestures
                                selected = null
                                store.place(piece, target.id)
                            }
                        }
                        .clearAndSetSemantics { contentDescription = boardDescription },
                ) {
                    PuzzlePictureView(
                        picture, placed.filter { it != fresh }, side,
                        shownPlace = if (isPlacing) store.shownPlace else null,
                    )
                    if (fresh != null && fresh in cut.pieces.indices) {
                        androidx.compose.runtime.key(fresh) { TurningPiece(cut.pieces[fresh], picture.art, side) }
                    }
                }
            }
            PuzzleCaption(picture, placed.size)
            if (isPlacing) {
                // One scale for every piece of the cut, so sizes compare and nothing jumps when a new piece comes; never larger than on the board.
                val scale = cut.pieces.fold(side.value / PuzzleCut.SIDE.toFloat()) { least, piece ->
                    minOf(least, PIECE_WIDTH / piece.box.width.toFloat(), PIECE_HEIGHT / piece.box.height.toFloat())
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(
                        Modifier
                            .padding(top = Spacing.xxs)
                            .padding(horizontal = Spacing.screenGutter)
                            .fillMaxWidth()
                            .height(TRAY_HEIGHT.dp)
                            .background(SyllColors.quietSurface, RoundedCornerShape(Radii.card))
                            .padding(horizontal = Spacing.xs),
                    ) {
                        store.tray.forEachIndexed { _, id ->
                            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                val piece = id?.let { cut.pieces.getOrNull(it) }
                                androidx.compose.runtime.key(id) {
                                    PopIn(piece != null) {
                                        if (piece != null) {
                                            TrayPiece(
                                                piece = piece,
                                                scale = scale,
                                                isLifted = lifted?.piece == piece.id && lifted?.isDragging == true,
                                                isSelected = selected == piece.id,
                                                onPress = { start ->
                                                    if (lifted == null || lifted?.piece == piece.id) {
                                                        lifted = Lifted(piece.id, start, start)
                                                    }
                                                },
                                                onMove = { location ->
                                                    val current = lifted
                                                    if (current != null && current.piece == piece.id) {
                                                        val moved = hypot(location.x - current.start.x, location.y - current.start.y)
                                                        val dragging = current.isDragging || moved > with(density) { DRAG_THRESHOLD.dp.toPx() }
                                                        if (dragging && !current.isDragging) {
                                                            selected = null
                                                            store.picked()
                                                        }
                                                        lifted = current.copy(location = location, isDragging = dragging)
                                                    }
                                                },
                                                onRelease = { location ->
                                                    val current = lifted
                                                    if (current != null && current.piece == piece.id) {
                                                        if (!current.isDragging) {
                                                            lifted = null
                                                            selected = if (selected == piece.id) null else piece.id
                                                            store.picked()
                                                        } else {
                                                            drop(piece, location)
                                                        }
                                                    }
                                                },
                                                onAccessibilityPlace = { store.place(piece.id, piece.id) },
                                                rootOrigin = rootOrigin,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            if (!isPlacing) {
                PrimaryButton(
                    stringResource(R.string.s_continue),
                    onClick = { store.continueAfterPlacing() },
                    modifier = Modifier.padding(horizontal = Spacing.screenGutter).padding(bottom = pinnedBarBottom()),
                )
            }
        }
        // The piece being dragged, over everything.
        val current = lifted
        if (current != null && current.isDragging && current.piece in cut.pieces.indices) {
            val piece = cut.pieces[current.piece]
            val boardScale = sidePx / PuzzleCut.SIDE.toFloat() / density.density
            val widthPx = piece.box.width.toFloat() * boardScale * density.density
            val heightPx = piece.box.height.toFloat() * boardScale * density.density
            val location = if (returning.isRunning) returning.value else current.location
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                FaceDownPiece(
                    piece,
                    scale = boardScale,
                    modifier = Modifier
                        .offset { IntOffset((location.x - widthPx / 2).toInt(), (location.y - heightPx / 2).toInt()) }
                        .shadow(10.dp, RoundedCornerShape(Radii.tile), clip = false, ambientColor = SyllColors.ink950.copy(alpha = 0.3f)),
                )
            }
        }
    }

    // Confetti only: Syllie would fly over the picture just finished (flow 10.13f).
    AnimatedVisibility(
        store.celebratesPicture && !motion.reduceMotion,
        enter = fadeIn(motion.animation(MotionTokens.transition)),
        exit = fadeOut(motion.animation(MotionTokens.transition)),
    ) {
        ConfettiBurst()
    }
}

/** A tray piece popping in and out of its place. */
@Composable
private fun PopIn(visible: Boolean, content: @Composable () -> Unit) {
    val motion = LocalMotion.current
    AnimatedVisibility(visible, enter = motion.popEnter, exit = motion.popExit) { content() }
}

private data class Lifted(
    val piece: Int,
    val start: Offset,
    val location: Offset,
    /** Past the distance of a tap. */
    val isDragging: Boolean = false,
)

private const val TRAY_HEIGHT = 136
private const val PIECE_WIDTH = 96f
private const val PIECE_HEIGHT = 108f
private const val DRAG_THRESHOLD = 6

/** A face-down piece in the tray: pressed and dragged, or tapped to select. Positions are in the placing view's coordinates. */
@Composable
private fun TrayPiece(
    piece: PuzzleCut.Piece,
    scale: Float,
    isLifted: Boolean,
    isSelected: Boolean,
    onPress: (Offset) -> Unit,
    onMove: (Offset) -> Unit,
    onRelease: (Offset) -> Unit,
    onAccessibilityPlace: () -> Unit,
    rootOrigin: Offset,
) {
    val motion = LocalMotion.current
    val grow by animateFloatAsState(if (isSelected) 1.08f else 1f, motion.animation(MotionTokens.press), label = "traySelect")
    var origin by remember { mutableStateOf(Offset.Zero) }
    val label = stringResource(R.string.face_down_piece)
    val hint = stringResource(R.string.puts_it_in_its_place)
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() - rootOrigin }
            .pointerInput(piece.id) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    onPress(origin + down.position)
                    var last = down.position
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        last = change.position
                        if (!change.pressed) break
                        change.consume()
                        onMove(origin + last)
                    }
                    onRelease(origin + last)
                }
            }
            .semantics(mergeDescendants = false) {
                contentDescription = label
                stateDescription = hint
                onClick(label = hint) {
                    onAccessibilityPlace()
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isSelected) {
                Box(
                    Modifier
                        .size((piece.box.width * scale).dp + Spacing.xs * 2, (piece.box.height * scale).dp + Spacing.xs * 2)
                        .background(SyllColors.focusHalo, RoundedCornerShape(Radii.tile)),
                )
            }
            FaceDownPiece(piece, scale, Modifier.scale(grow).alpha(if (isLifted) 0.25f else 1f))
        }
    }
}

/** iOS `TurningPiece`: a piece in its place, turning from its back to its part of the picture. */
@Composable
private fun TurningPiece(piece: PuzzleCut.Piece, art: PuzzleArt?, side: androidx.compose.ui.unit.Dp) {
    val motion = LocalMotion.current
    val angle = remember { Animatable(if (motion.reduceMotion) 180f else 0f) }
    LaunchedEffect(Unit) {
        angle.animateTo(180f, tween((MotionTokens.pieceFlip * 1000).toInt(), easing = com.syll.designsystem.motion.Curves.easeInOut))
    }
    val source = rememberPainting(art)
    val density = LocalDensity.current
    val isFaceUp = angle.value >= 90f
    Canvas(
        Modifier
            .size(side)
            .clipToBounds()
            .graphicsLayer {
                rotationY = if (isFaceUp) angle.value - 180f else angle.value
                cameraDistance = 12f * density.density
                transformOrigin = TransformOrigin(
                    ((piece.box.x + piece.box.width / 2) / PuzzleCut.SIDE).toFloat(),
                    ((piece.box.y + piece.box.height / 2) / PuzzleCut.SIDE).toFloat(),
                )
            }
            .clearAndSetSemantics { },
    ) {
        val path = puzzlePiecePath(piece, size.width / PuzzleCut.SIDE.toFloat())
        if (isFaceUp) {
            clipPath(path) {
                if (source != null) {
                    drawImage(source.bitmap, source.srcOffset, source.srcSize, dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()))
                } else {
                    drawRect(SyllColors.neutralSurface)
                }
            }
            drawPath(path, SyllColors.reward, style = Stroke(3f * density.density))
        } else {
            drawPath(path, SyllColors.sun300)
            drawPath(path, SyllColors.sun600, style = Stroke(1.8f * density.density))
        }
    }
}

/** Says a refused piece out loud for TalkBack (iOS `UIAccessibility.post(.announcement)`); the lit-up place is seen, not said. */
@Composable
private fun Announce(hint: DailyChallengeStore.PlacingHint?) {
    val view = LocalView.current
    val assistive = rememberAssistiveTechEnabled()
    val notSaved = stringResource(R.string.that_piece_couldn_t_be_saved_so_it_s_back_in_the)
    val wrongPlace = stringResource(R.string.it_doesn_t_fit_there_try_another_place)
    LaunchedEffect(hint) {
        if (!assistive || hint == null || hint == DailyChallengeStore.PlacingHint.SHOWN_PLACE) return@LaunchedEffect
        @Suppress("DEPRECATION")
        view.announceForAccessibility(if (hint == DailyChallengeStore.PlacingHint.NOT_SAVED) notSaved else wrongPlace)
    }
}
