package com.example.workoutlog_androidstudio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Sticky glass screen headers (Dec 2026): every screen's top bar stays put
 * while its content scrolls underneath, in the same glass as the tab dock
 * ([Modifier.glass] in GlassTabBar.kt: real blur on Android 12+, a
 * near-solid bar on older phones).
 *
 * At the top of a screen the bar is clear, so it looks as it always did.
 * Once content slides under it the glass and its hairline fade in. Screens
 * with a big title in their content pass [compactTitle]: when the big
 * title has scrolled away a small copy fades into the middle of the bar.
 */

private enum class HeaderSlot { Header, Content }

/**
 * A screen with a glass header pinned over its scrolling content.
 *
 * [content] gets the header's full height (status bar included) as
 * `topPadding`: put it in the list's contentPadding (or the scrolling
 * Column's inner padding) so the first item starts below the bar at rest
 * and scrolls under it from there.
 *
 * [header] holds the screen's own existing top row (back chevron, title,
 * buttons), laid out in a Box below the status bar.
 */
@Composable
fun GlassHeaderScaffold(
    scrolled: Boolean,
    modifier: Modifier = Modifier,
    compactTitle: String? = null,
    showCompactTitle: Boolean = false,
    header: @Composable BoxScope.() -> Unit,
    content: @Composable (topPadding: Dp) -> Unit
) {
    val backdrop = rememberBackdropState()
    val glassOpacity by animateFloatAsState(
        targetValue = if (scrolled) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "headerGlass"
    )

    SubcomposeLayout(modifier = modifier.fillMaxSize()) { constraints ->
        val headerPlaceables = subcompose(HeaderSlot.Header) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .glass(backdrop, hairlineAtTop = false, opacity = { glassOpacity })
                    // Taps on the glass between the buttons must not reach the content under it.
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) awaitPointerEvent().changes.forEach { it.consume() }
                        }
                    }
                    .statusBarsPadding()
                    .heightIn(min = 48.dp)
            ) {
                header()
                if (compactTitle != null) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .padding(horizontal = 96.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedVisibility(
                            visible = showCompactTitle,
                            enter = fadeIn(tween(200)) + slideInVertically(tween(240)) { it / 2 },
                            exit = fadeOut(tween(150)) + slideOutVertically(tween(180)) { it / 2 }
                        ) {
                            Text(
                                text = compactTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = AppTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }.map { it.measure(constraints.copy(minHeight = 0)) }
        val headerHeight = headerPlaceables.maxOfOrNull { it.height } ?: 0
        val topPadding = headerHeight.toDp()

        val contentPlaceables = subcompose(HeaderSlot.Content) {
            // Opaque, so the screen covers whatever is behind it and the
            // blurred copy has no see-through gaps.
            Box(modifier = Modifier.fillMaxSize().backdropSource(backdrop).background(AppBackground)) {
                content(topPadding)
            }
        }.map { it.measure(constraints) }

        layout(constraints.maxWidth, constraints.maxHeight) {
            contentPlaceables.forEach { it.place(0, 0) }
            // Over the content, for drawing and for taps.
            headerPlaceables.forEach { it.place(0, 0, zIndex = 1f) }
        }
    }
}

/** True once [state] has scrolled more than [past] from the very top. Only
 *  flips when crossing the line, so the screen doesn't recompose per frame. */
@Composable
fun rememberScrolledPast(state: LazyListState, past: Dp = 0.dp): Boolean {
    val px = with(LocalDensity.current) { past.toPx() }
    val scrolled by remember(state, px) {
        derivedStateOf { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > px }
    }
    return scrolled
}

/** As above, for a Column using verticalScroll. */
@Composable
fun rememberScrolledPast(state: ScrollState, past: Dp = 0.dp): Boolean {
    val px = with(LocalDensity.current) { past.toPx() }
    val scrolled by remember(state, px) { derivedStateOf { state.value > px } }
    return scrolled
}

/** How far a big content title (headlineMedium plus its gap) scrolls
 *  before its small copy shows in the bar. */
val BigTitleScrollAway = 40.dp
