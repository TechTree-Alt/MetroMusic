package com.luna.music.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import com.metrocompose.MetroBarRiseMillis
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * The first appearance of the home screen after a launch: held back until it can appear **whole**, then
 * turned in all at once, the way a Windows Phone app's first page arrived.
 *
 * Without it the home screen came up in pieces. The title and the section names were there on the
 * first frame, the lists and tiles were empty until the library scan had answered, and then every tile
 * popped in at once as a block of colour that each cover replaced as it was decoded, so the screen
 * flashed several times in its first second.
 *
 * What Microsoft's Windows Phone 8 documentation asks of an app's start, and how this follows it:
 *
 *  - *"Windows Phone 8 apps load quickly, so a Windows Phone 8 app usually doesn't need a splash
 *    screen"* (How to create a splash screen for Windows Phone). So there is no splash screen: the page
 *    is composed and loads behind the app's own backdrop, and nothing else is shown in its place.
 *  - The splash screen is for *"apps that take more than a couple of seconds to load"* (same page). So
 *    the wait is capped at [RevealDeadlineMillis], two seconds. A library that takes longer than that
 *    to scan does not keep the screen empty.
 *  - *"You should use a progress indicator when performing a time-consuming operation"* (App performance
 *    considerations for Windows Phone). Past the cap, the home screen comes in anyway and shows the
 *    phone's progress dots while the scan finishes (see CollectionScreen).
 *  - A page's entrance is the Toolkit's TurnstileTransition, ForwardIn, with the numbers in Turnstile.kt:
 *    −80° → 0° about the page's left edge, over 350ms, with ExponentialEase (exponent 6) easing out, the
 *    camera 2.2 screen widths back. A Toolkit app played it when the frame navigated to its first page,
 *    which is what a launch is. The application bar is part of the page and turns in with it, as
 *    every page's bar does; the now-playing strip under it rises into place with the strip's own rise
 *    (MetroBarRiseMillis).
 *
 * "Whole" means the library is loaded and every cover the first screen is showing has been decoded (or
 * found not to exist); covers report themselves through [HoldLaunchWhile], from the one place every
 * cover is loaded ([rememberAlbumArtState]) — and the last queue is back on the strip, with the strip
 * finished growing, so that no layout is moving while the page turns (see the shell).
 *
 * **Smoothness is the point, so nothing here recomposes anything.** The first version read "open" in
 * composition: releasing the hold recomposed the shell, the home page and every tile on it in the very
 * frame the turn began, and the turn's clock had already started, so its fast first stretch — the
 * exponential ease covers a quarter of the swing in its first 16ms — was spent in that one long frame
 * and the page arrived in a lurch. Now every value here is read only in drawing (`graphicsLayer`) or in
 * effects, and the clock starts only after the page has been drawn once at the start of its turn.
 */
@Stable
class LaunchReveal(revealed: Boolean) {
    /** Whether the hold is over. Read it in an effect or in drawing, not in composition. */
    var open by mutableStateOf(revealed)
        internal set

    /** Whether the page is drawn at all: false while held, true from the first frame of the turn. */
    internal var shown by mutableStateOf(revealed)

    /** The page's turn, 0 (edge on, −80°) to 1 (flat). */
    internal val turn = Animatable(if (revealed) 1f else 0f)

    /** The now-playing strip rising into place, 0 (below the bottom edge) to 1. */
    val bars = Animatable(if (revealed) 1f else 0f)

    /** How many things on the composed (still hidden) screen are still loading. */
    internal var waiting by mutableIntStateOf(0)

    /**
     * Ends the hold and plays the entrance. The page is first drawn edge on — where the turn starts —
     * and left there for [PrepareFrames] frames, which is where the cost of a page's first drawing goes
     * (recording it, and handing its covers to the GPU) rather than into the turn's first frames.
     */
    suspend fun play() {
        open = true
        shown = true
        repeat(PrepareFrames) { withFrameNanos { } }
        coroutineScope {
            launch { turn.animateTo(1f, tween(TurnInMillis, easing = TurnEaseOut)) }
            launch { bars.animateTo(1f, tween(MetroBarRiseMillis)) }
        }
    }

    companion object {
        /** Kept across a rotation, so turning the phone does not play the entrance again. */
        val Saver: Saver<LaunchReveal, Boolean> = Saver(save = { it.open }, restore = ::LaunchReveal)
    }
}

val LocalLaunchReveal = staticCompositionLocalOf<LaunchReveal?> { null }

/**
 * Keeps the launch reveal waiting while [busy], if it has not happened yet. Costs nothing once the home
 * screen has appeared: a cover decoded later simply appears.
 */
@Composable
fun HoldLaunchWhile(busy: Boolean) {
    val reveal = LocalLaunchReveal.current ?: return
    if (!busy) return
    DisposableEffect(reveal) {
        // Not observed: a cover must not recompose because the hold ended.
        val counted = !Snapshot.withoutReadObservation { reveal.open }
        if (counted) reveal.waiting++
        onDispose { if (counted) reveal.waiting-- }
    }
}

/** Holds the content invisible until [reveal] plays, then turns it in like a page arriving forward. */
fun Modifier.launchTurnstile(reveal: LaunchReveal?): Modifier {
    if (reveal == null) return this
    return graphicsLayer {
        if (!reveal.shown) {
            alpha = 0f
        } else {
            val t = reveal.turn.value
            if (t < 1f) {
                transformOrigin = TransformOrigin(0f, 0.5f)
                cameraDistance = CameraWidths * size.width / CameraUnit
                rotationY = ForwardInDegrees * (1f - t)
            }
        }
    }
}

/**
 * The most the home screen waits to appear whole before it comes in regardless: the "couple of
 * seconds" after which the Windows Phone 8 documentation says an app should be showing something.
 */
const val RevealDeadlineMillis = 2_000L

/** Frames the page is drawn at the start of its turn before the turn's clock starts; see [play]. */
private const val PrepareFrames = 2
