package com.syll.features.yearreview

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.syll.R
import com.syll.designsystem.components.pressScaleClickable
import com.syll.designsystem.tokens.Radii
import com.syll.designsystem.tokens.SyllColors
import com.syll.domain.yearreview.YearEdition
import com.syll.domain.yearreview.YearReview
import com.syll.domain.yearreview.YearReviewResponse

/**
 * iOS `YearReviewHomeCard` (ios_app docs/ui-mockup.html 11.0): the one card on Home that leaves the app's card style.
 * The issue's art is an image; the year, the numbers, the stickers and the button are drawn here on the art's 342 × 320
 * grid, scaled to the card's width. The card keeps that ratio on every phone.
 */
@Composable
fun YearReviewHomeCard(entry: YearReviewResponse.YearEntry, review: YearReview?, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val edition = YearEdition.of(entry.edition)
    val title = stringResource(R.string.your_year_of_learning)
    val newWords = pluralStringResource(R.plurals.x_new_words_2, entry.newWords, entry.newWords)
    val studyDays = pluralStringResource(R.plurals.x_study_days_2, entry.activeDays, entry.activeDays)
    val hint = stringResource(R.string.look_back_at_your_year)
    val description = "$title, ${entry.year}. ${newWords.replace("**", "")}, ${studyDays.replace("**", "")}"
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(
            modifier
                .fillMaxWidth()
                .aspectRatio(DESIGN_WIDTH / DESIGN_HEIGHT)
                .clip(RoundedCornerShape(Radii.card))
                .pressScaleClickable(onClick = onOpen)
                .clearAndSetSemantics {
                    contentDescription = description
                    role = Role.Button
                    onClick(hint) { onOpen(); true }
                },
        ) {
            val k = maxWidth / DESIGN_WIDTH
            Image(painterResource(edition.homeBackground), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            Text(
                "Syll · " + title.uppercase(),
                Modifier.offset(16.dp * k.value, 16.dp * k.value),
                style = TextStyle(fontSize = (11.dp * k.value).asSp(), fontWeight = FontWeight.ExtraBold, letterSpacing = (1.6.dp * k.value).asSp()),
                color = edition.homeInk,
                maxLines = 1,
            )
            Text(
                "${entry.year}",
                Modifier.offset(8.dp * k.value, 20.dp * k.value),
                style = TextStyle(
                    fontSize = (128.dp * k.value).asSp(),
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-8.dp * k.value).asSp(),
                    shadow = Shadow(SyllColors.ink950.copy(alpha = 0.15f), Offset(0f, with(LocalDensity.current) { (2.dp * k.value).toPx() }), 0f),
                ),
                color = edition.homeInk,
                maxLines = 1,
                softWrap = false,
            )
            YearWeekStamp(
                46.dp * k.value,
                Modifier
                    .offset((DESIGN_WIDTH - 18 - 46).dp * k.value, 132.dp * k.value)
                    .rotate(14f)
                    .shadow(3.dp * k.value, RoundedCornerShape(0.dp), clip = false),
            )
            Sticker(bold(newWords), 17.dp * k.value, Color.White, SyllColors.ink950, k.value, Modifier.offset(16.dp * k.value, 168.dp * k.value).rotate(-6f))
            Sticker(bold(studyDays), 15.dp * k.value, SyllColors.ink950, Color.White, k.value, Modifier.offset(158.dp * k.value, 176.dp * k.value).rotate(4f))
            review?.comeback?.let { comeback ->
                Row(
                    Modifier
                        .offset(40.dp * k.value, 224.dp * k.value)
                        .rotate(3f)
                        .drawBehind {
                            drawRoundRect(SyllColors.ink950.copy(alpha = 0.3f), Offset(0f, (3.dp * k.value).toPx()), size, CornerRadius(size.height / 2))
                        }
                        .background(SyllColors.coral400, CircleShape)
                        .height(32.dp * k.value)
                        .padding(horizontal = 12.dp * k.value),
                    horizontalArrangement = Arrangement.spacedBy(4.dp * k.value),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Replay, null, Modifier.size(14.dp * k.value), tint = Color.White)
                    Text(comeback.lemma, style = TextStyle(fontSize = (13.dp * k.value).asSp(), fontWeight = FontWeight.ExtraBold), color = Color.White, maxLines = 1)
                }
            }
            Row(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp * k.value)
                    .height(44.dp * k.value)
                    .background(Color.White, CircleShape)
                    .padding(start = 16.dp * k.value, end = 6.dp * k.value),
                horizontalArrangement = Arrangement.spacedBy(8.dp * k.value),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShrinkingText(hint, TextStyle(fontSize = (15.dp * k.value).asSp(), fontWeight = FontWeight.ExtraBold), color = SyllColors.ink950, minScale = 0.7f)
                Box(Modifier.size(32.dp * k.value).background(SyllColors.ink950, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp * k.value), tint = Color.White)
                }
            }
        }
    }
}

private const val DESIGN_WIDTH = 342f
private const val DESIGN_HEIGHT = 320f

/** A cut-out sticker stuck on at an angle: the number bold, its label after it. */
@Composable
private fun Sticker(text: AnnotatedString, size: Dp, fill: Color, ink: Color, k: Float, modifier: Modifier) {
    val shape = RoundedCornerShape(10.dp * k)
    Box(
        modifier
            .widthIn(max = 170.dp * k)
            .drawBehind { drawRoundRect(SyllColors.ink950.copy(alpha = 0.3f), Offset(0f, (4.dp * k).toPx()), this.size, CornerRadius((10.dp * k).toPx())) }
            .background(fill, shape)
            .height(42.dp * k)
            .padding(horizontal = 12.dp * k),
        contentAlignment = Alignment.CenterStart,
    ) {
        ShrinkingText(text, TextStyle(fontSize = size.asSp(), fontWeight = FontWeight.SemiBold), color = ink, minScale = 0.6f)
    }
}

/** "**12** new words": the part between ** in bold, as iOS Markdown in a localized string. */
private fun bold(text: String): AnnotatedString = buildAnnotatedString {
    text.split("**").forEachIndexed { index, part ->
        if (index % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold)) { append(part) } else append(part)
    }
}

/** dp as sp at any font scale: the card is a picture, its text scales with it, never past it. */
@Composable
private fun Dp.asSp(): TextUnit = with(LocalDensity.current) { this@asSp.toSp() }
