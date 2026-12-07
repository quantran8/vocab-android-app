package com.syll.features.yearreview

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.syll.R
import com.syll.designsystem.components.ActionButtonKind
import com.syll.designsystem.components.PrimaryButton
import com.syll.designsystem.components.SecondaryButton
import com.syll.designsystem.components.SymbolIcons
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.motion.MotionSpec
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.tokens.Radii
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.yearreview.YearEdition
import com.syll.domain.yearreview.YearReview
import com.syll.features.dailychallenge.saveToPhotos
import com.syll.features.journey.Postmark
import com.syll.features.journey.formatNumber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import com.syll.features.journey.appLocale

// The year's stamp set (ios_app docs/ui-mockup.html 11.12): the share image, and the album's picture of a year.

// region Shapes

/** iOS `YearPerforatedShape`: a stamp's punched outline at any size, half-round holes, a whole tooth at each corner. */
fun perforatedPath(size: Size, toothRadius: Float): Path {
    val corners = listOf(Offset(0f, 0f), Offset(size.width, 0f), Offset(size.width, size.height), Offset(0f, size.height))
    return Path().apply {
        moveTo(0f, 0f)
        for (side in 0 until 4) {
            val start = corners[side]
            val end = corners[(side + 1) % 4]
            val length = abs(end.x - start.x) + abs(end.y - start.y)
            val holes = max(3, (length / (toothRadius * 4.4f)).roundToInt())
            val tooth = (length - holes * 2 * toothRadius) / (holes + 1)
            val heading = side * 90f
            for (hole in 0 until holes) {
                val along = (tooth + toothRadius + hole * (tooth + 2 * toothRadius)) / length
                val center = Offset(start.x + (end.x - start.x) * along, start.y + (end.y - start.y) * along)
                // Bites into the stamp: from the far side of the hole, through its inner side.
                arcTo(Rect(center, toothRadius), heading + 180f, -180f, false)
            }
            lineTo(end.x, end.y)
        }
        close()
    }
}

/** iOS `SprigShape`: the weekly stamp's sprig, in the stamp's 56 × 66 design space, scaled to [width]. */
fun sprigPath(width: Float, top: Float = 0f): Path {
    val scale = width / 56f
    fun point(x: Float, y: Float) = Offset(x * scale, y * scale + top)
    val path = Path()
    val stem = Rect(point(27.25f, 17.25f), point(28.75f, 41.75f))
    path.addRoundRect(androidx.compose.ui.geometry.RoundRect(stem, androidx.compose.ui.geometry.CornerRadius(0.75f * scale)))
    // (y, length, angle, halfWidth), as SPRIG in the iOS illustration generator.
    val leaves = listOf(
        floatArrayOf(21f, 11f, 0f, 3.6f), floatArrayOf(28f, 11f, -48f, 3.4f), floatArrayOf(28f, 11f, 48f, 3.4f),
        floatArrayOf(36f, 12.5f, -56f, 3.6f), floatArrayOf(36f, 12.5f, 56f, 3.6f),
    )
    for ((y, length, angle, half) in leaves.map { listOf(it[0], it[1], it[2], it[3]) }) {
        val radians = angle * PI.toFloat() / 180f
        val c = cos(radians)
        val s = sin(radians)
        fun leaf(x: Float, ly: Float) = point(28f + x * c - ly * s, y + x * s + ly * c)
        val origin = leaf(0f, 0f)
        val tip = leaf(0f, -length)
        val a1 = leaf(-half, -length * 0.35f)
        val a2 = leaf(-half * 0.8f, -length * 0.75f)
        val b1 = leaf(half * 0.8f, -length * 0.75f)
        val b2 = leaf(half, -length * 0.35f)
        path.moveTo(origin.x, origin.y)
        path.cubicTo(a1.x, a1.y, a2.x, a2.y, tip.x, tip.y)
        path.cubicTo(b1.x, b1.y, b2.x, b2.y, origin.x, origin.y)
        path.close()
    }
    return path
}

/** iOS `YearWeekStamp`: one week with study, the weekly stamp's paper and sprig, without a day. */
@Composable
fun YearWeekStamp(width: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(width, width * 66f / 56f)) {
        val unit = size.width / 56f
        drawPath(perforatedPath(size, size.width * 0.045f), SyllColors.blue200)
        drawRect(SyllColors.blue700, Offset(6 * unit, 6 * unit), Size(size.width - 12 * unit, size.height - 12 * unit))
        // The sprig fills the frame from its top, moved down as on iOS.
        drawPath(sprigPath(size.width, top = (size.height - size.width * 66f / 56f) / 2 + 7.5f * unit), SyllColors.blue200)
    }
}

// endregion

// region Motion

/** iOS `yearStamp`: a stamp struck onto the page, from large and turned, onto its place. */
fun Modifier.yearStamp(isShown: Boolean, delay: Double): Modifier = yearStrike(isShown, delay, 1.9f, -14f, MotionTokens.yearStamp)

/** iOS `yearSlam`: the postmark's arrival, from large and turned to its place, with a bounce. */
fun Modifier.yearSlam(isShown: Boolean, delay: Double): Modifier = yearStrike(isShown, delay, 2.4f, -22f, MotionTokens.yearSlam)

private fun Modifier.yearStrike(isShown: Boolean, delay: Double, fromScale: Float, fromTurn: Float, spec: MotionSpec): Modifier = composed {
    val motion = LocalMotion.current
    // Already shown (the exported image): laid down from the start, like SwiftUI's animation on change only.
    val progress = remember { Animatable(if (motion.reduceMotion || isShown) 1f else 0f) }
    LaunchedEffect(isShown, motion.reduceMotion) {
        when {
            motion.reduceMotion -> progress.snapTo(1f)
            isShown && progress.value < 1f -> {
                delay((delay * 1000).toLong())
                progress.animateTo(1f, spec.spec())
            }
        }
    }
    graphicsLayer {
        val p = progress.value
        val scale = fromScale + (1f - fromScale) * p
        scaleX = scale
        scaleY = scale
        rotationZ = fromTurn * (1f - p)
        alpha = p.coerceIn(0f, 1f)
    }
}

// endregion

/** dp as sp at any font scale: text drawn on a stamp keeps its size like the stamp around it. */
@Composable
private fun Dp.fixedSp(): TextUnit = with(LocalDensity.current) { this@fixedSp.toSp() }

/**
 * Text that shrinks (down to [minScale]) until it fits [maxLines], never cut: a topic name may be long.
 * iOS `minimumScaleFactor`.
 */
@Composable
fun ShrinkingText(
    text: AnnotatedString,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    minScale: Float = 0.5f,
    color: Color = Color.Unspecified,
    textAlign: TextAlign? = null,
) {
    var scale by remember(text, style) { mutableFloatStateOf(1f) }
    Text(
        text,
        modifier,
        color = color,
        style = style.copy(fontSize = style.fontSize * scale, letterSpacing = if (style.letterSpacing.isSp) style.letterSpacing * scale else style.letterSpacing),
        maxLines = maxLines,
        softWrap = maxLines > 1,
        textAlign = textAlign,
        onTextLayout = { result: TextLayoutResult ->
            if (result.hasVisualOverflow && scale > minScale) scale = max(minScale, scale - 0.05f)
        },
    )
}

@Composable
fun ShrinkingText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    minScale: Float = 0.5f,
    color: Color = Color.Unspecified,
    textAlign: TextAlign? = null,
) = ShrinkingText(AnnotatedString(text), style, modifier, maxLines, minScale, color, textAlign)

/**
 * iOS `YearBigStamp`: the year's own words woven into the ground (rows for 2027, rings for 2028), the new words in the
 * middle, the year as its value in the corner. Every learner's stamp differs because the weave is theirs.
 */
@Composable
fun YearBigStamp(review: YearReview, width: Dp, modifier: Modifier = Modifier) {
    val edition = review.edition
    val height = width / edition.bigStampAspect
    val margin = width * 0.04f
    val panelWidth = width - margin * 2
    val panelHeight = height - margin * 2
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(modifier.size(width, height).shadow(1.5.dp, RoundedCornerShape(0.dp), ambientColor = SyllColors.galleryShadow, spotColor = SyllColors.galleryShadow, clip = false)) {
            Canvas(Modifier.fillMaxSize()) { drawPath(perforatedPath(size, size.width * 0.017f), Color.White) }
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(panelWidth, panelHeight)
                    .clip(RoundedCornerShape(0.dp))
                    .background(edition.stampPanel),
            ) {
                when (edition.weave) {
                    YearWeave.ROWS -> WeaveRows(review, width, panelWidth, panelHeight)
                    YearWeave.RINGS -> WeaveRings(review, width, panelWidth, panelHeight)
                }
                Box(Modifier.fillMaxSize().padding(4.dp).border(1.dp, Color.White.copy(alpha = 0.6f)))
                Box(Modifier.fillMaxSize().padding(7.dp).border(0.6.dp, Color.White.copy(alpha = 0.3f)))
            }
            Column(Modifier.fillMaxSize().padding(margin + 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Text("SYLL", color = Color.White, fontSize = (width * 0.046f).fixedSp(), fontWeight = FontWeight.ExtraBold, letterSpacing = 1.6.sp)
                    Spacer(Modifier.weight(1f))
                    Text("${review.year}", color = Color.White, fontSize = (width * 0.077f).fixedSp(), fontWeight = FontWeight.ExtraBold)
                }
                Spacer(Modifier.weight(1f))
                ShrinkingText(
                    formatNumber(review.newWords),
                    TextStyle(fontSize = (width * if (edition.weave == YearWeave.RINGS) 0.17f else 0.27f).fixedSp(), fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.5).sp),
                    color = Color.White,
                )
                Text(stringResource(R.string.new_words), color = Color.White, fontSize = (width * 0.066f).fixedSp(), fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Rows of the year's words; the comeback word and the first word lit in white. */
@Composable
private fun WeaveRows(review: YearReview, width: Dp, panelWidth: Dp, panelHeight: Dp) {
    val lemmas = review.lemmas.ifEmpty { listOf("syll") }
    val lit = listOfNotNull(review.comeback?.lemma, review.first?.lemma)
    val lineHeight = width * 0.056f
    val count = (panelHeight / lineHeight).toInt() + 2
    val ink = review.edition.stampWeave.copy(alpha = 0.5f)
    val fontSize = (width * 0.043f).fixedSp()
    Box(Modifier.size(panelWidth, panelHeight)) {
        Column {
            repeat(count) { row ->
                // The comeback word lights the fifth row, the first word a row near the bottom.
                val rowLit = when (row) {
                    4 -> lit.lastOrNull()
                    count - 6 -> lit.firstOrNull()
                    else -> null
                }
                val words = (0 until 9).map { lemmas[(row * 7 + it * 3) % lemmas.size] }.toMutableList()
                if (rowLit != null) words[1] = rowLit
                val line = buildAnnotatedString {
                    words.forEachIndexed { index, word ->
                        if (index > 0) append(" · ")
                        if (word == rowLit) withStyle(SpanStyle(color = Color.White)) { append(word) } else append(word)
                    }
                }
                Text(
                    line,
                    Modifier
                        .height(lineHeight)
                        .wrapContentSize(Alignment.TopStart, unbounded = true)
                        .offset(x = -(width * 0.07f) * (row % 3)),
                    color = ink,
                    fontSize = fontSize,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    listOf(review.edition.stampPanel.copy(alpha = 0.95f), review.edition.stampPanel.copy(alpha = 0.5f), Color.Transparent),
                    radius = with(LocalDensity.current) { (width * 0.5f).toPx() },
                ),
            ),
        )
    }
}

@Composable
private fun WeaveRings(review: YearReview, width: Dp, panelWidth: Dp, panelHeight: Dp) {
    Box(Modifier.size(panelWidth, panelHeight), contentAlignment = Alignment.Center) {
        YearWordRings(
            lemmas = review.lemmas,
            color = review.edition.stampWeave.copy(alpha = 0.55f),
            fontSize = max(4f, width.value / 22f).dp,
            firstRadius = width * 0.26f,
            step = width * 0.0625f,
            rings = 9,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier
                .size(width * 0.454f)
                .background(review.edition.stampPanel, CircleShape)
                .border(1.dp, Color.White.copy(alpha = 0.6f), CircleShape),
        )
    }
}

/** iOS `YearSmallStamp`: one figure, its caption, and an engraved one-colour vignette cropped by the frame. */
@Composable
private fun YearSmallStamp(stamp: SmallStamp, width: Dp, height: Dp, modifier: Modifier = Modifier) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(modifier.size(width, height).shadow(1.5.dp, RoundedCornerShape(0.dp), clip = false, ambientColor = SyllColors.galleryShadow, spotColor = SyllColors.galleryShadow)) {
            Canvas(Modifier.fillMaxSize()) { drawPath(perforatedPath(size, 2.6.dp.toPx()), stamp.paper) }
            Box(Modifier.fillMaxSize().padding(5.dp).clip(RoundedCornerShape(0.dp)).background(stamp.panel)) {
                val engraving = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = height * 0.18f, y = height * 0.12f)
                    .size(height * 0.95f)
                when (val vignette = stamp.vignette) {
                    is Vignette.Sprig -> Canvas(engraving) {
                        val w = size.height * 56f / 66f
                        translate((size.width - w) / 2, 0f) { drawPath(sprigPath(w), stamp.ink.copy(alpha = 0.3f)) }
                    }
                    is Vignette.Symbol -> Icon(vignette.icon, null, engraving, tint = stamp.ink.copy(alpha = 0.3f))
                }
                Box(Modifier.fillMaxSize().padding(3.dp).border(0.8.dp, stamp.ink.copy(alpha = 0.45f)))
            }
            Column(
                Modifier.align(Alignment.CenterStart).padding(start = 13.dp, end = height * 0.5f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                // A topic name may be long: two lines, then smaller, never cut.
                ShrinkingText(stamp.value, TextStyle(fontSize = 16.dp.fixedSp(), fontWeight = FontWeight.ExtraBold), maxLines = 2, minScale = 0.55f, color = stamp.ink)
                ShrinkingText(
                    stamp.caption.uppercase(),
                    TextStyle(fontSize = 8.5.dp.fixedSp(), fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
                    maxLines = 2,
                    minScale = 0.8f,
                    color = stamp.ink.copy(alpha = 0.85f),
                )
            }
        }
    }
}

private sealed interface Vignette {
    data object Sprig : Vignette
    data class Symbol(val icon: androidx.compose.ui.graphics.vector.ImageVector) : Vignette
}

private data class SmallStamp(
    val id: Int,
    val paper: Color,
    val panel: Color,
    val ink: Color,
    val value: String,
    val caption: String,
    val vignette: Vignette,
)

enum class YearStampSetFormat(val width: Dp, val height: Dp) {
    STORY(252.dp, 448.dp),
    SQUARE(300.dp, 300.dp),
}

/** iOS `YearStampSetCard`: the whole set on its album page. [isShown] false lays nothing down yet. */
@Composable
fun YearStampSetCard(review: YearReview, format: YearStampSetFormat, modifier: Modifier = Modifier, isShown: Boolean = true) {
    // One small stamp per page the year has, in a fixed order; the comeback word comes last and lies wide.
    val smalls = buildList {
        add(SmallStamp(0, SyllColors.ink300, SyllColors.ink800, Color.White, formatNumber(review.studyDays), stringResource(R.string.study_days), Vignette.Sprig))
        review.topics.firstOrNull()?.let { topic ->
            val ink = if (topic.tint.luminance() > 0.62f) SyllColors.ink900 else Color.White
            add(SmallStamp(1, Color.White, topic.tint, ink, topic.title, stringResource(R.string.top_topic), Vignette.Symbol(SymbolIcons.icon(topic.icon))))
        }
        review.speaking?.takeIf { it.words > 0 }?.let {
            add(SmallStamp(2, SyllColors.blue200, SyllColors.blue600, Color.White, formatNumber(it.words), stringResource(R.string.words_spoken), Vignette.Symbol(Icons.Outlined.Mic)))
        }
        // A figure of 0 is no stamp: no data, nothing shown.
        review.puzzle?.takeIf { it.completed > 0 }?.let {
            add(SmallStamp(3, SyllColors.sun200, SyllColors.sun500, SyllColors.sun900, formatNumber(it.completed), stringResource(R.string.pictures), Vignette.Symbol(Icons.Outlined.Extension)))
        }
    }
    val comeback = review.comeback?.let {
        SmallStamp(4, SyllColors.green200, SyllColors.green700, Color.White, it.lemma, stringResource(R.string.comeback_word), Vignette.Symbol(Icons.Outlined.Replay))
    }
    val title = stringResource(R.string.syll_x_stamp_set, "${review.year}")
    val period = YearDay.period(review.period, appLocale())
    val tilts = listOf(-3f, 2f, 2f, -2f, 1f)

    @Composable
    fun small(stamp: SmallStamp, width: Dp, height: Dp, index: Int) {
        YearSmallStamp(stamp, width, height, Modifier.rotate(tilts[index % tilts.size]).yearStamp(isShown, 1.0 + index * 0.2))
    }

    @Composable
    fun big(width: Dp) {
        Box {
            YearBigStamp(review, width, Modifier.rotate(review.edition.stampTilt).yearStamp(isShown, 0.25))
            val isFirst = review.edition == YearEdition.Y2027
            Postmark(
                Modifier
                    .align(if (isFirst) Alignment.BottomStart else Alignment.TopEnd)
                    .offset(x = if (isFirst) (-30).dp else 34.dp, y = if (isFirst) 26.dp else (-20).dp)
                    .rotate(if (isFirst) 0f else 26f)
                    .yearSlam(isShown, 1.0 + (smalls.size + 1) * 0.2 + 0.25),
                word = "${review.year}",
                ink = review.edition.postmarkInk,
                textInk = review.edition.postmarkInk,
                accessibilityText = "${review.year}",
            )
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            modifier
                .size(format.width, format.height)
                .clip(RoundedCornerShape(Radii.tile))
                .yearPaper(review.edition)
                .padding(Spacing.m)
                .clearAndSetSemantics { contentDescription = "$title, $period" },
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            Row(Modifier.height(28.dp), horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.launch_syllie), null, Modifier.width(28.dp))
                // The period travels with the image: a shared set says what it counts.
                Column {
                    ShrinkingText(title.uppercase(), TextStyle(fontSize = 10.5.dp.fixedSp(), fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp), minScale = 0.7f, color = SyllColors.ink800)
                    ShrinkingText(period, TextStyle(fontSize = 10.dp.fixedSp(), fontWeight = FontWeight.SemiBold), minScale = 0.7f, color = SyllColors.ink500)
                }
            }
            when (format) {
                YearStampSetFormat.STORY -> {
                    val rows = (smalls.size + 1) / 2
                    val smallArea = rows * 52f + max(0, rows - 1) * 8f + (if (comeback == null) 0f else 52f)
                    val bigHeight = minOf(if (review.edition.weave == YearWeave.RINGS) 196f else 250f, 416f - 40f - Spacing.s.value - smallArea)
                    val bigWidth = minOf(196f, bigHeight * review.edition.bigStampAspect)
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        big(bigWidth.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            smalls.chunked(2).forEachIndexed { row, pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                                    pair.forEachIndexed { column, stamp -> small(stamp, 104.dp, 52.dp, row * 2 + column) }
                                    if (pair.size == 1) Spacer(Modifier.width(104.dp))
                                }
                            }
                        }
                        comeback?.let { small(it, 216.dp, 44.dp, smalls.size) }
                    }
                }
                YearStampSetFormat.SQUARE -> {
                    val column = (smalls.take(2) + (comeback?.let(::listOf) ?: smalls.drop(2).take(1))).take(3)
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.Top) {
                        big(150.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            column.forEachIndexed { index, stamp -> small(stamp, 104.dp, 60.dp, index) }
                        }
                    }
                }
            }
        }
    }
}

/** The album page: ruled for 2027, dotted for 2028. */
private fun Modifier.yearPaper(edition: YearEdition): Modifier = composed {
    val ground = edition.paperColor
    val paper = edition.paper
    this
        .background(ground)
        .drawWithContent {
            when (paper) {
                YearPaper.RULED -> {
                    var y = 27.dp.toPx()
                    while (y < size.height) {
                        drawRect(SyllColors.galleryShadow.copy(alpha = 0.05f), Offset(0f, y), Size(size.width, 1.dp.toPx()))
                        y += 28.dp.toPx()
                    }
                }
                YearPaper.DOTTED -> {
                    val step = 12.dp.toPx()
                    var x = 6.dp.toPx()
                    while (x < size.width) {
                        var y = 6.dp.toPx()
                        while (y < size.height) {
                            drawCircle(SyllColors.ink200, 1.1.dp.toPx(), Offset(x, y))
                            y += step
                        }
                        x += step
                    }
                }
            }
            drawContent()
        }
}

// region Export

/**
 * Sharing and saving a year's stamp set: the image is the end state at 3×, recorded from an off-screen copy ([Capture])
 * that the screen places once. Used by the share page and by a year of the album.
 */
class YearStampSetExport internal constructor(
    private val review: YearReview,
    private val layer: androidx.compose.ui.graphics.layer.GraphicsLayer,
    private val title: String,
    private val context: android.content.Context,
    private val scope: kotlinx.coroutines.CoroutineScope,
) {
    var savedFormats by mutableStateOf(setOf<YearStampSetFormat>())
        private set
    var couldNotSave by mutableStateOf(false)
        internal set
    internal var requestPermission: () -> Unit = {}
    internal var pending: YearStampSetFormat? = null

    private suspend fun image(): Bitmap? = runCatching { layer.toImageBitmap().asAndroidBitmap() }.getOrNull()

    /** The copy the image is taken from: recorded, never drawn. */
    @Composable
    fun Capture(format: YearStampSetFormat) {
        Box(Modifier.size(0.dp)) {
            CompositionLocalProvider(LocalDensity provides Density(3f, 1f)) {
                Box(
                    Modifier
                        .wrapContentSize(Alignment.TopStart, unbounded = true)
                        .drawWithContent { layer.record { this@drawWithContent.drawContent() } },
                ) {
                    YearStampSetCard(review, format, isShown = true)
                }
            }
        }
    }

    fun save(format: YearStampSetFormat) {
        if (format in savedFormats) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && pending == null) {
            pending = format
            requestPermission()
            return
        }
        pending = null
        scope.launch {
            val bitmap = image()
            val ok = bitmap != null && withContext(Dispatchers.IO) { saveToPhotos(context, bitmap, "Syll ${review.year}") }
            if (ok) savedFormats = savedFormats + format
            couldNotSave = !ok
        }
    }

    fun share() {
        scope.launch {
            val bitmap = image() ?: return@launch
            val file = withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "shared").apply { mkdirs() }
                File(dir, "syll-${review.year}.png").also { file -> file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TITLE, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, null))
        }
    }
}

@Composable
fun rememberYearStampSetExport(review: YearReview): YearStampSetExport {
    val layer = rememberGraphicsLayer()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.your_x_stamp_set, "${review.year}")
    val export = remember(review, layer) { YearStampSetExport(review, layer, title, context, scope) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val format = export.pending
        if (granted && format != null) export.save(format) else {
            export.pending = null
            export.couldNotSave = true
        }
    }
    export.requestPermission = { permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) }
    return export
}

/** The photo-access hint under a failed save. */
@Composable
fun CouldNotSaveText() {
    Text(
        stringResource(R.string.the_image_couldn_t_be_saved_check_photo_access_f),
        Modifier.fillMaxWidth(),
        style = Typography.secondary,
        color = SyllColors.errorInk,
        textAlign = TextAlign.Center,
    )
}

// endregion

// region Share page

/** iOS `YearSharePage`: the set, its two formats, and sharing or saving the image. */
@Composable
fun YearSharePage(review: YearReview) {
    val isShown = rememberShown()
    var format by remember { mutableStateOf(YearStampSetFormat.STORY) }
    val title = stringResource(R.string.your_x_stamp_set, "${review.year}")
    val export = rememberYearStampSetExport(review)

    YearPage(ground = if (review.edition == YearEdition.Y2027) SyllColors.blue50 else SyllColors.green50) {
        Text(
            title,
            Modifier.fillMaxWidth().yearReveal(isShown, 0.1),
            style = Typography.sheetTitle,
            textAlign = TextAlign.Center,
        )
        Box(Modifier.fillMaxWidth().padding(top = Spacing.s), contentAlignment = Alignment.Center) {
            export.Capture(format)
            YearStampSetCard(
                review,
                format,
                Modifier.shadow(15.dp, RoundedCornerShape(Radii.tile), ambientColor = SyllColors.galleryShadow, spotColor = SyllColors.galleryShadow),
                isShown = isShown,
            )
        }
        SingleChoiceSegmentedButtonRow(Modifier.width(220.dp).align(Alignment.CenterHorizontally).padding(top = Spacing.s)) {
            val options = listOf(YearStampSetFormat.STORY to R.string.story, YearStampSetFormat.SQUARE to R.string.square)
            options.forEachIndexed { index, (value, label) ->
                SegmentedButton(
                    selected = format == value,
                    onClick = { format = value },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = SyllColors.selectedSurface,
                        activeContentColor = SyllColors.selectedInk,
                        inactiveContainerColor = SyllColors.surface,
                        inactiveContentColor = SyllColors.ink,
                    ),
                ) { Text(stringResource(label), style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold)) }
            }
        }
        Spacer(Modifier.weight(1f))
        Column(Modifier.yearReveal(isShown, 2.2, YearRevealStyle.FADE), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (export.couldNotSave) CouldNotSaveText()
            PrimaryButton(stringResource(R.string.share), onClick = export::share, icon = Icons.Outlined.Share)
            val isSaved = format in export.savedFormats
            SecondaryButton(
                stringResource(if (isSaved) R.string.image_saved else R.string.save_image),
                onClick = { export.save(format) },
                icon = if (isSaved) Icons.Filled.Check else Icons.Outlined.FileDownload,
                kind = ActionButtonKind.OUTLINE,
            )
        }
    }
}

// endregion
