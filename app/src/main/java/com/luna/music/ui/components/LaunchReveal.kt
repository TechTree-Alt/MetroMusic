package com.luna.music.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer

/**
 * The first appearance of the home screen after a launch: held back until it can appear **whole**, then
 * turned in all at once, the way a Windows Phone app's first page arrived.
 *
 * Without it the home screen came up in pieces. The title and the section names are there on the first
 * frame, the lists and tiles are empty until the library scan has answered, and then every tile pops in
 * at once as a block of colour that each cover replaces as it is decoded, so the screen flashed several
 * times in its first second.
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
 *    which is what a launch is. Nothing more is added: the app bar and the strip take their own places
 *    as the page turns in, as the phone's application bar did.
 *
 * "Whole" means the library is loaded and every cover the first screen is showing has been decoded (or
 * found not to exist); covers report themselves through [HoldLaunchWhile], from the one place every
 * cover is loaded ([rememberAlbumArtState]).
 */
@Stable
class LaunchReveal(open: Boolean) {
    /** Whether the home screen may be seen. It never goes back to false. */
    var open by mutableStateOf(open)
        internal set

    /** How many things on the composed (still hidden) screen are still loading. */
    internal var waiting by mutableIntStateOf(0)
}

val LocalLaunchReveal = staticCompositionLocalOf<LaunchReveal?> { null }

/**
 * Keeps the launch reveal waiting while [busy], if it has not happened yet. Costs nothing once the home
 * screen has appeared: a cover decoded later simply appears.
 */
@Composable
fun HoldLaunchWhile(busy: Boolean) {
    val reveal = LocalLaunchReveal.current ?: return
    if (busy && !reveal.open) {
        DisposableEffect(reveal) {
            reveal.waiting++
            onDispose { reveal.waiting-- }
        }
    }
}

/** Holds the content invisible until [reveal] opens, then turns it in like a page arriving forward. */
@Composable
fun Modifier.launchTurnstile(reveal: LaunchReveal?): Modifier {
    if (reveal == null) return this
    // Already turned in when the page is composed after the reveal (coming back to the home screen,
    // a new activity over a process that had already shown it): nothing to play.
    val turn = remember { Animatable(if (reveal.open) 1f else 0f) }
    val open = reveal.open
    LaunchedEffect(open) {
        if (open && turn.value < 1f) turn.animateTo(1f, tween(TurnInMillis, easing = TurnEaseOut))
    }
    return graphicsLayer {
        if (!open) {
            alpha = 0f
        } else {
            transformOrigin = TransformOrigin(0f, 0.5f)
            cameraDistance = CameraWidths * size.width / CameraUnit
            rotationY = ForwardInDegrees * (1f - turn.value)
        }
    }
}

/**
 * The most the home screen waits to appear whole before it comes in regardless: the "couple of
 * seconds" after which the Windows Phone 8 documentation says an app should be showing something.
 */
const val RevealDeadlineMillis = 2_000L
