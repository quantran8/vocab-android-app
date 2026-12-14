package com.syll.features.dailychallenge

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.syll.R
import com.syll.app.LocalAppSettingsStore
import com.syll.app.LocalDailyChallengeStore
import com.syll.designsystem.components.ActionButtonKind
import com.syll.designsystem.components.PinnedActionBar
import com.syll.designsystem.components.SecondaryButton
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.AppLanguage
import com.syll.domain.dailychallenge.PuzzleBoard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * iOS `PuzzleGalleryView`: one set's pictures as a gallery wall (ios_app docs/ui-mockup.html 10.17–10.17c): an ivory
 * wall, one framed picture at a time with a museum label, swiped along the wall. Opened from a finished picture of the
 * collection, as a full-screen dialog; the pictures before and after it, finished or not, hang on the same wall. The
 * picture swings into place on opening ([hangs]).
 */
@Composable
fun PuzzleGalleryView(
    set: Int,
    start: Int,
    onClose: () -> Unit,
    hangs: Boolean = true,
    /** Tells the presenter which picture is shown. */
    onPage: ((Int) -> Unit)? = null,
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        GalleryWall(set, start, onClose, hangs, onPage)
    }
}

@Composable
private fun GalleryWall(set: Int, start: Int, onClose: () -> Unit, hangs: Boolean, onPage: ((Int) -> Unit)?) {
    val store = LocalDailyChallengeStore.current
    val motion = LocalMotion.current
    val context = LocalContext.current
    val language = LocalAppSettingsStore.current.language
    val measurer = rememberTextMeasurer()
    val scope = rememberCoroutineScope()
    val board = (store.collection ?: listOfNotNull(store.board)).getOrNull(set)
    val pager = rememberPagerState(initialPage = start) { board?.pictures?.size ?: 0 }
    val current = pager.currentPage
    var isHung by remember { mutableStateOf(!hangs) }
    var isFullScreen by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(setOf<Int>()) }
    var couldNotSave by remember { mutableStateOf(false) }
    val picture = board?.pictures?.getOrNull(current)

    LaunchedEffect(Unit) { isHung = true }
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.collect {
            couldNotSave = false
            onPage?.invoke(it)
        }
    }

    val labelStrings = labelStrings()
    val painting = rememberPainting(picture?.art)

    fun save() {
        if (picture?.art == null || current in saved) return
        val index = current
        scope.launch {
            val image = painting?.let { crop(it) } ?: run { couldNotSave = true; return@launch }
            val ok = withContext(Dispatchers.IO) { saveToPhotos(context, image, picture.name(language).ifEmpty { "Syll" }) }
            if (ok) saved = saved + index
            couldNotSave = !ok
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) save() else couldNotSave = true
    }

    fun share() {
        val board = board ?: return
        val shown = board.pictures.getOrNull(current)?.takeIf { it.isComplete } ?: return
        val source = painting ?: return
        val card = renderShareCard(board, current, source, measurer, labelStrings, language)
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "shared").apply { mkdirs() }
                File(dir, "syll-picture.png").also { file -> file.outputStream().use { card.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TITLE, shown.name(language))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, null))
        }
    }

    Box(Modifier.fillMaxSize().background(SyllColors.galleryWall)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            // ✕ at the top end, as every full-screen dialog.
            Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.xs)) {
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onClose) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.close), tint = SyllColors.ink)
                }
            }
            if (board != null) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    // The frame as wide as the margins allow, smaller on a short screen so the label and dots still fit.
                    val room = maxHeight - GALLERY_LABEL_HEIGHT - Spacing.xl * 3
                    val side = maxOf(0.dp, minOf(maxWidth - Spacing.screenGutter * 2, room))
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                        HorizontalPager(pager, Modifier.fillMaxWidth().height(side + GALLERY_LABEL_HEIGHT + Spacing.xl + Spacing.l)) { index ->
                            GalleryPage(board, index, side, isEntering = index == start && !isHung) { isFullScreen = true }
                        }
                        Dots(board, current)
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            // Only a finished picture is kept or shared; the bar keeps its height so the wall doesn't move.
            val isComplete = picture?.isComplete == true
            PinnedActionBar(
                Modifier
                    .alpha(if (isComplete) 1f else 0f)
                    .then(if (isComplete) Modifier else Modifier.clearAndSetSemantics { }),
                background = SyllColors.galleryWall,
            ) {
                if (couldNotSave) {
                    Text(
                        stringResource(R.string.the_image_couldn_t_be_saved_check_photo_access_f),
                        Modifier.fillMaxWidth(),
                        style = Typography.secondary,
                        color = SyllColors.errorInk,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.gridGutter)) {
                    val isSaved = current in saved
                    SecondaryButton(
                        stringResource(if (isSaved) R.string.image_saved else R.string.save_image),
                        onClick = {
                            if (!isComplete) return@SecondaryButton
                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                                permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                            } else {
                                save()
                            }
                        },
                        modifier = Modifier.weight(1f),
                        icon = if (isSaved) Icons.Filled.Check else Icons.Outlined.FileDownload,
                        kind = ActionButtonKind.OUTLINE,
                    )
                    SecondaryButton(
                        stringResource(R.string.share),
                        onClick = { if (isComplete) share() },
                        modifier = Modifier.weight(1f),
                        icon = Icons.Outlined.Share,
                        kind = ActionButtonKind.OUTLINE,
                    )
                }
            }
        }
        AnimatedVisibility(
            isFullScreen && picture != null,
            enter = fadeIn(motion.animation(MotionTokens.galleryFullScreen)),
            exit = fadeOut(motion.animation(MotionTokens.galleryFullScreen)),
        ) {
            if (picture != null) GalleryFullScreen(picture) { isFullScreen = false }
        }
    }
}

@Composable
private fun GalleryPage(board: PuzzleBoard, index: Int, side: Dp, isEntering: Boolean, onOpen: () -> Unit) {
    val motion = LocalMotion.current
    val picture = board.pictures[index]
    val tilt by animateFloatAsState(
        if (isEntering && !motion.reduceMotion) MotionTokens.galleryHangTilt else 0f,
        motion.travel(MotionTokens.galleryHang),
        label = "galleryHang",
    )
    val appear by animateFloatAsState(if (isEntering) 0f else 1f, motion.animation(MotionTokens.galleryHang), label = "galleryAppear")
    val labelAppear by animateFloatAsState(if (isEntering) 0f else 1f, motion.animation(MotionTokens.galleryLabel), label = "galleryLabel")
    val title = galleryTitle(picture)
    val hint = stringResource(R.string.shows_the_picture_full_screen)
    Column(
        Modifier.fillMaxWidth().padding(top = Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.l),
    ) {
        GalleryFrame(
            picture,
            side,
            Modifier
                .graphicsLayer {
                    rotationZ = tilt
                    alpha = appear
                    transformOrigin = TransformOrigin(0.5f, 0f)
                }
                .clickable(
                    enabled = picture.isComplete,
                    onClickLabel = hint,
                    role = Role.Image,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOpen,
                )
                .semantics { contentDescription = title },
        )
        Box(Modifier.width(side).alpha(labelAppear), contentAlignment = Alignment.CenterEnd) {
            GalleryLabel(board, index)
        }
    }
}

/** Where on the wall this picture hangs: the current one dark, pictures with art grey, the rest light. */
@Composable
private fun Dots(board: PuzzleBoard, current: Int) {
    val description = stringResource(R.string.picture_x_of_x, current + 1, board.pictures.size)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            Modifier.clearAndSetSemantics { contentDescription = description },
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            board.pictures.forEachIndexed { index, picture ->
                val color = when {
                    index == current -> SyllColors.ink800
                    picture.art != null -> SyllColors.ink400
                    else -> SyllColors.ink200
                }
                Box(Modifier.size(7.dp).background(color, CircleShape))
            }
        }
    }
}

// region Frame and label

/** Grows with a long title, up to the frame above it. */
private val GALLERY_LABEL_MIN_WIDTH = 208.dp
/** Two lines at the largest allowed text size, plus the padding. */
private val GALLERY_LABEL_HEIGHT = 72.dp
private val MOULDING = 10.dp
private val MAT = 26.dp
private val BEVEL = 2.dp

/** Draws the frame's moulding, mat and bevel around the window that starts at [window] (px), as iOS layers them. */
private fun DrawScope.drawFrame() {
    val moulding = MOULDING.toPx()
    val mat = MAT.toPx()
    // Matte black moulding, lit from above.
    drawRect(
        Brush.linearGradient(
            0f to SyllColors.galleryMouldingTop, 0.38f to SyllColors.galleryMoulding, 1f to SyllColors.galleryMouldingBottom,
            start = Offset(size.width * 0.35f, 0f), end = Offset(size.width * 0.65f, size.height),
        ),
    )
    drawRect(Color.White.copy(alpha = 0.22f), size = Size(size.width, 1.dp.toPx()))
    drawRect(Color.Black.copy(alpha = 0.35f), topLeft = Offset(0f, size.height - 1.dp.toPx()), size = Size(size.width, 1.dp.toPx()))
    // The wide warm-white mat.
    val matSide = size.width - 2 * moulding
    translate(moulding, moulding) {
        drawRect(SyllColors.galleryMat, size = Size(matSide, matSide))
        drawRect(Brush.verticalGradient(listOf(SyllColors.galleryShadow.copy(alpha = 0.3f), Color.Transparent), endY = 5.dp.toPx()), size = Size(matSide, 5.dp.toPx()))
        drawRect(SyllColors.galleryShadow.copy(alpha = 0.12f), size = Size(matSide, matSide), style = Stroke(1.dp.toPx()))
    }
    // The bevelled window's thin light core.
    val bevelOrigin = moulding + mat
    val bevelSide = size.width - 2 * bevelOrigin
    translate(bevelOrigin, bevelOrigin) {
        drawRect(
            Brush.linearGradient(listOf(Color.White, SyllColors.galleryBevel), start = Offset.Zero, end = Offset(bevelSide, bevelSide)),
            size = Size(bevelSide, bevelSide),
        )
        drawRect(SyllColors.galleryShadow.copy(alpha = 0.18f), size = Size(bevelSide, bevelSide), style = Stroke(0.5.dp.toPx()))
    }
}

/** The shade the mat's edge casts on the picture behind it. */
private fun DrawScope.drawWindowRecess(window: Float) {
    val windowSide = size.width - 2 * window
    translate(window, window) {
        drawRect(
            Brush.verticalGradient(listOf(SyllColors.galleryShadow.copy(alpha = 0.25f), Color.Transparent), endY = 4.dp.toPx()),
            size = Size(windowSide, 4.dp.toPx()),
        )
    }
}

/**
 * iOS `GalleryFrame`: a matte black moulding with depth (lit on top, darker below), a wide warm-white mat whose
 * bevelled window shows a thin light core, the picture set back under the mat's edge, and a soft shadow on the wall.
 * [side] is the frame's outer side.
 */
@Composable
fun GalleryFrame(picture: PuzzleBoard.Picture, side: Dp, modifier: Modifier = Modifier) {
    val pictureSide = maxOf(0.dp, side - (MOULDING + MAT + BEVEL) * 2)
    // A picture reads the same way in every language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier
                .size(side)
                .shadow(14.dp, RectangleShape, clip = false, ambientColor = SyllColors.galleryShadow, spotColor = SyllColors.galleryShadow)
                .drawBehind { drawFrame() }
                .drawWithContent {
                    drawContent()
                    drawWindowRecess((MOULDING + MAT + BEVEL).toPx())
                },
            contentAlignment = Alignment.Center,
        ) {
            // The painting with its pieces so far; an empty window for a picture not reached yet, which is never shown.
            if (picture.art != null) {
                PuzzlePictureView(picture, picture.placed, pictureSide, radius = 0.dp)
            } else {
                Box(Modifier.size(pictureSide).background(SyllColors.galleryEmpty))
            }
        }
    }
}

/** What a museum label says, resolved once so the share card can draw it off screen. */
private class LabelStrings(
    val inProgress: String,
    val notPieced: String,
    val pictureOf: (Int, Int) -> String,
    val placed: (Int, Int) -> String,
    val pieces: (Int) -> String,
)

@Composable
private fun labelStrings(): LabelStrings {
    val context = LocalContext.current
    return LabelStrings(
        inProgress = stringResource(R.string.picture_in_progress),
        notPieced = stringResource(R.string.not_pieced_yet),
        pictureOf = { index, total -> context.getString(R.string.picture_x_x, index, total) },
        placed = { placed, pieces -> context.getString(R.string.x_x_placed, placed, pieces) },
        pieces = { count -> context.resources.getQuantityString(R.plurals.x_pieces, count, count) },
    )
}

@Composable
private fun galleryTitle(picture: PuzzleBoard.Picture): String {
    val language = LocalAppSettingsStore.current.language
    return when {
        picture.isComplete -> picture.name(language)
        // The name shows only once the picture is finished.
        picture.art != null -> stringResource(R.string.picture_in_progress)
        else -> stringResource(R.string.not_pieced_yet)
    }
}

private fun labelLines(board: PuzzleBoard, index: Int, strings: LabelStrings, language: AppLanguage): Pair<AnnotatedString, AnnotatedString> {
    val picture = board.pictures[index]
    val isCurrent = !picture.isComplete && picture.art != null
    val title = when {
        picture.isComplete -> picture.name(language)
        picture.art != null -> strings.inProgress
        else -> strings.notPieced
    }
    val first = buildAnnotatedString {
        if (picture.isComplete) {
            withStyle(SpanStyle(color = SyllColors.ink, fontWeight = FontWeight.SemiBold, fontStyle = FontStyle.Italic)) { append(title) }
        } else {
            withStyle(SpanStyle(color = SyllColors.mutedInk)) { append(title) }
        }
    }
    val second = buildAnnotatedString {
        append(strings.pictureOf(index + 1, board.pictures.size))
        append(" · ")
        if (isCurrent) {
            withStyle(SpanStyle(color = SyllColors.rewardInk, fontWeight = FontWeight.SemiBold)) {
                append(strings.placed(picture.placed.size, picture.pieces))
            }
        } else {
            append(strings.pieces(picture.pieces))
        }
    }
    return first to second
}

/**
 * iOS `GalleryLabel`: a museum label under the frame's end edge, two lines: the title in italic (the one thing to
 * read), then where the picture hangs and its pieces. Every picture has both lines, so the label keeps its height and
 * the wall doesn't jump while swiping. One tight shadow, as if flat on the wall.
 */
@Composable
fun GalleryLabel(board: PuzzleBoard, index: Int, modifier: Modifier = Modifier) {
    val language = LocalAppSettingsStore.current.language
    val (first, second) = labelLines(board, index, labelStrings(), language)
    // Fixed height on a wall: the largest text sizes would spill out of the label.
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, minOf(density.fontScale, 1.3f))) {
        Column(
            modifier
                .widthIn(min = GALLERY_LABEL_MIN_WIDTH)
                .height(GALLERY_LABEL_HEIGHT)
                .shadow(1.dp, RoundedCornerShape(2.dp), ambientColor = SyllColors.galleryShadow, spotColor = SyllColors.galleryShadow)
                .clip(RoundedCornerShape(2.dp))
                .background(SyllColors.galleryLabel)
                .padding(horizontal = Spacing.m, vertical = Spacing.s)
                .semantics(mergeDescendants = true) { },
            verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
        ) {
            Text(first, style = Typography.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(second, style = Typography.micro, color = SyllColors.bodyInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// endregion

// region Save and share

/** Saved: the painting alone, as it came (a Lab crop at the demo painting's size), to use as it is. */
private fun crop(source: PuzzlePaintingSource): Bitmap {
    val bitmap = source.bitmap.asAndroidBitmap()
    return Bitmap.createBitmap(bitmap, source.srcOffset.x, source.srcOffset.y, source.srcSize.width, source.srcSize.height)
}

/** Into the photos (Pictures/Syll). From Android 10 no permission is needed; before it, the caller asked for it. */
internal fun saveToPhotos(context: Context, image: Bitmap, name: String): Boolean = runCatching {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "$name.jpg")
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Syll")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    resolver.openOutputStream(uri)?.use { image.compress(Bitmap.CompressFormat.JPEG, 95, it) } ?: return false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
    }
    true
}.getOrDefault(false)

/** iOS `GalleryShareCard`: the picture hanging on the wall with its label, drawn at 3× for sharing. */
private fun renderShareCard(
    board: PuzzleBoard,
    index: Int,
    painting: PuzzlePaintingSource,
    measurer: TextMeasurer,
    strings: LabelStrings,
    language: AppLanguage,
): Bitmap {
    val density = Density(3f, 1f)
    val frameSide = 320.dp
    val padding = Spacing.xl
    val vertical = Spacing.xl + Spacing.m
    val widthPx = with(density) { (frameSide + padding * 2).toPx() }.toInt()
    val heightPx = with(density) { (vertical * 2 + frameSide + Spacing.l + GALLERY_LABEL_HEIGHT).toPx() }.toInt()
    val image = ImageBitmap(widthPx, heightPx)
    val (first, second) = labelLines(board, index, strings, language)
    CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(image), Size(widthPx.toFloat(), heightPx.toFloat())) {
        drawRect(SyllColors.galleryWall)
        val side = frameSide.toPx()
        val left = padding.toPx()
        val top = vertical.toPx()
        // A soft shadow on the wall, then the frame.
        translate(left, top + 6.dp.toPx()) { drawRect(SyllColors.galleryShadow.copy(alpha = 0.12f), size = Size(side, side)) }
        translate(left, top) {
            val window = (MOULDING + MAT + BEVEL).toPx()
            val frame = this
            frame.drawIntoFrame(side) { drawFrame() }
            val pictureSide = side - 2 * window
            translate(window, window) {
                drawImage(painting.bitmap, painting.srcOffset, painting.srcSize, dstSize = IntSize(pictureSide.toInt(), pictureSide.toInt()))
            }
            frame.drawIntoFrame(side) { drawWindowRecess(window) }
        }
        // The label under the frame's end edge.
        val inner = (side - 2 * Spacing.m.toPx()).toInt()
        val firstLayout = measurer.measure(first, Typography.body, maxLines = 1, overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = inner), density = density)
        val secondLayout = measurer.measure(
            second, Typography.micro.copy(color = SyllColors.bodyInk), maxLines = 1, overflow = TextOverflow.Ellipsis,
            constraints = Constraints(maxWidth = inner), density = density,
        )
        val labelWidth = maxOf(GALLERY_LABEL_MIN_WIDTH.toPx(), maxOf(firstLayout.size.width, secondLayout.size.width) + 2 * Spacing.m.toPx())
        val labelHeight = GALLERY_LABEL_HEIGHT.toPx()
        val labelLeft = left + side - labelWidth
        val labelTop = top + side + Spacing.l.toPx()
        translate(labelLeft, labelTop + 1.dp.toPx()) { drawRect(SyllColors.galleryShadow.copy(alpha = 0.22f), size = Size(labelWidth, labelHeight)) }
        translate(labelLeft, labelTop) {
            drawRect(SyllColors.galleryLabel, size = Size(labelWidth, labelHeight))
            drawText(firstLayout, topLeft = Offset(Spacing.m.toPx(), Spacing.s.toPx()))
            drawText(secondLayout, topLeft = Offset(Spacing.m.toPx(), Spacing.s.toPx() + firstLayout.size.height + Spacing.xxs.toPx()))
        }
    }
    return image.asAndroidBitmap()
}

/** Runs [block] with the draw size set to the frame's square. */
private fun DrawScope.drawIntoFrame(side: Float, block: DrawScope.() -> Unit) {
    val previous = drawContext.size
    drawContext.size = Size(side, side)
    block()
    drawContext.size = previous
}

// endregion

// region Full screen

/** iOS `GalleryFullScreen`: the picture alone, edge to edge on the wall, zoomed by a pinch and moved with a finger; a tap or ✕ goes back. */
@Composable
private fun GalleryFullScreen(picture: PuzzleBoard.Picture, onClose: () -> Unit) {
    val language = LocalAppSettingsStore.current.language
    var zoom by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.fillMaxSize().background(SyllColors.galleryWall).safeDrawingPadding()) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val side = maxWidth
                val sidePx = constraints.maxWidth.toFloat()
                PuzzlePainting(
                    picture.art,
                    side,
                    Modifier
                        .clip(RectangleShape)
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, gesture, _ ->
                                zoom = (zoom * gesture).coerceIn(1f, MotionTokens.galleryMaxZoom)
                                // Only a zoomed picture moves, and never past its own edges.
                                val limit = sidePx * (zoom - 1) / 2
                                offset = if (zoom == 1f) Offset.Zero else Offset(
                                    (offset.x + pan.x).coerceIn(-limit, limit),
                                    (offset.y + pan.y).coerceIn(-limit, limit),
                                )
                            }
                        }
                        .pointerInput(Unit) { detectTapGestures { onClose() } }
                        .graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = offset.x
                            translationY = offset.y
                        }
                        .semantics { contentDescription = picture.name(language) },
                )
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.xs)) {
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onClose) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.close), tint = SyllColors.ink)
                }
            }
            Text(
                stringResource(R.string.pinch_to_zoom),
                Modifier.align(Alignment.BottomCenter).padding(bottom = Spacing.xl).clearAndSetSemantics { },
                style = Typography.secondary,
                color = SyllColors.mutedInk,
            )
        }
    }
}

// endregion
