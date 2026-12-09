package com.example.workoutlog_androidstudio

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * The glass tab dock ("C" in the Dec 2026 tab bar mockups): a full-width bar
 * along the bottom edge that blurs whatever tab content scrolls under it, so
 * it reads as its own layer instead of blending into the cards (the old pill
 * was AppSurface, the same colour as every card).
 *
 * How the blur works, without a library: the tab content is drawn into a
 * GraphicsLayer ([Modifier.backdropSource]); the dock draws that same layer
 * again, shifted so only the strip under the dock shows, through a second
 * layer that has a BlurEffect on it. Both are RenderNodes, so when the
 * content scrolls the dock's copy updates with it, without recomposing.
 *
 * BlurEffect needs Android 12 (API 31). Older phones (minSdk is 24) get a
 * near-solid dark bar with the same hairline edge instead.
 */

/** Where the tab content is recorded, for the dock to blur. */
@Stable
class BackdropState internal constructor(internal val layer: GraphicsLayer) {
    /** The content's top-left in window coordinates. */
    internal var sourceOffset by mutableStateOf(Offset.Zero)
}

@Composable
fun rememberBackdropState(): BackdropState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { BackdropState(layer) }
}

/** Draws this content as usual, and also keeps it in [state] for the dock to blur. */
fun Modifier.backdropSource(state: BackdropState): Modifier = this
    .onGloballyPositioned { state.sourceOffset = it.positionInWindow() }
    .drawWithContent {
        state.layer.record { this@drawWithContent.drawContent() }
        drawLayer(state.layer)
    }

internal val BlurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** Over the blur: dark enough that icons and labels always read. */
private val GlassTint = Color(0xFF0B0B0D).copy(alpha = 0.62f)

/** No blur (Android 11 and older): close to solid, a touch lighter than the
 *  page ground so it still separates from the cards with the hairline. */
private val FallbackFill = Color(0xFF141417).copy(alpha = 0.97f)

private val Hairline = Color.White.copy(alpha = 0.10f)
private val InactiveTint = Color(0xFF9A9AA0)

/**
 * Paints frosted glass behind this node: [backdrop]'s content, shifted so
 * only the part under this node shows, blurred (Android 12+) and tinted,
 * with a hairline along one edge. Shared by the tab dock and the sticky
 * screen headers ([GlassHeaderScaffold]) so both are the same glass.
 *
 * [opacity] is read while drawing, so animating it (the headers fade their
 * glass in once content scrolls under them) only redraws, never recomposes.
 */
@Composable
internal fun Modifier.glass(
    backdrop: BackdropState,
    hairlineAtTop: Boolean,
    opacity: () -> Float = { 1f }
): Modifier {
    val blurLayer = rememberGraphicsLayer()
    var ownOffset by remember { mutableStateOf(Offset.Zero) }
    return this
        .onGloballyPositioned { ownOffset = it.positionInWindow() }
        .drawBehind {
            val a = opacity().coerceIn(0f, 1f)
            if (a <= 0f) return@drawBehind
            if (BlurSupported) {
                val radius = 24.dp.toPx()
                blurLayer.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                // A little extra saturation keeps colours behind the
                // glass (the orange heatmap, the white button) lively.
                blurLayer.colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.6f) })
                val shift = ownOffset - backdrop.sourceOffset
                blurLayer.record {
                    translate(-shift.x, -shift.y) { drawLayer(backdrop.layer) }
                }
                // A blur spreads past the layer's edges by its radius, which
                // showed as a smeared band beside the glass. Clip it to the bar.
                blurLayer.clip = true
                blurLayer.alpha = a
                clipRect(0f, 0f, size.width, size.height) { drawLayer(blurLayer) }
                drawRect(GlassTint.copy(alpha = GlassTint.alpha * a))
            } else {
                drawRect(FallbackFill.copy(alpha = FallbackFill.alpha * a))
            }
            val y = if (hairlineAtTop) 0f else size.height
            drawLine(Hairline.copy(alpha = Hairline.alpha * a), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
}

private const val TAB_COUNT = 4
private val ItemHeight = 64.dp
private val IndicatorWidth = 28.dp

@Composable
internal fun GlassDockTabBar(
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    backdrop: BackdropState,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .glass(backdrop, hairlineAtTop = true)
            // Taps on the glass between the buttons must not reach the cards under it.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            }
            .navigationBarsPadding()
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val slot = maxWidth / TAB_COUNT
            val indicatorX by animateDpAsState(
                targetValue = slot * selectedIndex + (slot - IndicatorWidth) / 2,
                animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
                label = "dockIndicatorX"
            )
            // The glowing accent line that glides along the top edge.
            Box(
                modifier = Modifier
                    .offset(x = indicatorX)
                    .width(IndicatorWidth)
                    .height(3.dp)
                    .shadow(
                        elevation = 6.dp,
                        shape = RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp),
                        ambientColor = AppAccent,
                        spotColor = AppAccent
                    )
                    .background(AppAccent, RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp))
            )
            Row(modifier = Modifier.fillMaxWidth().height(ItemHeight)) {
                DockTabs.forEachIndexed { index, (label, icon) ->
                    DockItem(
                        label = label,
                        icon = icon,
                        selected = index == selectedIndex,
                        onClick = { onSelectIndex(index) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/** Same order as MainTab: Home, Workouts, Progress, Profile. */
private val DockTabs: List<Pair<String, ImageVector>> = listOf(
    "Home" to Icons.Filled.Home,
    "Workouts" to Icons.Filled.FitnessCenter,
    "Progress" to Icons.Filled.Insights,
    "Profile" to Icons.Filled.Person
)

@Composable
private fun DockItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint by animateColorAsState(
        targetValue = if (selected) AppAccent else InactiveTint,
        animationSpec = tween(durationMillis = 300),
        label = "dockTint"
    )
    Column(
        modifier = modifier
            .height(ItemHeight)
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.Tab,
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            color = tint,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, letterSpacing = 0.3.sp, fontWeight = FontWeight.Bold),
            maxLines = 1
        )
    }
}
