package com.example.workoutlog_androidstudio

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.workoutlog_androidstudio.api.NetworkClient
import com.example.workoutlog_androidstudio.api.SurveyAnswers
import com.example.workoutlog_androidstudio.api.SurveyRequest
import com.example.workoutlog_androidstudio.auth.AuthManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.IOException
import kotlin.math.roundToInt

/**
 * The in-app feedback survey: when to ask, and the answers' trip to the
 * server (which keeps them for the Excel download).
 *
 * When it asks (only workouts finished with End Workout count; past
 * workouts, discarded ones and the guided tour's don't):
 *  - after the 2nd workout;
 *  - "Not now": once more, 3+ workouts and 5+ days later;
 *  - "Not now" again: one last time at workout 10 (or 3 workouts after the
 *    second ask, if that's later); then never on its own;
 *  - "Don't ask again", or any answers sent: never.
 * Profile > Settings > "Take the quick survey" opens it any time until it's
 * been answered. Everything here is per account, like the guide.
 */
object FeedbackSurvey {
    private const val TAG = "FeedbackSurvey"
    private const val K_COUNT = "finished_workouts"
    private const val K_STAGE = "stage"
    private const val K_ASKED_AT = "asked_at_count"
    private const val K_ASKED_MS = "asked_at_ms"
    private const val K_PENDING = "prompt_pending"
    private const val K_QUEUED = "queued_answers"
    private const val SECOND_ASK_WORKOUTS = 3
    private const val SECOND_ASK_DAYS = 5
    private const val LAST_CHANCE_WORKOUT = 10

    /** NONE: never asked. LATER_1..3: "Not now" that many times (3 = no more
     *  asking). NEVER: "Don't ask again". DONE: answers sent or queued. */
    private enum class Stage { NONE, LATER_1, LATER_2, LATER_3, NEVER, DONE }

    enum class Mode { INVITE, FORM }

    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var appContext: Context? = null
    private var prefs: SharedPreferences? = null
    private var accountUid: String? = null
    private var stage = Stage.NONE
    /** The open form came from the invite (not from Settings). */
    private var fromPrompt = false

    /** A finished workout earned an ask: the invite shows next time Home is free. */
    var promptPending by mutableStateOf(false)
        private set
    /** Answers sent (or waiting to send): hides the Settings row. */
    var answered by mutableStateOf(false)
        private set
    /** What's on screen now (null = nothing). */
    var open by mutableStateOf<Mode?>(null)
        private set
    /** "Not now"'s short note above the tab bar. */
    var toastMessage by mutableStateOf<String?>(null)
        private set

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
    }

    /** Loads [uid]'s survey state (null = signed out). */
    fun useAccount(uid: String?) {
        val context = appContext ?: return
        if (uid == accountUid && (uid == null || prefs != null)) return
        accountUid = uid
        open = null
        if (uid == null) {
            prefs = null
            stage = Stage.NONE
            promptPending = false
            answered = false
            return
        }
        val p = context.getSharedPreferences("survey_" + uid.filter { it.isLetterOrDigit() }, Context.MODE_PRIVATE)
        prefs = p
        stage = runCatching { Stage.valueOf(p.getString(K_STAGE, null) ?: "NONE") }.getOrDefault(Stage.NONE)
        answered = stage == Stage.DONE
        promptPending = p.getBoolean(K_PENDING, false) && stage != Stage.DONE && stage != Stage.NEVER
        scope.launch {
            sendQueued()
            // Answered on another phone, or before a reinstall: don't ask again.
            if (!answered) runCatching { NetworkClient.workoutApi.getSurveyStatus() }
                .onSuccess { if (it.answered && accountUid == uid) markDone() }
        }
    }

    /**
     * A workout was finished with End Workout. [previousWorkouts] is how many
     * this account had before it, used only the first time this runs, so
     * people who already had 2+ when the survey shipped are asked now.
     */
    fun onWorkoutFinished(previousWorkouts: Int, duringTour: Boolean) {
        val p = prefs ?: return
        if (duringTour) return
        val count = if (p.contains(K_COUNT)) p.getInt(K_COUNT, 0) + 1 else maxOf(1, previousWorkouts + 1)
        p.edit().putInt(K_COUNT, count).apply()
        if (shouldAsk(count, p)) {
            promptPending = true
            p.edit().putBoolean(K_PENDING, true).apply()
        }
    }

    private fun shouldAsk(count: Int, p: SharedPreferences): Boolean {
        val askedAt = p.getInt(K_ASKED_AT, 0)
        val daysSince = (System.currentTimeMillis() - p.getLong(K_ASKED_MS, 0L)) / 86_400_000L
        return when (stage) {
            Stage.NONE -> count >= 2
            Stage.LATER_1 -> count >= askedAt + SECOND_ASK_WORKOUTS && daysSince >= SECOND_ASK_DAYS
            Stage.LATER_2 -> count >= maxOf(LAST_CHANCE_WORKOUT, askedAt + SECOND_ASK_WORKOUTS)
            else -> false
        }
    }

    private fun setStage(s: Stage) {
        stage = s
        prefs?.edit()?.putString(K_STAGE, s.name)?.apply()
    }

    private fun clearPending() {
        promptPending = false
        prefs?.edit()?.putBoolean(K_PENDING, false)?.apply()
    }

    /** Home is free: slide the invite up. */
    fun showInvite() {
        if (open == null && promptPending) {
            fromPrompt = true
            open = Mode.INVITE
        }
    }

    /** Profile > Settings > Take the quick survey. */
    fun openForm() {
        if (open == null) {
            fromPrompt = false
            open = Mode.FORM
        }
    }

    /** "Sure, let's go": the sheet grows into the form. */
    fun start() {
        clearPending()
        open = Mode.FORM
    }

    /** "Not now" (or the dim area, back, or closing with nothing answered). */
    fun later(fromInvite: Boolean) {
        val wasPrompt = promptPending || fromInvite || fromPrompt
        fromPrompt = false
        clearPending()
        if (!wasPrompt) return // Opened from Settings: no change to the asking.
        val next = when (stage) {
            Stage.NONE -> Stage.LATER_1
            Stage.LATER_1 -> Stage.LATER_2
            Stage.LATER_2 -> Stage.LATER_3
            else -> stage
        }
        setStage(next)
        prefs?.edit()
            ?.putInt(K_ASKED_AT, prefs?.getInt(K_COUNT, 0) ?: 0)
            ?.putLong(K_ASKED_MS, System.currentTimeMillis())
            ?.apply()
        toastMessage = if (next == Stage.LATER_3) "No problem. It's in Profile > Settings if you change your mind."
        else "No problem. I'll ask again in a few workouts."
    }

    fun never() {
        clearPending()
        setStage(Stage.NEVER)
    }

    fun dismissToast() {
        toastMessage = null
    }

    /** The survey finished closing. */
    internal fun closed() {
        open = null
    }

    private fun markDone() {
        clearPending()
        setStage(Stage.DONE)
        answered = true
    }

    enum class SendResult { SENT, QUEUED, FAILED }

    /** Sends the answers. No signal: they're kept on the phone and sent on the next app start. */
    suspend fun submit(request: SurveyRequest): SendResult {
        return try {
            NetworkClient.workoutApi.sendSurvey(request)
            markDone()
            SendResult.SENT
        } catch (e: IOException) {
            prefs?.edit()?.putString(K_QUEUED, json.encodeToString(SurveyRequest.serializer(), request))?.apply()
            markDone()
            SendResult.QUEUED
        } catch (e: Exception) {
            Log.e(TAG, "Couldn't send the survey", e)
            SendResult.FAILED
        }
    }

    private suspend fun sendQueued() {
        val p = prefs ?: return
        val raw = p.getString(K_QUEUED, null) ?: return
        val request = runCatching { json.decodeFromString(SurveyRequest.serializer(), raw) }.getOrNull()
        if (request == null) {
            p.edit().remove(K_QUEUED).apply()
            return
        }
        try {
            NetworkClient.workoutApi.sendSurvey(request)
            p.edit().remove(K_QUEUED).apply()
        } catch (e: IOException) {
            // Still no signal: try again next time.
        } catch (e: Exception) {
            // The server refused it; it won't do better next time.
            Log.e(TAG, "Queued survey refused", e)
            p.edit().remove(K_QUEUED).apply()
        }
    }
}

// ---------------------------------------------------------------------------
// The questions
// ---------------------------------------------------------------------------

private enum class SurveyPage { FREQUENCY, TRACKED, EASE, FEATURES, RECOVERY, PROBLEMS, RECOMMEND, CHANGE, THANKS }

private val FREQUENCY = listOf("1 to 2 times a week", "3 to 4 times a week", "5 or more")
private val TRACKED = listOf("I didn't track", "Notes app or paper", "Another app", "A coach or trainer")
private val EASE = listOf("Getting started", "Logging sets mid-workout", "Finding past workouts", "How the app looks")
private val FEATURES = listOf(
    "Heatmap", "Calendar", "Progress graphs", "Recovery map", "Weekly target",
    "PRs", "Routines", "Quick Start", "Body weight", "Widgets"
)
private const val RECOVERY_MAP = "Recovery map"
private val RECOVERY = listOf("Yes, spot on", "Mostly", "Not really")
private const val NOTHING_WRONG = "Nothing, all smooth"
private val PROBLEMS = listOf(NOTHING_WRONG, "It crashed or froze", "Lost a workout or sets", "Something confused me", "Too many taps")

/** Everything answered so far (Compose state, so the form redraws). */
private class SurveyDraft {
    var frequency by mutableStateOf<String?>(null)
    var tracked by mutableStateOf<String?>(null)
    val ease = mutableStateListOf<Int?>(null, null, null, null)
    val features = mutableStateListOf<String>()
    var recovery by mutableStateOf<String?>(null)
    val problems = mutableStateListOf<String>()
    var problemDetails by mutableStateOf("")
    var recommend by mutableStateOf<Int?>(null)
    var change by mutableStateOf("")
    var followUp by mutableStateOf(true)

    val anything: Boolean
        get() = frequency != null || tracked != null || ease.any { it != null } || features.isNotEmpty() ||
            recovery != null || problems.isNotEmpty() || problemDetails.isNotBlank() || recommend != null || change.isNotBlank()

    /** The questions this person sees: the recovery one only if they use it. */
    val pages: List<SurveyPage>
        get() = SurveyPage.values().filter { it != SurveyPage.THANKS && (it != SurveyPage.RECOVERY || RECOVERY_MAP in features) }

    fun toRequest(finished: Boolean): SurveyRequest {
        val maker = android.os.Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model = android.os.Build.MODEL
        val phone = if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model"
        return SurveyRequest(
            answers = SurveyAnswers(
                trainFrequency = frequency,
                trackedBefore = tracked,
                easeGettingStarted = ease[0],
                easeLogging = ease[1],
                easeFindingWorkouts = ease[2],
                easeLooks = ease[3],
                featuresUsed = FEATURES.filter { it in features },
                recoveryMap = recovery.takeIf { RECOVERY_MAP in features },
                problems = PROBLEMS.filter { it in problems },
                problemDetails = problemDetails.trim().ifEmpty { null }.takeIf { problems.any { it != NOTHING_WRONG } },
                recommend = recommend,
                changeOrAdd = change.trim().ifEmpty { null },
                followUp = followUp
            ),
            finished = finished,
            appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            device = "$phone · Android ${android.os.Build.VERSION.RELEASE}"
        )
    }
}

// ---------------------------------------------------------------------------
// The sheet that becomes the form
// ---------------------------------------------------------------------------

/**
 * The survey on screen: the invite is a bottom sheet (the same look and
 * motion as AppBottomSheet); "Sure, let's go" grows that same sheet into a
 * full-screen form, one question per screen. Draw it once, above everything,
 * in MainActivity.
 */
@Composable
fun FeedbackSurveyHost() {
    val mode = FeedbackSurvey.open ?: return
    val draft = remember { SurveyDraft() }
    var closing by remember { mutableStateOf(false) }
    var askStop by remember { mutableStateOf(false) }
    val form = mode == FeedbackSurvey.Mode.FORM

    fun close(after: () -> Unit = {}) {
        if (closing) return
        after()
        closing = true
    }
    fun backOrClose(onThanks: Boolean) {
        when {
            !form -> close { FeedbackSurvey.later(fromInvite = true) }
            onThanks -> close()
            draft.anything -> askStop = true
            else -> close { FeedbackSurvey.later(fromInvite = false) }
        }
    }
    var onThanks by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = { backOrClose(onThanks) },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val fullHeight = constraints.maxHeight.toFloat()
            var inviteHeight by remember { mutableIntStateOf(0) }
            val top = remember { Animatable(fullHeight) }
            val scrim = remember { Animatable(0f) }

            LaunchedEffect(form, inviteHeight, closing) {
                val target = when {
                    closing -> fullHeight
                    form -> 0f
                    inviteHeight == 0 -> fullHeight
                    else -> fullHeight - inviteHeight
                }
                launch { scrim.animateTo(if (closing) 0f else 1f, tween(if (closing) 200 else 260)) }
                top.animateTo(
                    target,
                    tween(durationMillis = if (closing) 260 else if (form) 420 else 340, easing = FastOutSlowInEasing)
                )
                if (closing) FeedbackSurvey.closed()
            }

            // The dim behind, like every sheet in the app.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = scrim.value }
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { if (!form) backOrClose(false) }
                    )
            )

            val corner by animateDpAsState(if (form) 0.dp else 24.dp, tween(420, easing = FastOutSlowInEasing), label = "surveyCorner")
            val fill by animateColorAsState(if (form) AppBackground else AppSurface, tween(420), label = "surveyFill")
            val inviteAlpha by animateFloatAsState(if (form) 0f else 1f, tween(150), label = "inviteAlpha")
            val formAlpha by animateFloatAsState(if (form) 1f else 0f, tween(220, delayMillis = 120), label = "formAlpha")
            val heightDp = with(LocalDensity.current) { fullHeight.toDp() }

            Box(
                modifier = Modifier
                    .offset { IntOffset(0, top.value.roundToInt()) }
                    .fillMaxWidth()
                    .height(heightDp)
                    .background(fill, RoundedCornerShape(topStart = corner, topEnd = corner))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
            ) {
                if (inviteAlpha > 0f) {
                    SurveyInvite(
                        modifier = Modifier
                            .onSizeChanged { inviteHeight = it.height }
                            .graphicsLayer { alpha = inviteAlpha },
                        onStart = { FeedbackSurvey.start() },
                        onLater = { close { FeedbackSurvey.later(fromInvite = true) } },
                        onNever = { close { FeedbackSurvey.never() } }
                    )
                }
                if (form) {
                    SurveyForm(
                        draft = draft,
                        modifier = Modifier.graphicsLayer { alpha = formAlpha },
                        onClose = { thanks -> backOrClose(thanks) },
                        onThanksChanged = { onThanks = it },
                        onDone = { close() }
                    )
                }
            }
        }

        if (askStop) {
            StopHerePopup(
                onKeepGoing = { askStop = false },
                onSendAndClose = {
                    askStop = false
                    close()
                    val request = draft.toRequest(finished = false)
                    // Sent in the background; the form is already closing.
                    CoroutineScope(Dispatchers.IO).launch { FeedbackSurvey.submit(request) }
                }
            )
        }
    }
}

@Composable
private fun SurveyInvite(modifier: Modifier, onStart: () -> Unit, onLater: () -> Unit, onNever: () -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 6.dp, bottom = 14.dp)
                .width(40.dp)
                .height(4.dp)
                .background(AppBorder, RoundedCornerShape(50))
        )
        Text("QUICK QUESTION", style = MaterialTheme.typography.labelSmall, color = AppAccent)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            "Got a minute to help shape TrainLog?",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = AppTextPrimary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            "Quick taps on what's working and what isn't. It goes straight to the person building the app.",
            style = MaterialTheme.typography.bodyMedium,
            color = AppTextSecondary
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InviteStat("~1 min", "TIME", Modifier.weight(1f))
            InviteStat("8", "QUESTIONS", Modifier.weight(1f))
            InviteStat("Taps", "MOSTLY", Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(18.dp))
        Button(
            onClick = onStart,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
        ) { Text("Sure, let's go", fontWeight = FontWeight.SemiBold) }
        Spacer(modifier = Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onLater, modifier = Modifier.weight(1f)) { Text("Not now", color = AppTextSecondary) }
            TextButton(onClick = onNever, modifier = Modifier.weight(1f)) { Text("Don't ask again", color = AppTextMuted) }
        }
        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun InviteStat(value: String, label: String, modifier: Modifier) {
    Column(
        modifier = modifier
            .background(AppSurfaceVariant, RoundedCornerShape(12.dp))
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = AppTextPrimary, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = AppTextMuted)
    }
}

@Composable
private fun SurveyForm(
    draft: SurveyDraft,
    modifier: Modifier,
    onClose: (onThanks: Boolean) -> Unit,
    onThanksChanged: (Boolean) -> Unit,
    onDone: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf(SurveyPage.FREQUENCY) }
    var forward by remember { mutableStateOf(true) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var queued by remember { mutableStateOf(false) }
    val pages = draft.pages
    val index = pages.indexOf(page).let { if (it < 0) pages.size else it }

    fun goTo(next: SurveyPage, isForward: Boolean) {
        forward = isForward
        error = null
        page = next
        onThanksChanged(next == SurveyPage.THANKS)
    }
    fun send() {
        if (sending) return
        sending = true
        scope.launch {
            when (FeedbackSurvey.submit(draft.toRequest(finished = true))) {
                FeedbackSurvey.SendResult.SENT -> goTo(SurveyPage.THANKS, true)
                FeedbackSurvey.SendResult.QUEUED -> { queued = true; goTo(SurveyPage.THANKS, true) }
                FeedbackSurvey.SendResult.FAILED -> error = "Couldn't send. Check your connection and try again."
            }
            sending = false
        }
    }
    fun next() {
        if (page == SurveyPage.CHANGE) send()
        else pages.getOrNull(index + 1)?.let { goTo(it, true) }
    }
    fun back() {
        pages.getOrNull(index - 1)?.let { goTo(it, false) }
    }
    /** Single-choice answers move on by themselves, once the tap has shown. */
    fun pickAndGo(set: () -> Unit) {
        set()
        val from = page
        scope.launch {
            delay(250)
            if (page == from) next()
        }
    }

    BackHandler(enabled = page != SurveyPage.FREQUENCY && page != SurveyPage.THANKS) { back() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Close, progress, count
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { onClose(page == SurveyPage.THANKS) }, enabled = page != SurveyPage.THANKS) {
                if (page != SurveyPage.THANKS) Icon(Icons.Filled.Close, contentDescription = "Close survey", tint = AppTextPrimary)
            }
            Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                pages.forEachIndexed { i, _ ->
                    val filled by animateFloatAsState(if (i < index || page == SurveyPage.THANKS) 1f else 0f, tween(300), label = "seg$i")
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(AppSurfaceVariant)
                    ) {
                        Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(filled).background(AppAccent))
                    }
                }
            }
            Text(
                text = if (page == SurveyPage.THANKS) "" else "${index + 1}/${pages.size}",
                style = MaterialTheme.typography.labelMedium,
                color = AppTextMuted,
                textAlign = TextAlign.End,
                modifier = Modifier.width(36.dp)
            )
        }

        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val spec = tween<IntOffset>(380, easing = FastOutSlowInEasing)
                if (forward) {
                    (slideInHorizontally(spec) { it } + fadeIn(tween(300))) togetherWith
                        (slideOutHorizontally(spec) { -it * 3 / 10 } + fadeOut(tween(250)))
                } else {
                    (slideInHorizontally(spec) { -it * 3 / 10 } + fadeIn(tween(300))) togetherWith
                        (slideOutHorizontally(spec) { it } + fadeOut(tween(250)))
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "surveyPage"
        ) { shown ->
            val number = pages.indexOf(shown) + 1
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                if (shown == SurveyPage.THANKS) {
                    ThanksPage(queued)
                    return@Column
                }
                Text("QUESTION $number OF ${pages.size}", style = MaterialTheme.typography.labelMedium, color = AppAccent)
                when (shown) {
                    SurveyPage.FREQUENCY -> {
                        QuestionTitle("How often do you work out?", "Most weeks, roughly.")
                        FREQUENCY.forEach { o -> ChoiceTile(o, draft.frequency == o) { pickAndGo { draft.frequency = o } } }
                    }
                    SurveyPage.TRACKED -> {
                        QuestionTitle("Before TrainLog, how did you track workouts?", null)
                        TRACKED.forEach { o -> ChoiceTile(o, draft.tracked == o) { pickAndGo { draft.tracked = o } } }
                    }
                    SurveyPage.EASE -> {
                        QuestionTitle("How easy has it been so far?", "1 is hard, 5 is easy. Tap what you can.")
                        EASE.forEachIndexed { row, label ->
                            Text(label, style = MaterialTheme.typography.titleSmall, color = AppTextPrimary)
                            Spacer(modifier = Modifier.height(8.dp))
                            NumberRow((1..5).toList(), draft.ease[row]) { v -> draft.ease[row] = if (draft.ease[row] == v) null else v }
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                        ScaleEnds("1 = hard", "5 = easy")
                    }
                    SurveyPage.FEATURES -> {
                        QuestionTitle("Which of these do you actually use?", "Tick all that apply.")
                        Chips(FEATURES, draft.features) { o ->
                            if (o in draft.features) draft.features.remove(o) else draft.features.add(o)
                        }
                    }
                    SurveyPage.RECOVERY -> {
                        QuestionTitle("Does the recovery map feel right?", null)
                        RECOVERY.forEach { o -> ChoiceTile(o, draft.recovery == o) { pickAndGo { draft.recovery = o } } }
                    }
                    SurveyPage.PROBLEMS -> {
                        QuestionTitle("Did anything go wrong?", "Tick any that happened.")
                        Chips(PROBLEMS, draft.problems) { o ->
                            when {
                                o in draft.problems -> draft.problems.remove(o)
                                o == NOTHING_WRONG -> { draft.problems.clear(); draft.problems.add(o) }
                                else -> { draft.problems.remove(NOTHING_WRONG); draft.problems.add(o) }
                            }
                        }
                        AnimatedVisibility(
                            visible = draft.problems.any { it != NOTHING_WRONG },
                            enter = expandVertically(tween(300)) + fadeIn(tween(300)),
                            exit = shrinkVertically(tween(250)) + fadeOut(tween(200))
                        ) {
                            Column {
                                Spacer(modifier = Modifier.height(20.dp))
                                Text("WHAT HAPPENED?", style = MaterialTheme.typography.labelMedium, color = AppTextMuted)
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = draft.problemDetails,
                                    onValueChange = { draft.problemDetails = it.take(2000) },
                                    placeholder = { Text("Which screen, and what were you doing?", color = AppTextMuted) },
                                    minLines = 3,
                                    maxLines = 6,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = appTextFieldColors()
                                )
                            }
                        }
                    }
                    SurveyPage.RECOMMEND -> {
                        QuestionTitle("How likely are you to recommend TrainLog to a friend?", null)
                        NumberRow((0..5).toList(), draft.recommend) { v -> pickAndGo { draft.recommend = v } }
                        Spacer(modifier = Modifier.height(8.dp))
                        NumberRow((6..10).toList() + listOf(-1), draft.recommend) { v -> pickAndGo { draft.recommend = v } }
                        Spacer(modifier = Modifier.height(10.dp))
                        ScaleEnds("0 = not at all", "10 = definitely")
                    }
                    SurveyPage.CHANGE -> {
                        QuestionTitle("What's one thing you'd change or add?", "Optional. A sentence is plenty.")
                        OutlinedTextField(
                            value = draft.change,
                            onValueChange = { draft.change = it.take(2000) },
                            placeholder = { Text("Anything at all", color = AppTextMuted) },
                            minLines = 4,
                            maxLines = 8,
                            modifier = Modifier.fillMaxWidth(),
                            colors = appTextFieldColors()
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        FollowUpTick(draft.followUp) { draft.followUp = !draft.followUp }
                    }
                    SurveyPage.THANKS -> Unit
                }
                error?.let {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = AppDanger)
                }
            }
        }

        // Back / Skip / Continue / Send / Done
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (page == SurveyPage.THANKS) {
                Spacer(modifier = Modifier.width(8.dp))
                WhiteButton("Done", Modifier.weight(1f), onClick = onDone)
                return@Row
            }
            val backAlpha by animateFloatAsState(if (index > 0) 1f else 0f, tween(200), label = "backAlpha")
            TextButton(
                onClick = { back() },
                enabled = index > 0,
                modifier = Modifier.height(52.dp).graphicsLayer { alpha = backAlpha }
            ) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, tint = AppTextSecondary, modifier = Modifier.size(20.dp))
                Text("Back", color = AppTextSecondary)
            }
            val oneTap = page == SurveyPage.FREQUENCY || page == SurveyPage.TRACKED ||
                page == SurveyPage.RECOVERY || page == SurveyPage.RECOMMEND
            if (oneTap) {
                TextButton(onClick = { next() }, modifier = Modifier.weight(1f).height(52.dp)) {
                    Text("Skip", color = AppTextSecondary)
                }
            } else {
                WhiteButton(
                    text = if (page == SurveyPage.CHANGE) "Send" else "Continue",
                    modifier = Modifier.weight(1f),
                    loading = sending,
                    onClick = { next() }
                )
            }
        }
    }
}

@Composable
private fun QuestionTitle(title: String, subtitle: String?) {
    Spacer(modifier = Modifier.height(6.dp))
    Text(title, style = MaterialTheme.typography.headlineSmall, color = AppTextPrimary)
    Spacer(modifier = Modifier.height(4.dp))
    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = AppTextSecondary)
    Spacer(modifier = Modifier.height(if (subtitle != null) 20.dp else 16.dp))
}

/** A big tappable answer; fills orange when picked. */
@Composable
private fun ChoiceTile(text: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) AppAccent else AppSurface, tween(120), label = "tileBg")
    val fg by animateColorAsState(if (selected) AppOnAccent else AppTextPrimary, tween(120), label = "tileFg")
    Row(
        modifier = Modifier
            .padding(bottom = 10.dp)
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(1.dp, if (selected) AppAccent else AppBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = fg, modifier = Modifier.weight(1f))
        Box(
            modifier = Modifier
                .size(20.dp)
                .border(2.dp, if (selected) AppOnAccent else AppTextMuted, CircleShape)
                .padding(5.dp)
                .background(if (selected) AppOnAccent else Color.Transparent, CircleShape)
        )
    }
}

/** A row of number buttons (1-5, or the 0-10 scale in two rows). -1 is an empty slot. */
@Composable
private fun NumberRow(values: List<Int>, selected: Int?, onPick: (Int) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        values.forEach { v ->
            if (v < 0) {
                Spacer(modifier = Modifier.weight(1f))
                return@forEach
            }
            val on = selected == v
            val bg by animateColorAsState(if (on) AppAccent else AppSurfaceVariant, tween(120), label = "num$v")
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(bg)
                    .clickable { onPick(v) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    v.toString(),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (on) AppOnAccent else AppTextSecondary
                )
            }
        }
    }
}

@Composable
private fun ScaleEnds(left: String, right: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(left, style = MaterialTheme.typography.bodySmall, color = AppTextMuted)
        Text(right, style = MaterialTheme.typography.bodySmall, color = AppTextMuted)
    }
}

/** The same chips as Send feedback's Bug / Idea / Other. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(options: List<String>, picked: List<String>, onToggle: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            val on = o in picked
            val bg by animateColorAsState(if (on) AppAccent else AppSurfaceVariant, tween(120), label = "chip$o")
            Text(
                text = o,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                color = if (on) AppOnAccent else AppTextSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(bg)
                    .clickable { onToggle(o) }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun FollowUpTick(checked: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onToggle).padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 1.dp)
                .size(18.dp)
                .background(if (checked) AppAccent else Color.Transparent, RoundedCornerShape(5.dp))
                .then(if (checked) Modifier else Modifier.border(1.5.dp, AppBorder, RoundedCornerShape(5.dp))),
            contentAlignment = Alignment.Center
        ) {
            if (checked) Icon(Icons.Filled.Check, contentDescription = null, tint = AppOnAccent, modifier = Modifier.size(14.dp))
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text("You can email me about my answers", style = MaterialTheme.typography.bodyMedium, color = AppTextPrimary)
            Text(
                AuthManager.currentEmail?.let { "At $it" } ?: "Uses the email on your account",
                style = MaterialTheme.typography.bodySmall,
                color = AppTextMuted
            )
        }
    }
}

@Composable
private fun WhiteButton(text: String, modifier: Modifier, loading: Boolean = false, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = !loading,
        modifier = modifier.height(52.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.White,
            contentColor = Color.Black,
            disabledContainerColor = Color.White.copy(alpha = 0.35f),
            disabledContentColor = Color.Black
        )
    ) {
        if (loading) CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        else Text(text, fontWeight = FontWeight.SemiBold)
    }
}

/** A circle draws itself, then a tick, then the words rise in. */
@Composable
private fun ThanksPage(queued: Boolean) {
    val circle = remember { Animatable(0f) }
    val tick = remember { Animatable(0f) }
    val words = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(150)
        circle.animateTo(1f, tween(600, easing = FastOutSlowInEasing))
        launch { words.animateTo(1f, tween(350)) }
        tick.animateTo(1f, tween(350, easing = FastOutSlowInEasing))
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 80.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Canvas(modifier = Modifier.size(96.dp)) {
            val strokeWidth = 5.dp.toPx()
            drawArc(
                color = AppAccent,
                startAngle = -90f,
                sweepAngle = 360f * circle.value,
                useCenter = false,
                topLeft = Offset(strokeWidth / 2, strokeWidth / 2),
                size = androidx.compose.ui.geometry.Size(size.width - strokeWidth, size.height - strokeWidth),
                style = Stroke(width = strokeWidth)
            )
            val path = Path().apply {
                moveTo(size.width * 0.31f, size.height * 0.52f)
                lineTo(size.width * 0.44f, size.height * 0.65f)
                lineTo(size.width * 0.70f, size.height * 0.37f)
            }
            val measure = PathMeasure().apply { setPath(path, false) }
            val partial = Path()
            measure.getSegment(0f, measure.length * tick.value, partial, true)
            drawPath(partial, AppAccent, style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        Spacer(modifier = Modifier.height(22.dp))
        Column(
            modifier = Modifier.graphicsLayer {
                alpha = words.value
                translationY = (1f - words.value) * 10.dp.toPx()
            },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Thanks, that really helps", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = AppTextPrimary)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                if (queued) "No signal right now, so your answers are saved on this phone and will send on their own."
                else "Your answers went straight to the person building TrainLog.",
                style = MaterialTheme.typography.bodyMedium,
                color = AppTextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(280.dp)
            )
        }
    }
}

/** The X with answers given: the app's centre pop-up. */
@Composable
private fun StopHerePopup(onKeepGoing: () -> Unit, onSendAndClose: () -> Unit) {
    AppCenterPopup(onDismissRequest = onKeepGoing) {
        Column(
            modifier = Modifier
                .width(300.dp)
                .background(AppSurface, RoundedCornerShape(20.dp))
                .padding(20.dp)
        ) {
            Text("Stop here?", style = MaterialTheme.typography.titleLarge, color = AppTextPrimary)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "What you've answered so far still gets sent, and you won't be asked again.",
                style = MaterialTheme.typography.bodyMedium,
                color = AppTextSecondary
            )
            Spacer(modifier = Modifier.height(18.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { close(onKeepGoing) },
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(13.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AppSurfaceVariant, contentColor = AppTextPrimary)
                ) { Text("Keep going", fontWeight = FontWeight.SemiBold) }
                Button(
                    onClick = { close(onSendAndClose) },
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(13.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
                ) { Text("Send and close", fontWeight = FontWeight.SemiBold, maxLines = 1) }
            }
        }
    }
}
