package com.syll.designsystem.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import app.rive.runtime.kotlin.RiveAnimationView
import app.rive.runtime.kotlin.core.Fit
import app.rive.runtime.kotlin.core.Loop
import app.rive.runtime.kotlin.core.ViewModelInstance
import android.util.Log
import com.syll.BuildConfig
import com.syll.R

/**
 * One artboard of `res/raw/syllie.riv` (the same file as iOS `Resources/Animations/syllie.riv`; keep artboard,
 * timeline and state machine names identical to iOS).
 *
 * Plays either a timeline ([animation]) or a state machine ([stateMachine]). [onReady] hands back the view for
 * imperative control (play another timeline, set a state machine input).
 */
@Composable
fun RiveArtboard(
    artboard: String,
    modifier: Modifier = Modifier,
    animation: String? = null,
    stateMachine: String? = null,
    autoplay: Boolean = true,
    fit: Fit = Fit.CONTAIN,
    loop: Loop = Loop.AUTO,
    onReady: (RiveAnimationView) -> Unit = {},
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            RiveAnimationView(context).apply {
                setRiveResource(
                    R.raw.syllie,
                    artboardName = artboard,
                    animationName = animation,
                    stateMachineName = stateMachine,
                    autoplay = autoplay,
                    fit = fit,
                    loop = loop,
                )
                if (BuildConfig.DEBUG) logArtboard(artboard)
                onReady(this)
            }
        },
    )
}

/**
 * An artboard driven by its view model (data binding), for the ones whose state machine reads it: the end-of-session
 * celebrations and `Launch`. The state machine is named after the artboard. [configure] sets the values before it
 * starts, since the entry transitions read them; [onReady] hands back the view and the instance once it is playing.
 */
@Composable
fun BoundRiveArtboard(
    artboard: String,
    modifier: Modifier = Modifier,
    fit: Fit = Fit.CONTAIN,
    configure: (ViewModelInstance) -> Unit = {},
    onReady: (RiveAnimationView, ViewModelInstance?) -> Unit = { _, _ -> },
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            RiveAnimationView(context).apply {
                setRiveResource(
                    R.raw.syllie, artboardName = artboard, stateMachineName = artboard, autoplay = false, autoBind = true, fit = fit,
                )
                val instance = controller.stateMachines.firstOrNull()?.viewModelInstance
                // Decorative: an artboard without the property plays as it is.
                instance?.let { runCatching { configure(it) }.onFailure { error -> Log.w("RiveArtboard", "$artboard: $error") } }
                play(artboard, isStateMachine = true)
                if (BuildConfig.DEBUG) logArtboard(artboard)
                onReady(this, instance)
            }
        },
    )
}

private fun RiveAnimationView.logArtboard(artboard: String) {
    runCatching {
        val board = controller.activeArtboard
        Log.d("RiveArtboard", "$artboard: timelines=${board?.animationNames} stateMachines=${board?.stateMachineNames}")
        board?.animationNames?.forEach { name ->
            val a = board.animation(name)
            Log.d("RiveArtboard", "$artboard/$name duration=${a.effectiveDurationInSeconds}s loop=${a.loop} fps=${a.fps}")
        }
        board?.stateMachineNames?.forEach { name ->
            val inputs = board.stateMachine(name).inputs.map { "${it.name}(${it::class.simpleName})" }
            Log.d("RiveArtboard", "$artboard/$name inputs=$inputs")
        }
    }
}
