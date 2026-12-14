package com.syll.features.launch

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.rive.runtime.kotlin.RiveAnimationView
import app.rive.runtime.kotlin.controllers.RiveFileController
import app.rive.runtime.kotlin.core.PlayableInstance
import app.rive.runtime.kotlin.core.ViewModelInstance
import com.syll.designsystem.components.BoundRiveArtboard
import com.syll.designsystem.components.RiveArtboard
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.motion.MotionTokens
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * iOS `SplashView`: first screen on launch, from the `Launch` artboard of `syllie.riv`. Syllie glances aside, notices the
 * learner, flies up and hovers near the top in the wind while the account still loads, then shoots off the screen. Only
 * once he is gone ([onFinished]) does `AppRoot` build the first screen. With reduced motion a still Syllie is the whole
 * splash.
 *
 * [isReady]: the account has loaded (or there is none), so Syllie may leave.
 */
@Composable
fun SplashView(isReady: Boolean, onFinished: () -> Unit) {
    val motion = LocalMotion.current
    val ready by rememberUpdatedState(isReady)
    val finish by rememberUpdatedState(onFinished)
    var player by remember { mutableStateOf<LaunchPlayer?>(null) }

    LaunchedEffect(Unit) {
        delay(millis(if (motion.reduceMotion) MotionTokens.splashHold else MotionTokens.splashIntro))
        snapshotFlow { ready }.first { it }
        player?.leave()
        finish()
    }
    Box(
        Modifier.fillMaxSize().semantics(mergeDescendants = true) { contentDescription = "Syll" },
        contentAlignment = Alignment.Center,
    ) {
        if (motion.reduceMotion) {
            RiveArtboard(
                artboard = "Syllie",
                animation = "loading_blink",
                autoplay = false,
                // `Syllie` artboard (520×430) at the scale that makes the body as wide as in `Launch`; the body isn't
                // centred in the artboard, so move it onto the screen centre.
                modifier = Modifier.size(217.dp, 179.dp).offset(x = 4.5.dp, y = (-17.6).dp),
            )
        } else {
            // The artboard at 1:1, larger than most screens, centred.
            BoundRiveArtboard("Launch", Modifier.requiredSize(440.dp, 956.dp), onReady = { view, instance -> player = LaunchPlayer(view, instance) })
        }
    }
}

/** iOS `LaunchSylliePlayer`: lets Syllie leave, and tells when he has. */
private class LaunchPlayer(private val view: RiveAnimationView, private val instance: ViewModelInstance?) {
    /**
     * Plays the exit, at once from `wait` or as soon as `intro` is over, and returns when it has ended: the only point
     * where the state machine comes to rest (`wait` loops). Never longer than `splashExitLimit`, so a missing signal
     * can't keep the learner out of the app.
     */
    suspend fun leave() {
        val settled = CompletableDeferred<Unit>()
        val listener = object : RiveFileController.Listener {
            override fun notifyPlay(animation: PlayableInstance) {}
            override fun notifyPause(animation: PlayableInstance) { settled.complete(Unit) }
            override fun notifyStop(animation: PlayableInstance) { settled.complete(Unit) }
            override fun notifyLoop(animation: PlayableInstance) {}
            override fun notifyStateChanged(stateMachineName: String, stateName: String) {}
            override fun notifyAdvance(elapsed: Float) {}
        }
        view.registerListener(listener)
        try {
            runCatching { instance?.getBooleanProperty("ready")?.value = true }
            delay(millis(MotionTokens.splashExit))
            withTimeoutOrNull(millis(MotionTokens.splashExitLimit - MotionTokens.splashExit)) { settled.await() }
        } finally {
            view.unregisterListener(listener)
        }
    }
}

private fun millis(seconds: Double): Long = (seconds * 1000).toLong()
