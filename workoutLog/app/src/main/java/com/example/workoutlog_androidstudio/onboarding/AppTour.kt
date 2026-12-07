package com.example.workoutlog_androidstudio.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.workoutlog_androidstudio.AppAccent
import com.example.workoutlog_androidstudio.AppBackground
import com.example.workoutlog_androidstudio.AppBorder
import com.example.workoutlog_androidstudio.AppOnAccent
import com.example.workoutlog_androidstudio.AppSuccess
import com.example.workoutlog_androidstudio.AppSurface
import com.example.workoutlog_androidstudio.AppSurfaceVariant
import com.example.workoutlog_androidstudio.AppTextMuted
import com.example.workoutlog_androidstudio.AppTextPrimary
import com.example.workoutlog_androidstudio.AppTextSecondary
import com.example.workoutlog_androidstudio.BodyFigure
import com.example.workoutlog_androidstudio.BodyRegion
import com.example.workoutlog_androidstudio.BodyView
import com.example.workoutlog_androidstudio.Units
import kotlin.math.roundToInt

/*
 * The guided tour (see the "TrainLog guided tour" mockup): instead of a
 * to-do list, a new person follows one sample workout through every screen
 * it touches. Each step shows a copy of the real screen filled with a sample
 * week, dims everything but one part, and explains it on a card underneath.
 * Tapping the lit-up part or Next moves on; Skip tour is always there.
 *
 * The screens here are drawings with made-up numbers, like the welcome
 * cards: nothing in the tour reads or writes the account's real data, so
 * there is nothing to clear when it ends.
 *
 * Offered once per account from Home (TourOfferSheet), and replayable from
 * Profile -> Replay the tour. State lives in GuideStore.
 */

private enum class Chapter(val label: String) {
    HOME("Home"), LOGGING("Logging"), REVIEW("Review"), PROGRESS("Progress"), PLAN("Plan")
}

/** The part of a screen a step lights up. [tab] is the tab bar's selection
 *  on that screen (null: a full-screen page with no tab bar). */
private enum class Spot(val tab: String?) {
    WEEK("Home"), UP_NEXT("Home"),
    SETS(null), NEW_BEST(null), MINI_BAR("Home"), END_POPUP(null),
    BODY_MAP("Home"), ROUTINES("Workouts"),
    THIS_WEEK("Progress"), RECOVERY("Progress"), STUCK_LIFT("Progress"), CHART(null),
    PLAN_ROWS("Profile")
}

private class TourStep(
    val chapter: Chapter,
    val spot: Spot,
    val title: String,
    val body: String,
    val hint: String? = null
)

private val STEPS = listOf(
    TourStep(Chapter.HOME, Spot.WEEK, "Your week at a glance",
        "The bar fills toward your weekly target. Each square below is a day, brighter for a fuller workout.",
        "Tap Calendar to see any day, or add one you forgot to log."),
    TourStep(Chapter.HOME, Spot.UP_NEXT, "Up next picks today's workout",
        "It follows your split and skips muscles that are still recovering. Chest and shoulders are rested, so today is Push day.",
        "Tap Start to log it."),
    TourStep(Chapter.LOGGING, Spot.SETS, "Grey numbers are last time",
        "Type over them as you go. Every set saves on the phone first, so a gym with no signal loses nothing."),
    TourStep(Chapter.LOGGING, Spot.NEW_BEST, "It tells you when you beat your best",
        "67.5 for 8 beats 70 for 6 on estimated max, so it counts as a new best.",
        "Tip: hold any set to make it a drop set."),
    TourStep(Chapter.LOGGING, Spot.MINI_BAR, "Check something mid-workout",
        "Swipe the workout down and it keeps timing here and in your notifications. Tap it to jump straight back."),
    TourStep(Chapter.LOGGING, Spot.END_POPUP, "Finish, even if you forgot to",
        "Left the gym without ending it? Tell it when you actually finished, and the time and stats come out right."),
    TourStep(Chapter.REVIEW, Spot.BODY_MAP, "See exactly what it hit",
        "Every workout lights up the muscles it trained, down to the side delts. Save it as a template to start it in one tap next time."),
    TourStep(Chapter.REVIEW, Spot.ROUTINES, "Your routines live here",
        "Build one from scratch, or from any workout you've logged. Filter by type and start any of them in one tap."),
    TourStep(Chapter.PROGRESS, Spot.THIS_WEEK, "How this week compares",
        "Sets for each muscle this week against a usual week for you. Legs are well behind, so Up next will push them up the list."),
    TourStep(Chapter.PROGRESS, Spot.RECOVERY, "Tap any muscle",
        "See how recovered it is, when it's optimal to train again, and only the exercises that work it. Tap again for the whole group."),
    TourStep(Chapter.PROGRESS, Spot.STUCK_LIFT, "Spot a lift that's stuck",
        "Your records sit on top, every lift below. One that hasn't set a new best in a while gets flagged so you can change something."),
    TourStep(Chapter.PROGRESS, Spot.CHART, "Every lift has its own story",
        "Tap any lift for its history. Switch between a week and a year; your records, form cues and the muscles it works sit underneath."),
    TourStep(Chapter.PLAN, Spot.PLAN_ROWS, "Tell it how you train",
        "Set your split and gym time and Up next follows them, with a reminder before you go. Log weigh-ins for a 7-day trend, and set the targets shown across the app.")
)

private val DIM = Color(0xFF050507)
private val HEAT = listOf(AppSurfaceVariant, Color(0xFF5A2A1B), Color(0xFF9A3F22), Color(0xFFD1552D), AppAccent)
private val SOFT_ACCENT_BG = Color(0xFF2A1A14)
private val SOFT_ACCENT_TEXT = Color(0xFFFFB59C)

/** "67.5 kg" or "148.8 lb", whichever the person uses. */
private fun w(kg: Double) = Units.weightWithUnit(kg)

// ---------------------------------------------------------------------------
// The offer (Home, once per account)
// ---------------------------------------------------------------------------

@Composable
fun TourOfferSheet(onStart: () -> Unit, onDecline: () -> Unit) {
    BackHandler(onBack = onDecline)
    BottomPanel {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chapter.values().forEach { c ->
                Box(
                    modifier = Modifier.weight(1f).height(52.dp).background(AppSurfaceVariant, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(c.label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (c == Chapter.LOGGING) AppAccent else AppTextSecondary, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Want a 2-minute tour?", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = AppTextPrimary)
        Spacer(Modifier.height(8.dp))
        Text(
            "We'll show you around with a sample week: logging a workout, then everywhere it shows up. Nothing is added to your account.",
            fontSize = 15.sp, lineHeight = 22.sp, color = AppTextSecondary
        )
        Spacer(Modifier.height(20.dp))
        WideButton("Show me around", primary = true, onClick = onStart)
        Spacer(Modifier.height(4.dp))
        WideButton("I'll explore on my own", primary = false, onClick = onDecline)
    }
}

// ---------------------------------------------------------------------------
// The tour
// ---------------------------------------------------------------------------

/**
 * Full screen, over the app. [onClose] runs from Skip tour (finished =
 * false) or from the last card (finished = true), with startWorkout = true
 * when they picked "Start my first workout".
 */
@Composable
fun AppTour(onClose: (finished: Boolean, startWorkout: Boolean) -> Unit) {
    var index by rememberSaveable { mutableStateOf(0) }
    val targets = remember { mutableStateMapOf<Spot, Rect>() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val atEnd = index >= STEPS.size
    val next = { index = (index + 1).coerceAtMost(STEPS.size) }
    BackHandler { if (index > 0) index -= 1 else onClose(false, false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
            .onGloballyPositioned { origin = it.boundsInWindow().topLeft }
    ) {
        if (atEnd) {
            TourDoneSheet(
                onStartWorkout = { onClose(true, true) },
                onLookAround = { onClose(true, false) }
            )
            return@Box
        }
        val step = STEPS[index]
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                TourScreen(step.spot) { spot ->
                    if (spot == step.spot) Modifier.onGloballyPositioned { targets[spot] = it.boundsInWindow() }
                    else Modifier
                }
            }
            step.spot.tab?.let { DemoTabBar(it) }
        }
        val hole = targets[step.spot]?.translate(-origin)
        Spotlight(hole = hole, onTapHole = next)
        CoachCard(
            step = step,
            number = index + 1,
            hole = hole,
            onBack = if (index > 0) ({ index -= 1 }) else null,
            onNext = next,
            onSkip = { onClose(false, false) }
        )
    }
}

/** Dims everything but [hole], with a soft pulsing ring round it. A tap on
 *  the lit-up part moves the tour on; taps anywhere else do nothing. */
@Composable
private fun Spotlight(hole: Rect?, onTapHole: () -> Unit) {
    val density = LocalDensity.current
    val pulse by rememberInfiniteTransition(label = "tourPulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart),
        label = "tourPulseValue"
    )
    val pad = with(density) { 6.dp.toPx() }
    val padded = hole?.let { Rect(it.left - pad, it.top - pad, it.right + pad, it.bottom + pad) }
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(padded) {
                detectTapGestures { pos -> if (padded?.contains(pos) == true) onTapHole() }
            }
    ) {
        val radius = CornerRadius(18.dp.toPx())
        val path = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(Offset.Zero, size))
            if (padded != null) addRoundRect(RoundRect(padded, radius))
        }
        drawPath(path, DIM.copy(alpha = 0.72f))
        if (padded != null) {
            drawRoundRect(
                color = AppAccent,
                topLeft = padded.topLeft,
                size = Size(padded.width, padded.height),
                cornerRadius = radius,
                style = Stroke(width = 2.dp.toPx())
            )
            val grow = 10.dp.toPx() * pulse
            drawRoundRect(
                color = AppAccent.copy(alpha = 0.45f * (1f - pulse)),
                topLeft = Offset(padded.left - grow, padded.top - grow),
                size = Size(padded.width + grow * 2, padded.height + grow * 2),
                cornerRadius = CornerRadius(radius.x + grow),
                style = Stroke(width = 2.dp.toPx())
            )
        }
    }
}

/** The explanation: under the lit-up part when there's more room below,
 *  otherwise above it. */
@Composable
private fun CoachCard(
    step: TourStep,
    number: Int,
    hole: Rect?,
    onBack: (() -> Unit)?,
    onNext: () -> Unit,
    onSkip: () -> Unit
) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val screenH = with(density) { maxHeight.toPx() }
        val gap = with(density) { 16.dp.toPx() }
        val below = hole == null || (screenH - hole.bottom) >= hole.top
        val card = @Composable { modifier: Modifier ->
            Column(
                modifier = modifier
                    .padding(horizontal = 14.dp)
                    .fillMaxWidth()
                    .background(AppSurface, RoundedCornerShape(20.dp))
                    .border(1.dp, Color(0xFF34343A), RoundedCornerShape(20.dp))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Chapter.values().forEach { c ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .background(if (c.ordinal <= step.chapter.ordinal) AppAccent else Color(0xFF34343A), RoundedCornerShape(2.dp))
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row {
                    Text(step.chapter.label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AppAccent, modifier = Modifier.weight(1f))
                    Text("Sample week · $number of ${STEPS.size}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AppTextSecondary)
                }
                Spacer(Modifier.height(4.dp))
                Text(step.title, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = AppTextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(step.body, fontSize = 14.sp, lineHeight = 20.sp, color = Color(0xFFB4B4BA))
                step.hint?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AppAccent)
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Skip tour",
                        fontSize = 13.sp,
                        color = AppTextSecondary,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onSkip).padding(vertical = 12.dp, horizontal = 4.dp)
                    )
                    Spacer(Modifier.weight(1f))
                    if (onBack != null) {
                        Text(
                            "Back",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppTextSecondary,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onBack).padding(vertical = 12.dp, horizontal = 12.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .height(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .clickable(onClick = onNext)
                            .padding(horizontal = 20.dp),
                        contentAlignment = Alignment.Center
                    ) { Text("Next", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.Black) }
                }
            }
        }
        if (hole == null) {
            card(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp))
        } else if (below) {
            card(Modifier.offset { IntOffset(0, (hole.bottom + gap).roundToInt()) })
        } else {
            val fromBottom = with(density) { (screenH - hole.top + gap).toDp() }
            card(Modifier.align(Alignment.BottomCenter).padding(bottom = fromBottom))
        }
    }
}

@Composable
private fun TourDoneSheet(onStartWorkout: () -> Unit, onLookAround: () -> Unit) {
    BackHandler(onBack = onLookAround)
    BottomPanel {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Chapter.values().forEach { _ ->
                Box(Modifier.weight(1f).height(4.dp).background(AppAccent, RoundedCornerShape(2.dp)))
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("That's the tour", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = AppTextPrimary)
        Spacer(Modifier.height(6.dp))
        Text("The sample week is gone. Everything from here is yours.", fontSize = 15.sp, lineHeight = 22.sp, color = AppTextSecondary)
        Spacer(Modifier.height(16.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(AppSurfaceVariant, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Cap("YOUR TURN", AppAccent)
            listOf(GuideStep.FIRST_WORKOUT, GuideStep.SET_SPLIT).forEachIndexed { i, s ->
                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(AppBorder))
                Row(modifier = Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(20.dp).border(1.5.dp, AppBorder, RoundedCornerShape(6.dp)))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(s.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AppTextPrimary)
                        Text(s.hint, fontSize = 12.sp, color = AppTextSecondary)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        WideButton("Start my first workout", primary = true, onClick = onStartWorkout)
        Spacer(Modifier.height(4.dp))
        WideButton("Look around first", primary = false, onClick = onLookAround)
        Spacer(Modifier.height(8.dp))
        Text(
            "Replay any time from Profile › Replay the tour",
            fontSize = 12.sp,
            color = AppTextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

// ---------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------

/** A dimmed screen with a panel along the bottom. */
@Composable
private fun BottomPanel(content: @Composable ColumnScope.() -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DIM.copy(alpha = 0.72f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(AppSurface, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .navigationBarsPadding()
                .padding(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 20.dp)
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).width(40.dp).height(4.dp).background(Color(0xFF3A3A40), RoundedCornerShape(2.dp)))
            Spacer(Modifier.height(18.dp))
            content()
        }
    }
}

@Composable
private fun WideButton(text: String, primary: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (primary) 52.dp else 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (primary) AppAccent else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontSize = if (primary) 16.sp else 15.sp,
            fontWeight = if (primary) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = if (primary) AppOnAccent else AppTextSecondary
        )
    }
}

@Composable
private fun Cap(text: String, color: Color = AppTextSecondary) {
    Text(text, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = color, letterSpacing = 0.4.sp)
}

@Composable
private fun Big(text: String, size: TextUnit = 26.sp) {
    Text(text, fontSize = size, fontWeight = FontWeight.ExtraBold, color = AppTextPrimary, letterSpacing = (-0.3).sp)
}

@Composable
private fun Small(text: String, color: Color = AppTextSecondary) {
    Text(text, fontSize = 13.sp, color = color)
}

@Composable
private fun DemoCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(AppSurface, RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        content = content
    )
}

@Composable
private fun Chip(text: String, on: Boolean = false, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(if (on) AppAccent else SOFT_ACCENT_BG, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) { Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (on) AppOnAccent else SOFT_ACCENT_TEXT) }
}

@Composable
private fun SmallButton(text: String, primary: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(40.dp)
            .background(if (primary) AppAccent else AppSurfaceVariant, RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (primary) AppOnAccent else AppTextPrimary) }
}

/** Two-to-four tiles of a label over a figure. */
@Composable
private fun StatTiles(vararg tiles: Pair<String, String>) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.forEach { (label, value) ->
            Column(
                modifier = Modifier.weight(1f).background(AppSurface, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = AppTextSecondary, maxLines = 1)
                Spacer(Modifier.height(2.dp))
                Text(value, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = AppTextPrimary, maxLines = 1)
            }
        }
    }
}

/** A copy of the bottom tab bar, [selected] lit. */
@Composable
private fun DemoTabBar(selected: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF111114))
            .padding(vertical = 10.dp)
    ) {
        listOf("Home", "Workouts", "Progress", "Profile").forEach { tab ->
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(width = 22.dp, height = 4.dp).background(if (tab == selected) AppAccent else Color.Transparent, RoundedCornerShape(2.dp)))
                Spacer(Modifier.height(6.dp))
                Text(tab, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (tab == selected) AppAccent else AppTextMuted)
            }
        }
    }
}

/** A screen's scrolling body with its usual side padding. */
@Composable
private fun DemoPage(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}

@Composable
private fun PageHead(kicker: String?, title: String) {
    Column(modifier = Modifier.padding(horizontal = 4.dp)) {
        kicker?.let { Cap(it, AppTextMuted) }
        Big(title, 28.sp)
    }
}

// ---------------------------------------------------------------------------
// The sample screens
// ---------------------------------------------------------------------------

@Composable
private fun TourScreen(spot: Spot, mark: (Spot) -> Modifier) {
    when (spot) {
        Spot.WEEK, Spot.UP_NEXT -> DemoHome(mark, miniBar = false)
        Spot.MINI_BAR -> DemoHome(mark, miniBar = true)
        Spot.SETS -> DemoWorkout(mark, newBest = false, endPopup = false)
        Spot.NEW_BEST -> DemoWorkout(mark, newBest = true, endPopup = false)
        Spot.END_POPUP -> DemoWorkout(mark, newBest = true, endPopup = true)
        Spot.BODY_MAP -> DemoWorkoutDetail(mark)
        Spot.ROUTINES -> DemoRoutines(mark)
        Spot.THIS_WEEK -> DemoThisWeek(mark)
        Spot.RECOVERY -> DemoRecovery(mark)
        Spot.STUCK_LIFT -> DemoLifts(mark)
        Spot.CHART -> DemoHistory(mark)
        Spot.PLAN_ROWS -> DemoProfile(mark)
    }
}

private val PUSH_DAY = mapOf(
    BodyRegion.UPPER_CHEST to 1f, BodyRegion.MID_CHEST to 0.8f, BodyRegion.LOWER_CHEST to 0.4f,
    BodyRegion.FRONT_DELT to 0.9f, BodyRegion.SIDE_DELT to 1f,
    BodyRegion.TRICEPS_LONG to 0.6f, BodyRegion.TRICEPS_LATERAL to 0.8f, BodyRegion.TRICEPS_MEDIAL to 0.7f
)

@Composable
private fun DemoHome(mark: (Spot) -> Modifier, miniBar: Boolean) {
    Box(Modifier.fillMaxSize()) {
        DemoPage {
            PageHead("WEEK 49/52 // DAY 1", "Today")
            DemoCard(mark(Spot.UP_NEXT)) {
                Row {
                    Column(Modifier.weight(1f)) {
                        Cap("UP NEXT", AppAccent)
                        Big("Push day", 24.sp)
                        Small("Chest, shoulders rested · gym 6:30 pm")
                    }
                    BodyFigure(view = BodyView.FRONT, level = { PUSH_DAY[it] ?: 0f }, width = 44.dp, gapColor = AppSurface)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallButton("Start", primary = true, modifier = Modifier.weight(1f))
                    SmallButton("Why this?", primary = false)
                }
            }
            Column(mark(Spot.WEEK), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DemoCard {
                    Row {
                        Box(Modifier.weight(1f)) { Cap("WEEKLY TARGET") }
                        Text("2 of 4 Completed", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AppTextPrimary)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(4) { i -> Box(Modifier.weight(1f).height(8.dp).background(if (i < 2) AppAccent else AppSurfaceVariant, RoundedCornerShape(4.dp))) }
                    }
                }
                DemoCard {
                    Row {
                        Box(Modifier.weight(1f)) { Cap("LAST 2 MONTHS") }
                        Text("Calendar ›", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AppAccent)
                    }
                    Spacer(Modifier.height(12.dp))
                    DemoHeatmap()
                    Spacer(Modifier.height(8.dp))
                    Text("Less · More", fontSize = 11.sp, color = AppTextMuted)
                }
            }
            Text("Previous Workouts", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AppTextPrimary, modifier = Modifier.padding(start = 4.dp))
            DemoCard {
                Row {
                    Box(Modifier.weight(1f)) { Cap("YESTERDAY") }
                    Small("54m")
                }
                Text("Pull & Biceps", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = AppTextPrimary)
                Small("12 sets · Barbell Row ${w(80.0)}")
            }
            if (miniBar) Spacer(Modifier.height(72.dp))
        }
        if (miniBar) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .then(mark(Spot.MINI_BAR))
                    .fillMaxWidth()
                    .height(56.dp)
                    .background(AppSurfaceVariant, RoundedCornerShape(16.dp))
                    .border(1.dp, Color(0xFF3A3A40), RoundedCornerShape(16.dp))
                    .padding(start = 16.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(8.dp).background(AppAccent, RoundedCornerShape(4.dp)))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Push day", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = AppTextPrimary)
                    Text("14:02 · Incline Bench Press", fontSize = 12.sp, color = AppTextSecondary)
                }
                Box(
                    modifier = Modifier.height(34.dp).background(Color.White, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) { Text("Open", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.Black) }
            }
        }
    }
}

/** Nine weeks of days, brighter for fuller workouts (fixed sample). */
@Composable
private fun DemoHeatmap() {
    val levels = remember {
        var seed = 7
        List(9 * 7) { i ->
            seed = (seed * 1103515245 + 12345) and 0x7fffffff
            val v = (seed % 100) / 100f
            when {
                i >= 8 * 7 + 1 -> -1
                v < 0.5f -> 0
                v < 0.62f -> 1
                v < 0.76f -> 2
                v < 0.9f -> 3
                else -> 4
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(9) { col ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(7) { day ->
                    val l = levels[col * 7 + day]
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .background(if (l < 0) Color.Transparent else HEAT[l], RoundedCornerShape(4.dp))
                    )
                }
            }
        }
    }
}

@Composable
private fun DemoSetRow(n: String, kg: String, reps: String, state: Int) {
    // state: 0 done, 1 being typed, 2 last time (grey)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(n, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = AppTextSecondary, modifier = Modifier.width(28.dp))
        listOf(kg, reps).forEachIndexed { i, v ->
            val typing = state == 1 && i == 0
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp)
                    .background(if (state == 0) Color.Transparent else AppSurfaceVariant, RoundedCornerShape(8.dp))
                    .then(if (typing) Modifier.border(1.5.dp, AppAccent, RoundedCornerShape(8.dp)) else Modifier),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    v,
                    fontSize = 15.sp,
                    fontWeight = if (state == 2) FontWeight.Normal else FontWeight.SemiBold,
                    color = if (state == 2) Color(0xFF66666C) else AppTextPrimary
                )
            }
        }
        Box(
            modifier = Modifier.size(28.dp).background(if (state == 0) AppSuccess.copy(alpha = 0.35f) else AppSurfaceVariant, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) { if (state == 0) GuideGlyph(GlyphKind.TICK, Modifier.size(12.dp), color = AppTextPrimary) }
    }
}

@Composable
private fun DemoWorkout(mark: (Spot) -> Modifier, newBest: Boolean, endPopup: Boolean) {
    val unit = Units.weightLabel
    fun num(kg: Double) = Units.weightWithUnit(kg).removeSuffix(" $unit")
    Box(Modifier.fillMaxSize()) {
        DemoPage {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).background(AppSurface, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                    GuideGlyph(GlyphKind.CHEVRON, Modifier.size(12.dp), color = AppTextSecondary)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Big("Push day", 22.sp)
                    Small("12:48 · 4 sets")
                }
                SmallButton("End", primary = false)
            }
            DemoCard {
                Row {
                    Column(Modifier.weight(1f)) {
                        Text("Incline Bench Press", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = AppTextPrimary)
                        Cap("UPPER CHEST", AppTextMuted)
                    }
                    Text(
                        "NO SIGNAL · SAVED",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppTextSecondary,
                        modifier = Modifier.background(AppSurfaceVariant, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Small("Best ${w(70.0)} × 6 · last time ${w(65.0)} × 8")
                Spacer(Modifier.height(12.dp))
                Column(mark(Spot.SETS), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.width(28.dp)) { Cap("SET", AppTextMuted) }
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Cap(unit.uppercase(), AppTextMuted) }
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Cap("REPS", AppTextMuted) }
                        Spacer(Modifier.width(28.dp))
                    }
                    DemoSetRow("1", num(65.0), "8", 0)
                    DemoSetRow("2", num(67.5), "8", 1)
                    DemoSetRow("3", num(65.0), "7", 2)
                }
            }
            if (newBest) {
                Row(
                    modifier = mark(Spot.NEW_BEST)
                        .fillMaxWidth()
                        .background(AppAccent, RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "New best: ${w(67.5)} × 8 beats ${w(70.0)} × 6",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppOnAccent
                    )
                }
            }
            DemoCard {
                Text("Lateral Raise", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = AppTextPrimary)
                Cap("SIDE DELTS", AppTextMuted)
                Spacer(Modifier.height(4.dp))
                Small("Last time ${w(10.0)} × 14")
                Spacer(Modifier.height(10.dp))
                DemoSetRow("1", num(10.0), "14", 2)
            }
        }
        if (endPopup) {
            Box(Modifier.fillMaxSize().background(DIM.copy(alpha = 0.6f)))
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 72.dp, start = 24.dp, end = 24.dp)
                    .then(mark(Spot.END_POPUP))
                    .fillMaxWidth()
                    .background(AppSurface, RoundedCornerShape(22.dp))
                    .padding(20.dp)
            ) {
                Big("End workout?", 22.sp)
                Spacer(Modifier.height(4.dp))
                Row {
                    Small("Finished just now · ")
                    Text("Did you finish earlier?", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AppAccent)
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "48m" to "DURATION",
                        "14" to "SETS",
                        Units.weightText(4820.0) to "VOLUME ${Units.weightLabel.uppercase()}"
                    ).forEach { (v, l) ->
                        Column(
                            modifier = Modifier.weight(1f).background(AppSurfaceVariant, RoundedCornerShape(12.dp)).padding(vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(v, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = AppTextPrimary)
                            Text(l, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = AppTextSecondary)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallButton("Keep going", primary = false, modifier = Modifier.weight(1f))
                    SmallButton("Finish", primary = true, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun DemoWorkoutDetail(mark: (Spot) -> Modifier) {
    DemoPage {
        PageHead("TODAY · 48 MIN", "Push day")
        StatTiles("EXERCISES" to "4", "TOTAL SETS" to "14", "VOLUME" to w(4820.0))
        Column(mark(Spot.BODY_MAP), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DemoCard {
                Cap("WHAT IT HIT")
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    BodyFigure(view = BodyView.FRONT, level = { PUSH_DAY[it] ?: 0f }, width = 110.dp, gapColor = AppSurface)
                    BodyFigure(view = BodyView.BACK, level = { PUSH_DAY[it] ?: 0f }, width = 110.dp, gapColor = AppSurface)
                }
                Spacer(Modifier.height(10.dp))
                Small("Upper chest, front and side delts, triceps")
            }
            Box(
                modifier = Modifier.fillMaxWidth().height(48.dp).border(1.dp, Color(0xFF3A3A40), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) { Text("Save as Template", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = AppTextPrimary) }
        }
        DemoCard {
            Text("Incline Bench Press", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AppTextPrimary)
            Small("3 sets · best ${w(67.5)} × 8")
        }
    }
}

@Composable
private fun DemoRoutines(mark: (Spot) -> Modifier) {
    DemoPage {
        PageHead("3 ACTIVE ROUTINES", "My Workouts")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All", "Push", "Pull", "Legs").forEachIndexed { i, t ->
                Box(
                    Modifier.height(32.dp).background(if (i == 0) AppAccent else AppSurface, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) { Text(t, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (i == 0) AppOnAccent else AppTextSecondary) }
            }
        }
        Column(mark(Spot.ROUTINES), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(
                Triple("Push day", "55", "Incline Bench · Lateral Raise · Dips"),
                Triple("Pull day", "50", "Barbell Row · Lat Pulldown · Curls"),
                Triple("Leg day", "65", "Back Squat · RDL · Calf Raise")
            ).forEach { (name, mins, ex) ->
                DemoCard {
                    Row {
                        Text(name, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = AppTextPrimary, modifier = Modifier.weight(1f))
                        Cap("$mins MIN")
                    }
                    Spacer(Modifier.height(4.dp))
                    Small(ex)
                }
            }
            Box(
                modifier = Modifier.fillMaxWidth().height(52.dp).background(AppAccent, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) { Text("+ New Routine", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = AppOnAccent) }
        }
    }
}

private val RECOVERY_SAMPLE = mapOf(
    BodyRegion.UPPER_CHEST to 0.6f, BodyRegion.MID_CHEST to 0.45f, BodyRegion.LOWER_CHEST to 0.3f,
    BodyRegion.FRONT_DELT to 0.3f, BodyRegion.SIDE_DELT to 0.25f,
    BodyRegion.QUAD_FRONT to 1f, BodyRegion.QUAD_OUTER to 0.9f, BodyRegion.QUAD_INNER to 0.8f,
    BodyRegion.CALF_OUTER to 0.5f, BodyRegion.CALF_INNER to 0.5f,
    BodyRegion.HAM_INNER to 0.7f, BodyRegion.HAM_OUTER to 0.7f, BodyRegion.GLUTES to 0.8f
)

@Composable
private fun DemoThisWeek(mark: (Spot) -> Modifier) {
    DemoPage {
        PageHead(null, "Progress")
        DemoCard(mark(Spot.THIS_WEEK)) {
            Cap("THIS WEEK")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("3/4", fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = AppTextPrimary)
                Spacer(Modifier.width(8.dp))
                Small("days this week")
                Spacer(Modifier.weight(1f))
                Chip("5 weeks on target")
            }
            Small("Sets this week / a usual week (the white tick)")
            Spacer(Modifier.height(4.dp))
            listOf("Chest" to (12 to 10), "Back" to (8 to 12), "Legs" to (6 to 14), "Shoulders" to (9 to 8), "Arms" to (7 to 8)).forEach { (group, sets) ->
                val (now, usual) = sets
                Row(modifier = Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(group, fontSize = 13.sp, color = AppTextSecondary, modifier = Modifier.width(72.dp))
                    BoxWithConstraints(Modifier.weight(1f).height(16.dp), contentAlignment = Alignment.CenterStart) {
                        Box(Modifier.fillMaxWidth().height(10.dp).background(AppSurfaceVariant, RoundedCornerShape(5.dp)))
                        Box(Modifier.fillMaxWidth(now / 16f).height(10.dp).background(AppAccent, RoundedCornerShape(5.dp)))
                        Box(Modifier.offset(x = maxWidth * (usual / 16f)).width(2.dp).fillMaxHeight().background(AppTextPrimary, RoundedCornerShape(1.dp)))
                    }
                    Text("$now / $usual", fontSize = 13.sp, color = AppTextPrimary, textAlign = TextAlign.End, modifier = Modifier.width(48.dp))
                }
            }
        }
        DemoCard {
            Cap("RECOVERY")
            Spacer(Modifier.height(8.dp))
            Row(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BodyFigure(view = BodyView.FRONT, level = { RECOVERY_SAMPLE[it] ?: 0f }, width = 100.dp, gapColor = AppSurface)
                BodyFigure(view = BodyView.BACK, level = { RECOVERY_SAMPLE[it] ?: 0f }, width = 100.dp, gapColor = AppSurface)
            }
        }
    }
}

@Composable
private fun DemoRecovery(mark: (Spot) -> Modifier) {
    DemoPage {
        PageHead(null, "Progress")
        DemoCard(mark(Spot.RECOVERY)) {
            Row {
                Box(Modifier.weight(1f)) { Cap("RECOVERY") }
                Small("tap a muscle to filter")
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BodyFigure(
                    view = BodyView.FRONT,
                    level = { RECOVERY_SAMPLE[it] ?: 0f },
                    width = 120.dp,
                    outlined = setOf(BodyRegion.UPPER_CHEST),
                    gapColor = AppSurface
                )
                BodyFigure(view = BodyView.BACK, level = { RECOVERY_SAMPLE[it] ?: 0f }, width = 120.dp, gapColor = AppSurface)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                Small("Ready")
                Box(
                    Modifier
                        .padding(horizontal = 8.dp)
                        .size(width = 90.dp, height = 6.dp)
                        .background(Brush.horizontalGradient(listOf(AppBorder, AppAccent)), RoundedCornerShape(3.dp))
                )
                Small("Recovering")
            }
            Spacer(Modifier.height(12.dp))
            Column(Modifier.fillMaxWidth().background(AppSurfaceVariant, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text("Upper chest · 62% recovered", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AppTextPrimary)
                Small("Optimal to train in ~9h")
            }
        }
        DemoCard {
            Cap("UPPER CHEST EXERCISES")
            Spacer(Modifier.height(6.dp))
            Text("Incline Bench Press", fontSize = 14.sp, color = AppTextPrimary)
            Text("Incline Dumbbell Press", fontSize = 14.sp, color = AppTextPrimary)
        }
    }
}

@Composable
private fun DemoLifts(mark: (Spot) -> Modifier) {
    DemoPage {
        PageHead(null, "Progress")
        Cap("RECORDS")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple("NEW BEST", "Incline Bench", "${w(67.5)} × 8"),
                Triple("EST. 1RM", "Back Squat", w(142.5))
            ).forEach { (k, n, v) ->
                Column(Modifier.weight(1f).background(AppSurface, RoundedCornerShape(14.dp)).padding(12.dp)) {
                    Cap(k, AppAccent)
                    Text(n, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AppTextPrimary)
                    Small(v)
                }
            }
        }
        Cap("EXERCISES")
        listOf(
            Lift("Incline Bench Press", 85.5, 3.5, false),
            Lift("Barbell Row", 92.0, 0.0, true),
            Lift("Back Squat", 142.5, 5.0, false),
            Lift("Lateral Raise", 14.0, 1.0, false)
        ).forEach { lift ->
            Row(
                modifier = (if (lift.stuck) mark(Spot.STUCK_LIFT) else Modifier)
                    .fillMaxWidth()
                    .background(AppSurface, RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(lift.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AppTextPrimary)
                    if (lift.stuck) Text("No new best in 4 weeks", fontSize = 12.sp, color = SOFT_ACCENT_TEXT)
                    else Text("est. 1RM ${w(lift.e1rm)}", fontSize = 12.sp, color = AppTextSecondary)
                }
                Text(
                    if (lift.change > 0) "+${w(lift.change)}" else "flat",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (lift.change > 0) AppAccent else AppTextSecondary
                )
            }
        }
    }
}

private class Lift(val name: String, val e1rm: Double, val change: Double, val stuck: Boolean)

@Composable
private fun DemoHistory(mark: (Spot) -> Modifier) {
    DemoPage {
        PageHead("UPPER CHEST · 18 SESSIONS", "Incline Bench Press")
        DemoCard(mark(Spot.CHART)) {
            Row(Modifier.fillMaxWidth().background(AppSurfaceVariant, RoundedCornerShape(10.dp)).padding(3.dp)) {
                listOf("W", "M", "6M", "Y").forEach { t ->
                    Box(
                        Modifier.weight(1f).background(if (t == "6M") Color(0xFF3A3A40) else Color.Transparent, RoundedCornerShape(8.dp)).padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) { Text(t, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (t == "6M") AppTextPrimary else AppTextSecondary) }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Cap("EST. 1RM")
                    Big(w(85.5), 26.sp)
                    Small("1 Jul – 7 Dec")
                }
                Chip("+${w(7.5)}")
            }
            Spacer(Modifier.height(8.dp))
            DemoLineChart()
        }
        StatTiles("EST. 1RM" to w(85.5), "BEST VOLUME" to w(1620.0), "MOST REPS" to "12")
        DemoCard {
            Cap("FORM & ACTIVATION")
            Spacer(Modifier.height(6.dp))
            listOf(
                "Shoulder blades pinned back and down",
                "Lower to the upper chest, elbows under the bar",
                "Press up and slightly back"
            ).forEach { Text(it, fontSize = 14.sp, lineHeight = 21.sp, color = AppTextPrimary) }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("Upper chest", on = true)
                Chip("Front delts")
                Chip("Triceps")
            }
            Spacer(Modifier.height(8.dp))
            Text("General guidance, not personal advice.", fontSize = 11.sp, color = AppTextMuted)
        }
    }
}

/** A Health-style line: est. 1RM rising over six months, soft fade under it. */
@Composable
private fun DemoLineChart() {
    val points = remember { listOf(78f, 79f, 79.5f, 80f, 81f, 80.5f, 82f, 83f, 82.5f, 84f, 85f, 85.5f) }
    Column {
        Canvas(modifier = Modifier.fillMaxWidth().height(140.dp)) {
            val lo = 77f
            val hi = 86f
            val step = size.width / (points.size - 1)
            fun y(v: Float) = size.height * (1f - (v - lo) / (hi - lo))
            listOf(78f, 81f, 84f).forEach { v ->
                drawLine(AppBorder, Offset(0f, y(v)), Offset(size.width, y(v)), strokeWidth = 1.dp.toPx())
            }
            val line = Path().apply {
                points.forEachIndexed { i, v -> if (i == 0) moveTo(0f, y(v)) else lineTo(i * step, y(v)) }
            }
            val fill = Path().apply {
                addPath(line)
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(fill, Brush.verticalGradient(listOf(AppAccent.copy(alpha = 0.35f), Color.Transparent)))
            drawPath(line, AppAccent, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            val end = Offset(size.width, y(points.last()))
            drawCircle(AppSurface, radius = 7.dp.toPx(), center = end)
            drawCircle(AppAccent, radius = 5.dp.toPx(), center = end)
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("Jul", "Aug", "Sep", "Oct", "Nov", "Dec").forEach { Text(it, fontSize = 11.sp, color = AppTextMuted) }
        }
    }
}

@Composable
private fun DemoProfile(mark: (Spot) -> Modifier) {
    @Composable
    fun SettingsLine(title: String, subtitle: String) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).background(AppSurfaceVariant, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                Box(Modifier.size(10.dp).background(AppAccent, RoundedCornerShape(5.dp)))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AppTextPrimary)
                Text(subtitle, fontSize = 12.sp, color = AppTextSecondary)
            }
            GuideGlyph(GlyphKind.CHEVRON, Modifier.size(12.dp), color = AppTextMuted)
        }
    }
    @Composable
    fun Rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(AppBorder))
    DemoPage {
        PageHead("ATHLETE RECORD", "Profile")
        StatTiles("WORKOUTS" to "42", "THIS MONTH" to "12", "SINCE" to "Dec 2026")
        Column(
            mark(Spot.PLAN_ROWS)
                .fillMaxWidth()
                .background(AppSurface, RoundedCornerShape(18.dp))
                .padding(horizontal = 16.dp, vertical = 2.dp)
        ) {
            SettingsLine("Training plan", "Push, Pull, Legs · gym 6:30 pm")
            Rule()
            SettingsLine("Weight", "${w(78.4)} · 7-day average")
            Rule()
            SettingsLine("Weekly target", "4 days a week")
        }
        Column(
            Modifier
                .fillMaxWidth()
                .background(AppSurface, RoundedCornerShape(18.dp))
                .padding(horizontal = 16.dp, vertical = 2.dp)
        ) {
            SettingsLine("Units", "${Units.weightLabel}, cm")
            Rule()
            SettingsLine("Notifications", "Gym reminders, workout in progress")
        }
    }
}
