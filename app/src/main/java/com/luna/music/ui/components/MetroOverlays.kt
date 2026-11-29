package com.luna.music.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.metrocompose.MetroButton
import com.metrocompose.MetroRegular
import com.metrocompose.MetroSemilight
import com.metrocompose.MetroTheme

/*
 * The framework's overlays that draw in the theme's *foreground* — the context menu's sheet, and the
 * input box and suggest box by way of the framework's text box — redrawn in the theme's own colours.
 *
 * Inverting was the framework's reading of WP8, and in this app it read as a bug: a black menu over a
 * white page in the light theme, a white one over a black page in the dark theme, the loudest thing on
 * the screen every time something was held. These are the same signatures as the framework's, so
 * switching to them is a change of import and nothing else — the same move [MetroTextBox] made.
 */

private const val ScrimAlpha = 0.72f
private const val StripSpreadMillis = 170
private const val StripRetractMillis = 120
private const val MenuUnfoldMillis = 275
private const val MenuFoldMillis = 180
private val StripThickness = 3.dp
private val ItemHeight = 54.dp
private val SheetPadding = 8.dp

/** See the framework's own: the page stays faintly legible through the sheet. */
private const val MenuSheetAlpha = 0.9f

/** Pins the popup to the window's top-left, so positions can be worked out in screen space. */
private object WindowOriginPosition : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset = IntOffset.Zero
}

/**
 * WP8 context menu — hold an item, the page dims, a flat list of actions unfolds next to it.
 *
 * The framework's motion and layout unchanged (strip spreads from the touch point, then the sheet
 * unrolls out of it), but the sheet is the theme's surface grey with foreground labels: dark on a dark
 * page, light on a light one.
 */
@Composable
fun MetroContextMenu(
    expanded: Boolean,
    items: List<String>,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    disabledItems: Set<Int> = emptySet(),
    selectedItem: Int? = null,
    sheetAlpha: Float = MenuSheetAlpha,
    content: @Composable () -> Unit
) {
    val colors = MetroTheme.colors
    val density = LocalDensity.current
    val sheet = metroWell().copy(alpha = sheetAlpha)

    // Where the anchor is, kept as its coordinates rather than as a position in state. The
    // framework's version wrote the anchor's on-screen offset into a state object on every
    // placement — every frame of every visible row while a list scrolls — for a value nobody reads
    // until a menu opens. The coordinates are asked for their position at that moment instead.
    val anchor = remember { AnchorHolder() }
    var popupOnScreen by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier
            .onPlaced { anchor.coordinates = it }
            // Observes only: the row's own click and long-click still see the down event.
            .pointerInput(Unit) {
                awaitEachGesture {
                    anchor.pressX = awaitFirstDown(requireUnconsumed = false).position.x
                }
            }
    ) {
        content()
    }

    val spread = remember { Animatable(0f) }
    val unfold = remember { Animatable(0f) }

    LaunchedEffect(expanded) {
        if (expanded) {
            spread.snapTo(0f)
            unfold.snapTo(0f)
            spread.animateTo(1f, tween(StripSpreadMillis, easing = LinearOutSlowInEasing))
            unfold.animateTo(1f, tween(MenuUnfoldMillis, easing = LinearOutSlowInEasing))
        } else {
            unfold.animateTo(0f, tween(MenuFoldMillis, easing = FastOutLinearInEasing))
            spread.animateTo(0f, tween(StripRetractMillis, easing = FastOutLinearInEasing))
        }
    }

    val scrim by animateFloatAsState(
        targetValue = if (expanded) ScrimAlpha else 0f,
        animationSpec = tween(StripSpreadMillis + MenuUnfoldMillis),
        label = "scrim"
    )

    if (expanded || spread.value > 0f) {
        Popup(
            popupPositionProvider = WindowOriginPosition,
            properties = PopupProperties(focusable = true),
            onDismissRequest = onDismiss
        ) {
            BoxWithConstraints(
                Modifier.fillMaxSize().onGloballyPositioned {
                    val onScreen = it.positionOnScreen()
                    if (onScreen.isSpecified) popupOnScreen = onScreen
                }
            ) {
                val coordinates = anchor.coordinates?.takeIf { it.isAttached }
                val anchorOnScreen = coordinates?.positionOnScreen()
                    ?.takeIf { it.isSpecified } ?: Offset.Zero
                val anchorSizePx = coordinates?.size ?: IntSize.Zero
                val anchorTop = with(density) { (anchorOnScreen.y - popupOnScreen.y).toDp() }
                val anchorLeft = with(density) { (anchorOnScreen.x - popupOnScreen.x).toDp() }
                val anchorWidth = with(density) { anchorSizePx.width.toDp() }
                val anchorHeight = with(density) { anchorSizePx.height.toDp() }
                val anchorBottom = anchorTop + anchorHeight
                val sheetHeight = ItemHeight * items.size + SheetPadding * 2

                val downward = anchorBottom + sheetHeight <= maxHeight
                val sheetTop = if (downward) anchorBottom else (anchorTop - sheetHeight)
                val stripTop = if (downward) anchorBottom - StripThickness else anchorTop

                val pressX = with(density) { (anchor.pressX ?: (anchorSizePx.width / 2f)).toDp() }
                val origin = anchorLeft + pressX
                val stripLeft = origin + (anchorLeft - origin) * spread.value
                val stripRight = origin + (anchorLeft + anchorWidth - origin) * spread.value

                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = scrim))
                        .clickable(indication = null, interactionSource = null) { onDismiss() }
                )

                Box(
                    Modifier
                        .offset(x = anchorLeft, y = anchorTop)
                        .size(anchorWidth, anchorHeight)
                        .background(colors.fg.copy(alpha = 0.10f * spread.value))
                )

                if (unfold.value > 0f) {
                    Column(
                        Modifier
                            .offset(x = anchorLeft, y = sheetTop)
                            .width(IntrinsicSize.Max)
                            .graphicsLayer {
                                transformOrigin = TransformOrigin(0.5f, if (downward) 0f else 1f)
                                scaleY = unfold.value
                            }
                            .background(sheet)
                            .padding(vertical = SheetPadding)
                    ) {
                        Spacer(Modifier.width(anchorWidth).height(0.dp))
                        items.forEachIndexed { i, label ->
                            val usable = i !in disabledItems
                            Text(
                                text = label,
                                color = when {
                                    !usable -> colors.fg.copy(alpha = 0.35f)
                                    i == selectedItem -> colors.accent
                                    else -> colors.fg
                                },
                                fontFamily = MetroRegular,
                                fontSize = 22.sp,
                                maxLines = 1,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = usable) { onSelect(i) }
                                    .padding(horizontal = 20.dp, vertical = 13.dp)
                            )
                        }
                    }
                }

                Box(
                    Modifier
                        .offset(x = stripLeft, y = stripTop)
                        .size((stripRight - stripLeft).coerceAtLeast(0.dp), StripThickness)
                        .background(colors.fg)
                )
            }
        }
    }
}

/**
 * What [MetroContextMenu] knows about its anchor. Plain fields, not state: both are written far more
 * often than they are read, and only read while composing an open menu.
 */
private class AnchorHolder {
    var coordinates: LayoutCoordinates? = null
    var pressX: Float? = null
}

/**
 * The message box's text-entry sibling — naming a playlist, renaming one. The framework's, with the
 * app's [MetroTextBox] in it instead of the framework's inverted one. [onConfirm] receives the
 * trimmed text and is not called while the field is blank.
 */
@Composable
fun MetroInputBox(
    visible: Boolean,
    title: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    initial: String = "",
    placeholder: String = "",
    confirm: String = "ok",
    dismiss: String = "cancel"
) {
    var text by remember(visible, initial) { mutableStateOf(initial) }

    ModalPanel(visible = visible, onDismiss = onDismiss, title = title) {
        MetroTextBox(text, { text = it }, placeholder = placeholder)
        Spacer(Modifier.height(26.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetroButton(confirm) { if (text.isNotBlank()) onConfirm(text.trim()) }
            MetroButton(dismiss, onClick = onDismiss)
        }
    }
}

/**
 * A [MetroTextBox] that offers the values already in use, below it as you type — the framework's
 * suggest box, on the app's text box.
 */
@Composable
fun MetroSuggestBox(
    value: String,
    onValueChange: (String) -> Unit,
    suggestions: List<String>,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    maxSuggestions: Int = 6,
    autoFocus: Boolean = false
) {
    val colors = MetroTheme.colors
    val density = LocalDensity.current
    var boxWidth by remember { mutableStateOf(0) }
    var boxHeight by remember { mutableStateOf(0) }
    var picked by remember { mutableStateOf(true) }

    val matches = remember(value, suggestions, picked, maxSuggestions) {
        if (picked) {
            emptyList()
        } else {
            val query = value.trim()
            suggestions
                .filter { !it.equals(query, ignoreCase = true) }
                .filter { query.isEmpty() || it.contains(query, ignoreCase = true) }
                .sortedBy { if (it.startsWith(query, ignoreCase = true)) 0 else 1 }
                .take(maxSuggestions)
        }
    }

    Box(modifier) {
        MetroTextBox(
            value = value,
            onValueChange = {
                picked = false
                onValueChange(it)
            },
            placeholder = placeholder,
            autoFocus = autoFocus,
            modifier = Modifier.onSizeChanged {
                boxWidth = it.width
                boxHeight = it.height
            }
        )
        if (matches.isNotEmpty()) {
            Popup(
                alignment = Alignment.TopStart,
                offset = IntOffset(0, boxHeight),
                properties = PopupProperties(focusable = false)
            ) {
                Column(
                    Modifier
                        .width(with(density) { boxWidth.toDp() })
                        .background(colors.bg)
                        .border(2.dp, colors.dim)
                ) {
                    matches.forEach { suggestion ->
                        Text(
                            text = suggestion,
                            color = colors.fg,
                            fontFamily = MetroRegular,
                            fontSize = 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    picked = true
                                    onValueChange(suggestion)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }
}

/** Scrim, drop-in panel and title — the framework's modal chrome, which is private to it. */
@Composable
private fun ModalPanel(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String,
    body: @Composable ColumnScope.() -> Unit
) {
    val colors = MetroTheme.colors
    val transition = remember { MutableTransitionState(false) }
    transition.targetState = visible

    if (transition.currentState || transition.targetState) {
        Popup(properties = PopupProperties(focusable = true), onDismissRequest = onDismiss) {
            Box(Modifier.fillMaxSize()) {
                AnimatedVisibility(
                    visibleState = transition,
                    enter = fadeIn(tween(120)),
                    exit = fadeOut(tween(120))
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = ScrimAlpha))
                            .clickable(indication = null, interactionSource = null) { onDismiss() }
                    )
                }
                AnimatedVisibility(
                    visibleState = transition,
                    enter = slideInVertically(tween(200)) { -it } + fadeIn(tween(200)),
                    exit = slideOutVertically(tween(160)) { -it } + fadeOut(tween(160)),
                    modifier = Modifier.align(Alignment.TopCenter)
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(colors.bg)
                            .padding(start = 24.dp, end = 24.dp, top = 40.dp, bottom = 26.dp)
                    ) {
                        Text(
                            text = title,
                            color = colors.fg,
                            fontFamily = MetroSemilight,
                            fontSize = 28.sp,
                            modifier = Modifier.padding(bottom = 16.dp)
                        )
                        body()
                    }
                }
            }
        }
    }
}
