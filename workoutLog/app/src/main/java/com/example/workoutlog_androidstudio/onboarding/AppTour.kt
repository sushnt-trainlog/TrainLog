package com.example.workoutlog_androidstudio.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.workoutlog_androidstudio.AppAccent
import com.example.workoutlog_androidstudio.AppDataCache
import com.example.workoutlog_androidstudio.AppSurface
import com.example.workoutlog_androidstudio.AppSurfaceVariant
import com.example.workoutlog_androidstudio.AppTextPrimary
import com.example.workoutlog_androidstudio.AppTextSecondary
import com.example.workoutlog_androidstudio.WorkoutDeletion
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/*
 * The guided tour (see the "TrainLog tour in motion" mockup). It runs on
 * the app's own screens: everything but one real button or area is dimmed,
 * a white tip explains it, and the person uses the real thing to move on.
 * They log a real workout (start, add an exercise, one set, end it), see it
 * on Home and in the calendar, then Next walks them past recovery on
 * Progress and routines on Workouts. At the end they keep or delete the
 * workout.
 *
 * The highlight glides between targets (a spring on its bounds), the tip
 * slides with it and cross-fades its text, and a ring pulses on anything
 * that needs a tap. Only the lit-up part takes touches.
 *
 * Screens mark what the tour points at with Modifier.tourTarget(...). The
 * add-exercise sheet and the end-workout popup are separate windows, so
 * each draws its own TourLayer (see AppBottomSheet and AppCenterPopup).
 *
 * Offered once per account from Home (TourOfferSheet) and replayable from
 * Profile -> Replay the tour. Whether it's running lives in GuideStore;
 * which step it's on lives in AppTour.
 */

private enum class Chapter(val label: String) {
    HOME("Home"), LOGGING("Logging"), REVIEW("Review"), PROGRESS("Progress"), PLAN("Plan")
}

/** Which window a step's target is drawn in. */
enum class TourHost { MAIN, SHEET, POPUP }

/** The real things the tour points at. */
enum class TourTarget {
    START_WORKOUT, ADD_EXERCISE, EXERCISE_LIST, FIRST_SET, END_WORKOUT, END_POPUP,
    CALENDAR_LINK, CALENDAR_GRID, RECOVERY_MAP, NEW_ROUTINE
}

/** [next] = moved on with the tip's Next button; otherwise by using the
 *  highlighted thing (the screens report it through [AppTour.done]). */
enum class TourStep(
    internal val chapter: Int,
    val host: TourHost,
    val target: TourTarget,
    val title: String,
    val body: String,
    val hint: String?,
    val next: Boolean = false,
    /** Keep the tip above the target (the keyboard comes up below it). */
    val tipAbove: Boolean = false
) {
    START(0, TourHost.MAIN, TourTarget.START_WORKOUT,
        "Let's log your first workout",
        "Log a real one, or a practice one you can delete at the end.",
        "Tap Start Empty Workout"),
    ADD_EXERCISE(1, TourHost.MAIN, TourTarget.ADD_EXERCISE,
        "The clock is running",
        "The timer started on its own. Add exercises as you go, one at a time or several at once.",
        "Tap Add Exercise"),
    PICK(1, TourHost.SHEET, TourTarget.EXERCISE_LIST,
        "Pick an exercise",
        "Search, or tick one from the list. Ones you log a lot float to the top.",
        "Tick any exercise"),
    LOG_SET(1, TourHost.MAIN, TourTarget.FIRST_SET,
        "Type what you lifted",
        "Weight, then reps. Next time these come back in grey, and holding the set number adds a drop set.",
        "Type your set", tipAbove = true),
    END(1, TourHost.MAIN, TourTarget.END_WORKOUT,
        "Done? End the workout",
        "The back arrow up top tucks it into a floating bar if you need your phone mid-set.",
        "Tap End Workout"),
    CONFIRM(1, TourHost.POPUP, TourTarget.END_POPUP,
        "One last check",
        "Time, exercises and sets, before it saves.",
        "Tap End workout"),
    CALENDAR(2, TourHost.MAIN, TourTarget.CALENDAR_LINK,
        "Today just lit up",
        "Every workout fills in a square here. The calendar has the full history.",
        "Tap Calendar"),
    CALENDAR_DAY(2, TourHost.MAIN, TourTarget.CALENDAR_GRID,
        "Every day you trained",
        "Tap a day to see what you did. Forgot to log one? Pick the day and add it here.",
        null, next = true),
    RECOVERY(3, TourHost.MAIN, TourTarget.RECOVERY_MAP,
        "What needs a rest",
        "Today's workout shows up on the body map. Up next on Home suggests what's ready to train.",
        null, next = true),
    ROUTINES(4, TourHost.MAIN, TourTarget.NEW_ROUTINE,
        "Do it again in one tap",
        "Build a routine here, or save any workout as one, and start it whole next time.",
        null, next = true)
}

/** Where the tour is. Not saved: closing the app ends the tour. */
object AppTour {
    /** The step on screen, or null once the steps are done (the
     *  keep-or-delete sheet shows then). */
    var step by mutableStateOf<TourStep?>(TourStep.START)
        private set
    /** The workout logged during the tour, for "Delete it" at the end. */
    var loggedWorkoutId by mutableStateOf<Int?>(null)
        private set
    private var loggedWorkoutTitle: String? = null

    internal val targets = mutableStateMapOf<TourTarget, Rect>()

    fun isOn(s: TourStep): Boolean = GuideStore.tourRunning && step == s

    /** From the beginning (the offer sheet or Profile -> Replay the tour). */
    fun begin() {
        step = TourStep.START
        loggedWorkoutId = null
        loggedWorkoutTitle = null
    }

    /** [s] was done by the person: on to the next step (or the end sheet). */
    fun done(s: TourStep) {
        if (!isOn(s)) return
        step = TourStep.values().getOrNull(s.ordinal + 1)
    }

    /** The workout was closed without saving: start the logging part again. */
    fun workoutDiscarded() {
        val s = step ?: return
        if (GuideStore.tourRunning && s.ordinal <= TourStep.CONFIRM.ordinal) step = TourStep.START
    }

    /** End Workout went through: remember it for Keep or Delete. */
    fun workoutLogged(id: Int, title: String) {
        if (!isOn(TourStep.CONFIRM)) return
        loggedWorkoutId = id
        loggedWorkoutTitle = title
        done(TourStep.CONFIRM)
    }

    /** "Delete it" on the end sheet: the workout goes, like deleting it
     *  from its own page (it comes back if the server can't be reached). */
    internal fun deleteLoggedWorkout() {
        val id = loggedWorkoutId ?: return
        val list = AppDataCache.workoutSummaries.orEmpty()
        // After it syncs, a phone-made workout gets the server's id; then
        // it's the newest one with the same name.
        val workout = list.firstOrNull { it.id == id }
            ?: list.firstOrNull()?.takeIf { it.title == loggedWorkoutTitle }
        workout?.let { WorkoutDeletion.delete(it) }
    }
}

/** Marks what a tour step points at. Scrolls it into view when its step
 *  comes up. Does nothing while the tour isn't running. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.tourTarget(target: TourTarget): Modifier = composed {
    DisposableEffect(target) { onDispose { AppTour.targets.remove(target) } }
    if (!GuideStore.tourRunning) return@composed this
    val requester = remember { BringIntoViewRequester() }
    val active = AppTour.step?.target == target
    LaunchedEffect(active) {
        if (active) {
            delay(80)
            runCatching { requester.bringIntoView() }
        }
    }
    this
        .bringIntoViewRequester(requester)
        .onGloballyPositioned { AppTour.targets[target] = it.boundsInRoot() }
}

// ---------------------------------------------------------------------------
// The spotlight and tip
// ---------------------------------------------------------------------------

private val DIM = Color(0xFF050507)
/** The accent, darkened enough to read on the white tip. */
private val ACCENT_ON_LIGHT = Color(0xFFC24A22)
private val TIP_BG = Color(0xFFF5F5F7)
private val TIP_TEXT = Color(0xFF111114)
private val TIP_BODY = Color(0xFF3A3A40)
private val TIP_MUTED = Color(0xFF6E6E74)
private val TIP_TRACK = Color(0xFFD9D9DE)

/**
 * The tour's highlight and tip for one window. Draw it last in that window,
 * over everything else. In the main window, [onNext] runs for the steps
 * moved on with Next (they change screens).
 */
@Composable
fun TourLayer(host: TourHost, onNext: (TourStep) -> Unit = {}) {
    if (!GuideStore.tourRunning) return
    val step = AppTour.step ?: return
    if (step.host != host) return
    val onSkip = { GuideStore.endTour(false) }

    val density = LocalDensity.current
    val raw = AppTour.targets[step.target]
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val screenW = with(density) { maxWidth.toPx() }
        val screenH = with(density) { maxHeight.toPx() }
        val pad = with(density) { 6.dp.toPx() }
        // A target counts once it's laid out and on screen (tabs that aren't
        // showing sit off to the side; a minimized workout sits below).
        val target = raw
            ?.takeIf { it.width > 1f && it.height > 1f && it.right > 0f && it.left < screenW && it.top < screenH && it.bottom > 0f }
            ?.let { Rect(it.left - pad, it.top - pad, it.right + pad, it.bottom + pad) }

        // The hole glides (spring) from one target to the next; the first
        // time, it appears where it is and fades in.
        val hole = remember { Animatable(Rect.Zero, Rect.VectorConverter) }
        var placed by remember { mutableStateOf(false) }
        LaunchedEffect(target) {
            if (target == null) return@LaunchedEffect
            if (!placed) {
                hole.snapTo(target)
                placed = true
            } else {
                hole.animateTo(target, spring(dampingRatio = 0.8f, stiffness = 400f))
            }
        }
        val shown by animateFloatAsState(
            targetValue = if (target != null && placed) 1f else 0f,
            animationSpec = tween(250),
            label = "tourShown"
        )
        val r = hole.value

        val pulse by rememberInfiniteTransition(label = "tourPulse").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart),
            label = "tourPulseValue"
        )
        Canvas(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = shown }) {
            val radius = CornerRadius(16.dp.toPx())
            val path = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(Offset.Zero, size))
                addRoundRect(RoundRect(r, radius))
            }
            drawPath(path, DIM.copy(alpha = 0.72f))
            drawRoundRect(
                color = AppAccent,
                topLeft = r.topLeft,
                size = Size(r.width, r.height),
                cornerRadius = radius,
                style = Stroke(width = 2.dp.toPx())
            )
            if (!step.next) {
                val grow = 12.dp.toPx() * pulse
                drawRoundRect(
                    color = AppAccent.copy(alpha = 0.5f * (1f - pulse)),
                    topLeft = Offset(r.left - grow, r.top - grow),
                    size = Size(r.width + grow * 2, r.height + grow * 2),
                    cornerRadius = CornerRadius(radius.x + grow),
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }

        // Only the lit-up part takes touches: four blockers around it.
        if (target != null) {
            val blockerSource = remember { MutableInteractionSource() }
            val blocker = Modifier.clickable(interactionSource = blockerSource, indication = null) {}
            fun around(x: Float, y: Float, w: Float, h: Float) = Modifier
                .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .size(with(density) { w.coerceAtLeast(0f).toDp() }, with(density) { h.coerceAtLeast(0f).toDp() })
                .then(blocker)
            Box(around(0f, 0f, screenW, target.top))
            Box(around(0f, target.bottom, screenW, screenH - target.bottom))
            Box(around(0f, target.top, target.left, target.height))
            Box(around(target.right, target.top, screenW - target.right, target.height))
        }
        // Back would leave the screen a Next step is on.
        BackHandler(enabled = host == TourHost.MAIN && step.next) {}

        // The tip: under the target when it fits, otherwise above. It
        // slides with the highlight; its text cross-fades between steps.
        var tipH by remember { mutableIntStateOf(0) }
        val gap = with(density) { 14.dp.toPx() }
        val margin = with(density) { 16.dp.toPx() }
        val below = !step.tipAbove && r.bottom + gap + tipH + margin < screenH
        val tipY = if (below) r.bottom + gap else (r.top - gap - tipH).coerceAtLeast(margin * 2)
        val y by animateIntAsState(
            targetValue = tipY.roundToInt(),
            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
            label = "tourTipY"
        )
        Box(
            modifier = Modifier
                .offset { IntOffset(0, y) }
                .graphicsLayer { alpha = shown }
                .padding(horizontal = 20.dp)
                .fillMaxWidth()
                .onSizeChanged { tipH = it.height }
                .background(TIP_BG, RoundedCornerShape(18.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
        ) {
            AnimatedContent(
                targetState = step,
                transitionSpec = { fadeIn(tween(220, delayMillis = 120)) togetherWith fadeOut(tween(160)) },
                label = "tourTipText"
            ) { s -> TipContent(s, onNext = { onNext(s) }, onSkip = onSkip) }
        }
    }
}

@Composable
private fun TipContent(step: TourStep, onNext: () -> Unit, onSkip: () -> Unit) {
    Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)) {
        Row {
            Text(
                Chapter.values()[step.chapter].label.uppercase(),
                fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp,
                color = ACCENT_ON_LIGHT, modifier = Modifier.weight(1f)
            )
            Text("${step.ordinal + 1} of ${TourStep.values().size}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TIP_MUTED)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Chapter.values().forEach { c ->
                val on by animateFloatAsState(if (c.ordinal <= step.chapter) 1f else 0f, tween(400), label = "tourSegment")
                Box(
                    Modifier
                        .weight(1f)
                        .height(3.dp)
                        .background(lerp(TIP_TRACK, ACCENT_ON_LIGHT, on), RoundedCornerShape(2.dp))
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(step.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TIP_TEXT)
        Spacer(Modifier.height(3.dp))
        Text(step.body, fontSize = 13.sp, lineHeight = 18.sp, color = TIP_BODY)
        step.hint?.let {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.TouchApp, contentDescription = null, tint = ACCENT_ON_LIGHT, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(it, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ACCENT_ON_LIGHT)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Skip tour",
                fontSize = 13.sp,
                color = TIP_MUTED,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onSkip)
                    .padding(vertical = 12.dp, horizontal = 2.dp)
            )
            Spacer(Modifier.weight(1f))
            if (step.next) {
                Box(
                    modifier = Modifier
                        .padding(vertical = 6.dp)
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(TIP_TEXT)
                        .clickable(onClick = onNext)
                        .padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center
                ) { Text("Next", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// The offer (Home, once per account) and the end
// ---------------------------------------------------------------------------

@Composable
fun TourOfferSheet(onStart: () -> Unit, onDecline: () -> Unit) {
    BackHandler(onBack = onDecline)
    BottomPanel {
        Text("Want a quick tour?", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = AppTextPrimary)
        Spacer(Modifier.height(8.dp))
        Text(
            "Log your first workout with us guiding you, then see everywhere it shows up. About three minutes. " +
                "Not at the gym? Log a practice one and delete it at the end.",
            fontSize = 15.sp, lineHeight = 22.sp, color = AppTextSecondary
        )
        Spacer(Modifier.height(20.dp))
        WideButton("Show me around", primary = true, onClick = onStart)
        Spacer(Modifier.height(8.dp))
        WideButton("I'll explore on my own", primary = false, onClick = onDecline)
    }
}

/** After the last step: keep or delete the workout logged in the tour.
 *  [onClose] runs after the tour has ended either way. */
@Composable
fun TourDoneSheet(onClose: () -> Unit) {
    val logged = AppTour.loggedWorkoutId != null
    val finish: (Boolean) -> Unit = { delete ->
        if (delete) AppTour.deleteLoggedWorkout()
        GuideStore.endTour(true)
        onClose()
    }
    BackHandler { finish(false) }
    BottomPanel {
        Text("That's the tour", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = AppTextPrimary)
        Spacer(Modifier.height(6.dp))
        Text(
            if (logged) "Keep the workout you just logged? If it was practice, delete it and your Progress starts empty."
            else "Everything from here is yours.",
            fontSize = 15.sp, lineHeight = 22.sp, color = AppTextSecondary
        )
        Spacer(Modifier.height(16.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(AppSurfaceVariant, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Text("YOUR TURN", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp, color = AppAccent)
            Spacer(Modifier.height(6.dp))
            Text(GuideStep.SET_SPLIT.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AppTextPrimary)
            Text(GuideStep.SET_SPLIT.hint + ", in Profile.", fontSize = 12.sp, color = AppTextSecondary)
        }
        Spacer(Modifier.height(16.dp))
        if (logged) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { WideButton("Delete it", primary = false, onClick = { finish(true) }) }
                Box(Modifier.weight(1f)) { WideButton("Keep it", primary = true, onClick = { finish(false) }) }
            }
        } else {
            WideButton("Done", primary = true, onClick = { finish(false) })
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "Replay any time from Profile",
            fontSize = 12.sp,
            color = AppTextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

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
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(40.dp)
                    .height(4.dp)
                    .background(Color(0xFF3A3A40), RoundedCornerShape(2.dp))
            )
            Spacer(Modifier.height(18.dp))
            content()
        }
    }
}

/** White like the app's main buttons; the other one is the grey of
 *  "Keep going" on the end-workout popup. */
@Composable
private fun WideButton(text: String, primary: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (primary) Color.White else AppSurfaceVariant)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (primary) Color.Black else AppTextPrimary)
    }
}
