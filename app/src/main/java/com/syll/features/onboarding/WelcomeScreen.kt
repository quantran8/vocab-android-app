package com.syll.features.onboarding

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.os.Build
import android.text.TextPaint
import android.text.TextUtils
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import app.rive.runtime.kotlin.core.RiveRenderImage
import app.rive.runtime.kotlin.core.ViewModelInstance
import com.syll.R
import com.syll.app.LocalAppScope
import com.syll.app.LocalAuthStore
import com.syll.app.LocalOnboardingStore
import com.syll.app.text
import com.syll.designsystem.components.BoundRiveArtboard
import com.syll.designsystem.components.PinnedActionBar
import com.syll.designsystem.components.PrimaryButton
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.features.auth.AuthFooterLink
import com.syll.features.auth.AuthStore
import com.syll.features.auth.SkyGradient
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/** iOS `WelcomeScreen`: the app's first screen. Syllie at play, the app's greeting, one button (ui-mockup.html, 0b.2). */
@Composable
internal fun WelcomeScreen() {
    val store = LocalOnboardingStore.current
    val auth = LocalAuthStore.current
    val appScope = LocalAppScope.current
    var isStageLoaded by remember { mutableStateOf(false) }
    // The greeting is about to finish: Syllie may come out from behind "hide".
    var isSyllieOn by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        // Drawn under the status bar: the sky reaches the top edge.
        WelcomeStage(isSyllieOn, onLoaded = { isStageLoaded = true }, modifier = Modifier.weight(1f).fillMaxWidth())

        Column(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.screenGutter).padding(top = Spacing.xl, bottom = Spacing.m),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            auth.accountDeletedNotice?.let {
                Text(it.text(), style = Typography.secondary, color = SyllColors.bodyInk, textAlign = TextAlign.Center)
            }
            WelcomeTitle(isStageLoaded, onSyllieCue = { isSyllieOn = true })
        }

        PinnedActionBar {
            PrimaryButton(stringResource(R.string.get_started), onClick = {
                auth.clearError()
                store.begin()
            })
        }
        // Always there. An account that hasn't finished onboarding is signed out first, or a learner in the wrong one
        // could never leave it; signed out, this device then opens on log-in.
        AuthFooterLink(
            prompt = stringResource(R.string.already_have_an_account),
            link = stringResource(R.string.log_in),
            onClick = {
                auth.clearError()
                if (auth.phase == AuthStore.Phase.SIGNED_IN) appScope.launch { auth.signOut() } else store.openSignIn()
            },
        )
    }
}

/**
 * The greeting: its letters rise one by one once the stage has loaded (loading it keeps the main thread busy, and
 * letters moving at the same time would drop frames), at the latest [MotionTokens.welcomeTitleLimit] after the screen.
 * [onSyllieCue] is called so that "hide" starts to rustle just as the last letter has settled.
 */
@Composable
private fun WelcomeTitle(isStageLoaded: Boolean, onSyllieCue: () -> Unit) {
    val motion = LocalMotion.current
    val text = stringResource(R.string.welcome_to_syll)
    val lines = remember(text) { welcomePieces(text) }
    val count = lines.sumOf { it.size }
    var hasArrived by remember { mutableStateOf(false) }
    val isShown = hasArrived || motion.reduceMotion
    val style = Typography.display.copy(color = SyllColors.ink, textAlign = TextAlign.Center)

    // Restarts when the stage has loaded; until then it only waits out the limit, so the greeting always comes.
    LaunchedEffect(isStageLoaded) {
        delay(((if (isStageLoaded) MotionTokens.welcomeTitleDelay else MotionTokens.welcomeTitleLimit) * 1000).toLong())
        hasArrived = true
        val end = max(count - 1, 0) * MotionTokens.welcomeTitleStagger + MotionTokens.welcomeLetterSettle
        delay((max(end - MotionTokens.welcomeHideLead, 0.0) * 1000).toLong())
        onSyllieCue()
    }

    val measurer = rememberTextMeasurer()
    BoxWithConstraints(
        Modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = text
            heading()
        },
        contentAlignment = Alignment.Center,
    ) {
        // At large text sizes the line has to wrap, which separate letters can't (iOS `ViewThatFits`).
        val widest = remember(text, style, constraints.maxWidth) {
            text.split("\n").maxOf { measurer.measure(it, style, softWrap = false).size.width }
        }
        if (widest > constraints.maxWidth) {
            Text(text, style = style, modifier = Modifier.fillMaxWidth())
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                var start = 0
                lines.forEach { pieces ->
                    val first = start
                    Row {
                        pieces.forEachIndexed { index, piece -> WelcomeLetter(piece, first + index, isShown, style) }
                    }
                    start += pieces.size
                }
            }
        }
    }
}

@Composable
private fun WelcomeLetter(piece: String, index: Int, isShown: Boolean, style: androidx.compose.ui.text.TextStyle) {
    val motion = LocalMotion.current
    val progress = remember { Animatable(if (isShown) 1f else 0f) }
    val rise = with(LocalDensity.current) { Spacing.s.toPx() }
    LaunchedEffect(isShown) {
        if (!isShown) return@LaunchedEffect
        if (!motion.reduceMotion) delay((index * MotionTokens.welcomeTitleStagger * 1000).roundToInt().toLong())
        progress.animateTo(1f, motion.animation(MotionTokens.welcomeLetter))
    }
    Text(
        piece,
        style = style,
        softWrap = false,
        modifier = Modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * rise
        },
    )
}

/** Letters by line; whole words for Arabic and Devanagari, whose letters join and change shape with their neighbours. */
internal fun welcomePieces(text: String): List<List<String>> {
    val joins = text.any { it.code in 0x0600..0x06FF || it.code in 0x0900..0x097F }
    return text.split("\n").map { line ->
        if (!joins) {
            // By grapheme, so a letter with its combining marks stays one piece.
            val breaks = java.text.BreakIterator.getCharacterInstance()
            breaks.setText(line)
            buildList {
                var start = breaks.first()
                var end = breaks.next()
                while (end != java.text.BreakIterator.DONE) {
                    add(line.substring(start, end))
                    start = end
                    end = breaks.next()
                }
            }
        } else {
            val words = line.split(" ")
            words.dropLast(1).map { "$it " } + words.takeLast(1)
        }
    }
}

/**
 * iOS `WelcomeStage`: words float around Syllie and he plays what each one means (peeks from behind "hide", bounces on
 * "bounce", dozes off on "sleep"). The `Welcome` artboard of `syllie.riv`; only the meanings come from here, as images,
 * so they are translated and move with their tiles. Reduced motion shows one still frame (`still`). Until [isSyllieOn]
 * the words float and Syllie stays hidden (`ready` false). Decorative, hidden from TalkBack.
 */
@Composable
private fun WelcomeStage(isSyllieOn: Boolean, onLoaded: () -> Unit, modifier: Modifier = Modifier) {
    val motion = LocalMotion.current
    val meanings = mapOf(
        "bounceMeaning" to stringResource(R.string.jump_up_and_down),
        "hideMeaning" to stringResource(R.string.stay_out_of_sight),
        "sleepMeaning" to stringResource(R.string.rest_with_eyes_closed),
    )
    var instance by remember { mutableStateOf<ViewModelInstance?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(instance, isSyllieOn) {
        instance?.let { runCatching { it.getBooleanProperty("ready").value = isSyllieOn } }
    }

    // Behind the artboard, whose white cloud bank ends the sky and runs into the canvas below.
    BoundRiveArtboard(
        artboard = "Welcome",
        modifier = modifier.background(SkyGradient).clipToBounds().clearAndSetSemantics {},
        configure = { vm ->
            vm.getBooleanProperty("still").value = motion.reduceMotion
            vm.getBooleanProperty("ready").value = isSyllieOn
            meanings.forEach { (property, meaning) ->
                // A meaning that can't be drawn leaves its tile with the word alone.
                runCatching { vm.getImageProperty(property).set(RiveRenderImage.fromBitmap(meaningBitmap(meaning))) }
                    .onFailure { Log.w("WelcomeStage", "$property: $it") }
            }
        },
        onReady = { _, vm ->
            instance = vm
            // After the first frames are queued, like iOS, which reports once the file has loaded.
            scope.launch { onLoaded() }
        },
    )
}

/** The placeholder image's size in the artboard, in points; drawn at 3x like iOS. */
private const val MEANING_WIDTH = 140
private const val MEANING_HEIGHT = 22
private const val MEANING_SCALE = 3

/** iOS `WelcomePlayer.png(of:)`: 16 pt semibold Blue 100 on one line, shrunk to at most 60 % before it is cut. */
private fun meaningBitmap(meaning: String): Bitmap {
    val width = MEANING_WIDTH * MEANING_SCALE
    val height = MEANING_HEIGHT * MEANING_SCALE
    val size = 16f * MEANING_SCALE
    val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
        color = SyllColors.blue100.toArgb()
        typeface = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(Typeface.DEFAULT, 600, false)
        } else {
            Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        textSize = size
        textAlign = android.graphics.Paint.Align.CENTER
    }
    val natural = paint.measureText(meaning)
    if (natural > width) paint.textSize = size * max(width / natural, 0.6f)
    val line = TextUtils.ellipsize(meaning, paint, width.toFloat(), TextUtils.TruncateAt.END).toString()
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val metrics = paint.fontMetrics
    val baseline = height / 2f - (metrics.ascent + metrics.descent) / 2f
    Canvas(bitmap).drawText(line, width / 2f, baseline, paint)
    return bitmap
}
