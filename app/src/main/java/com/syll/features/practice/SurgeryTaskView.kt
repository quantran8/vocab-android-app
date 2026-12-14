package com.syll.features.practice

import kotlin.random.Random
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import com.syll.designsystem.components.EnglishReadingOrder
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.motion.Curves
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.key
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syll.R
import com.syll.app.LocalPracticeSessionStore
import com.syll.designsystem.components.Eyebrow
import com.syll.designsystem.components.cardSurface
import com.syll.designsystem.components.pressScaleClickable
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.tokens.Borders
import com.syll.designsystem.tokens.Radii
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.practice.PracticeAnswer
import com.syll.domain.practice.TaskAttempt
import com.syll.domain.practice.TaskBody

private val LETTER_WIDTH = LetterBoxMetrics.width
private val LETTER_GAP = LetterBoxMetrics.gap

/**
 * iOS `SurgeryTaskView`: select a slot, then tap its replacement on the letter keyboard; Remove deletes the
 * grapheme. Fixes stay put while other slots are selected; picking the original letter again undoes a fix.
 * The key's letter flies up into the slot and the old one is thrown away.
 */
@Composable
fun SurgeryTaskView(attempt: TaskAttempt) {
    val store = LocalPracticeSessionStore.current
    val motion = LocalMotion.current
    val density = LocalDensity.current
    /** The app's direction, for the interface text inside the left-to-right board. */
    val appDirection = LocalLayoutDirection.current
    val body = attempt.task.body as? TaskBody.Surgery ?: return
    val letters = remember(body.word) { PracticeAnswer.graphemes(body.word) }
    var selectedIndex by remember(attempt.task.id) { mutableStateOf<Int?>(null) }
    // Grapheme index → its fix; "" when the letter is deleted.
    val fixes = remember(attempt.task.id) { mutableStateMapOf<Int, String>() }
    // The keyboard closes once a key is picked and reopens when the selected slot is tapped again.
    var isKeyboardOpen by remember { mutableStateOf(true) }
    /** The slot a letter is flying into; it is a gray stand-in until the letter lands. */
    var landingIndex by remember { mutableStateOf<Int?>(null) }
    var isSwapping by remember { mutableStateOf(false) }
    val frames = remember { TileFrames<LetterFrameId>() }
    val flyers = remember { mutableStateListOf<LetterFlyer>() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(attempt.status) {
        // On "Try again" the fixes stay, so the learner only changes what was wrong.
        if (attempt.status == TaskAttempt.Status.ANSWERING) {
            selectedIndex = null
            isKeyboardOpen = true
        }
    }

    fun select(index: Int) {
        if (isSwapping) return
        store.answerPicked()
        if (selectedIndex == index) {
            if (isKeyboardOpen) selectedIndex = null else isKeyboardOpen = true
        } else {
            selectedIndex = index
            isKeyboardOpen = true
        }
    }

    /**
     * Throws the slot's current letter away, then flies the tapped key's letter into the slot. [letter] is "" for
     * the delete key: the slot is left empty.
     */
    fun pick(letter: String) {
        val index = selectedIndex ?: return
        if (isSwapping) return
        val original = letters.getOrNull(index) ?: return
        store.answerPicked()
        val outgoing = fixes[index] ?: original
        val apply = {
            // Picking the original letter back undoes the fix.
            if (letter.isNotEmpty() && PracticeAnswer.normalize(letter) == PracticeAnswer.normalize(original)) fixes.remove(index) else fixes[index] = letter
            isKeyboardOpen = false
        }
        val box = frames[LetterFrameId.Letter(index)]
        if (letter == outgoing || motion.reduceMotion || box == null) {
            apply()
            return
        }
        isSwapping = true
        if (outgoing.isNotEmpty()) {
            val thrown = LetterFlyer.thrown(outgoing, box, density)
            flyers += thrown
            scope.launch {
                delay(LetterFlyer.THROW_DURATION_MS)
                flyers.remove(thrown)
            }
        }
        val key = frames[LetterFrameId.Key(letter)]
        if (letter.isEmpty() || key == null) {
            apply()
            scope.launch {
                delay(DELETE_SETTLE_MS)
                isSwapping = false
            }
            return
        }
        landingIndex = index
        // The key's frame is already captured, so the keyboard can leave while the letter flies.
        apply()
        val incoming = LetterFlyer.incoming(letter, key, box, density)
        scope.launch {
            delay(LetterFlyer.INCOMING_DELAY_MS)
            flyers += incoming
            delay(LetterFlyer.INCOMING_FLIGHT_MS)
            landingIndex = null
            flyers.remove(incoming)
            isSwapping = false
        }
    }

    val enabled = attempt.status == TaskAttempt.Status.ANSWERING && !attempt.isFinished && !isSwapping
    TaskScaffold(
        attempt,
        content = {
            EnglishReadingOrder {
                Box(Modifier.fillMaxWidth().onGloballyPositioned { frames.container = it }) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
                    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = Spacing.m)) {
                        // 38 dp at most; a long word narrows the boxes to fit one line.
                        val width = minOf(LETTER_WIDTH, (maxWidth - LETTER_GAP * (letters.size - 1)) / letters.size)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(LETTER_GAP, Alignment.CenterHorizontally)) {
                            letters.forEachIndexed { index, letter ->
                                SurgeryLetter(
                                    letter = letter,
                                    fix = fixes[index],
                                    isSelected = selectedIndex == index,
                                    label = stringResource(R.string.letter_x_of_x_x, index + 1, letters.size, fixes[index] ?: letter),
                                    deleted = stringResource(R.string.deleted),
                                    enabled = enabled,
                                    onClick = { select(index) },
                                    isLanding = landingIndex == index,
                                    modifier = Modifier.width(width).onGloballyPositioned { frames.place(LetterFrameId.Letter(index), it) },
                                )
                            }
                        }
                    }
                    // The keyboard comes and goes with the `snap` spring, from the bottom edge.
                    AnimatedVisibility(
                        visible = selectedIndex != null && isKeyboardOpen && !attempt.isFinished,
                        enter = if (motion.reduceMotion) {
                            fadeIn(motion.animation(MotionTokens.snap))
                        } else {
                            expandVertically(MotionTokens.snap.spec(), expandFrom = Alignment.Top) +
                                slideInVertically(MotionTokens.snap.spec()) { it } + fadeIn(MotionTokens.snap.spec())
                        },
                        exit = if (motion.reduceMotion) {
                            fadeOut(motion.animation(MotionTokens.snap))
                        } else {
                            shrinkVertically(MotionTokens.snap.spec(), shrinkTowards = Alignment.Top) +
                                slideOutVertically(MotionTokens.snap.spec()) { it } + fadeOut(MotionTokens.snap.spec())
                        },
                    ) {
                        Column(
                            Modifier.cardSurface().padding(horizontal = Spacing.xs, vertical = Spacing.s),
                            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                        ) {
                            CompositionLocalProvider(LocalLayoutDirection provides appDirection) {
                                    Eyebrow(stringResource(R.string.replace_with), Modifier.fillMaxWidth().padding(horizontal = Spacing.xxs))
                                }
                            LetterKeyboard(
                                enabled = enabled,
                                onLetter = ::pick,
                                onDelete = { pick("") },
                                onKeyPlaced = { letter, layout -> frames.place(LetterFrameId.Key(letter), layout) },
                            )
                        }
                    }
                }
                // The flying letters, above the boxes and the keyboard.
                Box(Modifier.matchParentSize()) {
                    flyers.forEach { flyer -> key(flyer.id) { FlyingLetter(flyer) } }
                }
                }
            }
        },
        action = {
            TaskActionBar(
                attempt,
                checkTitle = stringResource(R.string.check_fix),
                canCheck = fixes.isNotEmpty() && !isSwapping,
                onCheck = {
                    selectedIndex = null
                    store.submitRepair(fixes.toMap())
                },
            )
        },
    )
}

/** A slot of the word: the shared [LetterBox], tinted once fixed, a grey stand-in once deleted or while a letter lands. */
@Composable
private fun SurgeryLetter(
    letter: String,
    fix: String?,
    isSelected: Boolean,
    label: String,
    deleted: String,
    enabled: Boolean,
    onClick: () -> Unit,
    isLanding: Boolean,
    modifier: Modifier = Modifier,
) {
    LetterBox(
        text = fix ?: letter,
        tone = if (isSelected || fix != null) LetterTone.TINTED else LetterTone.PLAIN,
        isSelected = isSelected,
        isPlaceholder = fix == "" || isLanding,
        modifier = modifier
            .pressScaleClickable(enabled = enabled, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                selected = isSelected
                if (fix == "") stateDescription = deleted
            },
    )
}

private val KEYBOARD_ROWS = listOf(
    listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
    listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
    listOf("z", "x", "c", "v", "b", "n", "m"),
)

/** iOS `LetterKeyboard`: a QWERTY letter pad for the fix; the last row ends with a key that removes the letter. */
@Composable
internal fun LetterKeyboard(
    enabled: Boolean,
    onLetter: (String) -> Unit,
    onDelete: () -> Unit,
    onKeyPlaced: (String, LayoutCoordinates) -> Unit,
) {
    val removeLabel = stringResource(R.string.delete_letter)
    BoxWithConstraints(Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.6f)) {
        val gap = Spacing.xxs
        val keyWidth = (maxWidth - gap * 9) / 10
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            KEYBOARD_ROWS.forEachIndexed { rowIndex, row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally)) {
                    row.forEach { letter ->
                        Key(keyWidth, SyllColors.neutralSurface, enabled, { onLetter(letter) }, letter, Modifier.onGloballyPositioned { onKeyPlaced(letter, it) }) {
                            Text(letter, style = Typography.tileLarge, color = SyllColors.ink)
                        }
                    }
                    if (rowIndex == KEYBOARD_ROWS.lastIndex) {
                        // Two keys wide.
                        Key(keyWidth * 2 + gap, SyllColors.stroke, enabled, onDelete, removeLabel) {
                            Text(
                                stringResource(R.string.remove),
                                style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold),
                                color = SyllColors.ink,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Key(
    width: androidx.compose.ui.unit.Dp,
    fill: androidx.compose.ui.graphics.Color,
    enabled: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .size(width, 46.dp)
            .pressScaleClickable(enabled = enabled, onClick = onClick)
            .background(fill, RoundedCornerShape(8.dp))
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}

private const val DELETE_SETTLE_MS = 300L
