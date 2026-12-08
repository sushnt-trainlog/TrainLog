package com.example.workoutlog_androidstudio

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.workoutlog_androidstudio.api.ExerciseResponse
import com.example.workoutlog_androidstudio.api.NetworkClient
import com.example.workoutlog_androidstudio.api.WorkoutTemplateSummaryResponse
import com.example.workoutlog_androidstudio.auth.AuthManager
import com.example.workoutlog_androidstudio.auth.LoginScreen
import com.example.workoutlog_androidstudio.auth.VerifyEmailScreen
import com.example.workoutlog_androidstudio.home.HomeScreen
import com.example.workoutlog_androidstudio.onboarding.AppTour
import com.example.workoutlog_androidstudio.onboarding.GuideStep
import com.example.workoutlog_androidstudio.onboarding.GuideStore
import com.example.workoutlog_androidstudio.onboarding.GuideTip
import com.example.workoutlog_androidstudio.onboarding.GuideTipOverlay
import com.example.workoutlog_androidstudio.onboarding.OnboardingScreen
import com.example.workoutlog_androidstudio.onboarding.StartupStatus
import com.example.workoutlog_androidstudio.onboarding.TourOfferSheet
import com.example.workoutlog_androidstudio.onboarding.TourDoneSheet
import com.example.workoutlog_androidstudio.onboarding.TourHost
import com.example.workoutlog_androidstudio.onboarding.TourLayer
import com.example.workoutlog_androidstudio.onboarding.TourStep
import com.example.workoutlog_androidstudio.onboarding.WelcomeCards
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** The three bottom-nav destinations. Kept as an enum rather than a Boolean
 *  so tabs can keep being added later without renaming anything. */
private enum class MainTab { HOME, WORKOUTS, PROGRESS, PROFILE }

/** Every screen reached via a chevron rather than the bottom tab bar - kept
 *  on their own back stack (see [MainActivity]'s `screenStack`) instead of
 *  each having its own independent on/off flag, so "back" always returns to
 *  whichever screen actually opened it (e.g. All Workouts -> a workout's
 *  detail -> back lands on All Workouts, not Home) instead of to one
 *  hardcoded screen. */
private sealed class Screen {
    object Calendar : Screen()
    object Targets : Screen()
    object Weight : Screen()
    object AllWorkouts : Screen()
    data class WorkoutDetail(val workout: WorkoutSummary) : Screen()
    data class TemplateDetail(val template: WorkoutTemplateSummaryResponse) : Screen()
    data class ExerciseHistory(val exerciseId: Int, val exerciseName: String) : Screen()
    object TrainingPlan : Screen()
    object AccountDetails : Screen()

    /** A short text form of this screen (ids only, never whole objects), so
     *  the open screens can be saved when Android recreates the activity
     *  (dark mode, language, font size, or the app killed in the
     *  background) and brought back afterwards. */
    fun encode(): String = when (this) {
        Calendar -> "calendar"
        Targets -> "targets"
        Weight -> "weight"
        AllWorkouts -> "all_workouts"
        TrainingPlan -> "training_plan"
        AccountDetails -> "account_details"
        is WorkoutDetail -> "workout:${workout.id}"
        is TemplateDetail -> "template:${template.id}"
        is ExerciseHistory -> "history:$exerciseId:$exerciseName"
    }

    companion object {
        /** The reverse of [encode], looking workouts and templates back up in
         *  the saved copies. Null when the thing it pointed at is gone (e.g.
         *  that workout was deleted), so that screen is just left out. */
        fun decode(text: String): Screen? {
            val parts = text.split(":", limit = 3)
            return when (parts[0]) {
                "calendar" -> Calendar
                "targets" -> Targets
                "weight" -> Weight
                "all_workouts" -> AllWorkouts
                "training_plan" -> TrainingPlan
                "account_details" -> AccountDetails
                "workout" -> parts.getOrNull(1)?.toIntOrNull()?.let { id ->
                    AppDataCache.workoutSummaries?.firstOrNull { it.id == id }?.let { WorkoutDetail(it) }
                }
                "template" -> parts.getOrNull(1)?.toIntOrNull()?.let { id ->
                    AppDataCache.templates?.firstOrNull { it.id == id }?.let { TemplateDetail(it) }
                }
                "history" -> parts.getOrNull(1)?.toIntOrNull()?.let { id -> ExerciseHistory(id, parts.getOrNull(2).orEmpty()) }
                else -> null
            }
        }

        /** Saves the whole back stack as a list of [encode]d strings. */
        val StackSaver = listSaver<List<Screen>, String>(
            save = { stack -> stack.map { it.encode() } },
            restore = { saved -> saved.mapNotNull { decode(it) } }
        )
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Brings back a workout that was still in progress if Android killed
        // the app (it's saved on the phone with every change).
        Units.init(this)
        ActiveWorkoutState.init(this)
        // The training plan + gym reminder (Profile -> Training plan). Re-arming
        // here is cheap and makes sure the next reminder is always scheduled.
        TrainingPlanStore.init(this)
        // Your data as saved on the phone (shown instantly, works offline),
        // and any finished workout still waiting to upload - sent now if
        // there's signal, otherwise as soon as there is.
        AppDataCache.init(this)
        BodyFigureStore.init(this)
        GuideStore.init(this)
        if (PendingWorkoutStore.mine.isNotEmpty()) OfflineSync.schedule(this)
        WorkoutNamer.init(this)
        GymReminderScheduler.reschedule(this)
        WeightReminderStore.init(this)
        WeightReminderScheduler.reschedule(this)
        enableEdgeToEdge()
        // Notifications are asked for after sign-in, from a screen that says
        // why (NotificationPrimerScreen), not the moment the app opens.
        handleIntent(intent)
        setContent {
            WorkoutLogTheme {
                // Signing out - or a login that's expired or been revoked -
                // wipes everything tied to the previous account: cached data,
                // any workout in progress, and its ongoing notification.
                LaunchedEffect(AuthManager.isSignedIn, AuthManager.needsEmailVerification) {
                    // The guide's progress belongs to the signed-in account.
                    GuideStore.useAccount(
                        if (AuthManager.isSignedIn) com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid else null
                    )
                    if (!AuthManager.isSignedIn) {
                        AppDataCache.clear()
                        TrainingPlanStore.clear(this@MainActivity)
                        ActiveWorkoutState.end()
                        ActiveWorkoutNotificationService.stop(this@MainActivity)
                    } else if (!AuthManager.needsEmailVerification) {
                        // Signed in (or the app opened while signed in): bring
                        // back the training plan saved to this account, or
                        // upload a change made while offline.
                        TrainingPlanStore.syncWithServer(this@MainActivity)
                    }
                }
                // Nothing else in the app is reachable until someone is
                // signed in; this also drops all the screens below (and
                // their remembered state) when they sign out.
                if (!AuthManager.isSignedIn) {
                    LoginScreen()
                    return@WorkoutLogTheme
                }
                // An email account has to confirm its address (the link
                // Firebase emailed) before anything loads - the server
                // refuses unverified accounts anyway.
                if (AuthManager.needsEmailVerification) {
                    VerifyEmailScreen()
                    return@WorkoutLogTheme
                }

                // A brand-new account fills in its details (name, age,
                // height, weight...) once before the app opens. The server
                // says which: a new account's placeholder profile comes back
                // with onboardingComplete = false.
                var startupAttempt by remember { mutableStateOf(0) }
                var startupFailed by remember { mutableStateOf(false) }
                var startupProfile by remember { mutableStateOf(AppDataCache.profile) }
                var onboardingDone by remember { mutableStateOf(AppDataCache.profile?.onboardingComplete) }
                LaunchedEffect(startupAttempt) {
                    if (onboardingDone != null) return@LaunchedEffect
                    startupFailed = false
                    try {
                        val loaded = AppDataCache.loadProfile()
                        startupProfile = loaded
                        onboardingDone = loaded.onboardingComplete
                    } catch (e: Exception) {
                        startupFailed = true
                    }
                }
                if (onboardingDone != true) {
                    val profileForOnboarding = startupProfile
                    if (onboardingDone == false && profileForOnboarding != null) {
                        if (!GuideStore.introSeen) {
                            // A brand-new account: what the app does first,
                            // then the personal-details questions.
                            WelcomeCards(onDone = { GuideStore.finishIntro() })
                        } else {
                            OnboardingScreen(initial = profileForOnboarding, onFinished = {
                                // Then into the app, with the checklist and tips.
                                GuideStore.startForNewUser()
                                onboardingDone = true
                            })
                        }
                    } else {
                        StartupStatus(failed = startupFailed, onRetry = { startupAttempt++ })
                    }
                    return@WorkoutLogTheme
                }

                // Notifications: asked once, after sign-in and onboarding,
                // with the reasons first - never in the middle of a workout.
                var showNotificationPrimer by remember {
                    mutableStateOf(NotificationPrimerStore.shouldShow(this@MainActivity) && ActiveWorkoutState.workout == null)
                }
                if (showNotificationPrimer) {
                    NotificationPrimerScreen(onFinished = { showNotificationPrimer = false })
                    return@WorkoutLogTheme
                }

                // Accounts from before sex was asked in onboarding: ask once
                // (not mid-workout). It sets the body map figure.
                var sexPromptLater by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                val needsSex = AppDataCache.profile?.let { it.onboardingComplete && it.sex == null } == true
                SexPromptSheet(
                    visible = needsSex && !sexPromptLater && ActiveWorkoutState.workout == null,
                    onLater = { sexPromptLater = true }
                )

                // Every exercise a just-started template workout should open
                // with - set right before ActiveWorkoutState.start(...),
                // cleared once consumed (or when a plain empty workout is
                // started instead).
                var pendingPrefillExercises by remember { mutableStateOf<List<ExerciseResponse>>(emptyList()) }
                fun endActiveWorkout() {
                    ActiveWorkoutState.end()
                    pendingPrefillExercises = emptyList()
                }
                // Starts/stops the ongoing notification (ActiveWorkoutNotificationService)
                // in lockstep with there being an active workout at all - so it survives
                // minimizing exactly like ActiveWorkoutScreen itself does, and only ever
                // goes away once the workout truly ends.
                LaunchedEffect(ActiveWorkoutState.workout != null, ActiveWorkoutState.isPast) {
                    // A past workout has no running clock - no ongoing notification.
                    if (ActiveWorkoutState.workout != null && !ActiveWorkoutState.isPast) {
                        ActiveWorkoutNotificationService.start(this@MainActivity)
                    } else {
                        ActiveWorkoutNotificationService.stop(this@MainActivity)
                    }
                }
                // The back stack of chevron-reached screens currently open, e.g.
                // [AllWorkouts, WorkoutDetail(x)] once you've opened All Workouts
                // and then tapped into one of its rows - only the last (top)
                // entry is ever drawn, and popping it (via a screen's back
                // chevron) reveals whichever one was under it, exactly like a
                // real navigation stack. Empty means none of these are open, so
                // the tab view underneath shows through on its own.
                // Saved (as ids) so a recreated activity - dark mode, language,
                // font size, or Android killing the app in the background -
                // reopens the same screens instead of dropping back to Home.
                var screenStack by rememberSaveable(stateSaver = Screen.StackSaver) { mutableStateOf<List<Screen>>(emptyList()) }
                // Keeps each open screen's own saved state (calendar month,
                // list scroll, half-typed edits) while another screen is on
                // top of it, so going back returns to it exactly as it was.
                val screenStates = rememberSaveableStateHolder()
                fun stackKey(depth: Int, screen: Screen) = "$depth|${screen.encode()}"
                fun push(screen: Screen) { screenStack = screenStack + screen }
                fun pop() {
                    screenStack.lastOrNull()?.let { screenStates.removeState(stackKey(screenStack.size, it)) }
                    screenStack = screenStack.dropLast(1)
                }
                fun clearStack() {
                    screenStack.forEachIndexed { i, screen -> screenStates.removeState(stackKey(i + 1, screen)) }
                    screenStack = emptyList()
                }
                // Which bottom-nav tab is showing. All three tab screens stay
                // composed at all times (see the Box below) - only this flag
                // changes - so switching tabs never tears down and re-fetches any
                // of their data the way flipping an if/else branch used to.
                var selectedTab by rememberSaveable { mutableStateOf(MainTab.HOME) }
                val coroutineScope = rememberCoroutineScope()

                // Starts today's planned workout (from Home's "Today" button or a
                // gym reminder's "Start workout"): from the template linked to that
                // split day, pre-filled with its exercises, or an empty workout
                // named after the day if none is linked. If a workout is already
                // going, just brings it to the front.
                suspend fun startPlannedWorkout(label: String) {
                    if (ActiveWorkoutState.workout != null) {
                        ActiveWorkoutState.isMinimized = false
                        return
                    }
                    try {
                        val templates = runCatching { AppDataCache.loadTemplates() }.getOrDefault(emptyList())
                        val templateId = TrainingPlanStore.plan?.templateIdFor(label, templates)
                        val template = templateId?.let { id -> runCatching { AppDataCache.loadTemplateDetail(id) }.getOrNull() }
                        val started = startWorkoutAnywhere(template?.name ?: plannedWorkoutName(label))
                        pendingPrefillExercises = template?.exercises ?: emptyList()
                        clearStack()
                        ActiveWorkoutState.start(started)
                    } catch (e: Exception) {
                        Log.e("StartWorkout", "Failed to start planned workout", e)
                    }
                }
                // ---- Log a past workout (see PastWorkout.kt) ----
                var showPastSheet by remember { mutableStateOf(false) }
                var pastSheetDate by remember { mutableStateOf<java.time.LocalDate?>(null) }
                // "Saved to Wed 22 Oct" after a past workout is saved.
                var pastSavedMessage by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(pastSavedMessage) {
                    if (pastSavedMessage != null) {
                        kotlinx.coroutines.delay(2800)
                        pastSavedMessage = null
                    }
                }
                fun openPastSheet(date: java.time.LocalDate?) {
                    if (ActiveWorkoutState.workout != null) {
                        // One workout at a time - bring the open one back.
                        ActiveWorkoutState.isMinimized = false
                        return
                    }
                    pastSheetDate = date
                    showPastSheet = true
                }
                // Starts a past workout: from the split day's template (its
                // exercises filled in) or empty, then opens it with no timer.
                suspend fun startPastWorkout(startMillis: Long, minutes: Int, day: String?) {
                    if (ActiveWorkoutState.workout != null) return
                    try {
                        val template = day?.let { label ->
                            val templates = runCatching { AppDataCache.loadTemplates() }.getOrDefault(emptyList())
                            TrainingPlanStore.plan?.templateIdFor(label, templates)
                                ?.let { id -> runCatching { AppDataCache.loadTemplateDetail(id) }.getOrNull() }
                        }
                        val name = template?.name ?: day?.let { plannedWorkoutName(it) } ?: DEFAULT_WORKOUT_NAME
                        val started = startWorkoutAnywhere(name)
                        pendingPrefillExercises = template?.exercises ?: emptyList()
                        clearStack()
                        ActiveWorkoutState.startPast(started, startMillis, minutes)
                    } catch (e: Exception) {
                        Log.e("PastWorkout", "Couldn't start a past workout", e)
                        android.widget.Toast.makeText(
                            this@MainActivity,
                            "Couldn't reach the server. Try again when you're online.",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }

                LaunchedEffect(TrainingPlanStore.pendingStartPlanLabel) {
                    val label = TrainingPlanStore.pendingStartPlanLabel ?: return@LaunchedEffect
                    TrainingPlanStore.pendingStartPlanLabel = null
                    startPlannedWorkout(label)
                }

                // System back button. Handlers registered later win, so the
                // order below is lowest to highest priority: a root tab other
                // than Home goes back to Home, an open chevron screen pops
                // the stack, and a full-screen active workout is minimized
                // (never discarded) before anything underneath it.
                BackHandler(enabled = selectedTab != MainTab.HOME) { selectedTab = MainTab.HOME }
                BackHandler(enabled = screenStack.isNotEmpty()) { pop() }
                BackHandler(enabled = ActiveWorkoutState.workout != null && !ActiveWorkoutState.isMinimized) {
                    ActiveWorkoutState.isMinimized = true
                }

                // An empty workout, the same as Home's Start Empty Workout.
                fun startEmptyWorkout() {
                    coroutineScope.launch {
                        if (ActiveWorkoutState.workout != null) {
                            ActiveWorkoutState.isMinimized = false
                            return@launch
                        }
                        try {
                            val started = startWorkoutAnywhere(DEFAULT_WORKOUT_NAME)
                            pendingPrefillExercises = emptyList()
                            ActiveWorkoutState.start(started)
                        } catch (e: Exception) {
                            Log.e("StartWorkout", "Failed to start workout", e)
                        }
                    }
                }

                // The guided tour starts on Home (from the offer sheet or
                // Profile -> Replay the tour). It logs a workout, so not
                // while one is already going.
                LaunchedEffect(GuideStore.tourRunning) {
                    if (!GuideStore.tourRunning) return@LaunchedEffect
                    if (ActiveWorkoutState.workout != null) {
                        GuideStore.endTour(false)
                        android.widget.Toast.makeText(
                            this@MainActivity,
                            "Finish your workout first, then replay the tour.",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    } else {
                        clearStack()
                        selectedTab = MainTab.HOME
                        AppTour.begin()
                    }
                }
                LaunchedEffect(ActiveWorkoutState.workout != null) {
                    if (ActiveWorkoutState.workout != null) AppTour.done(TourStep.START)
                }

                Box(modifier = Modifier.fillMaxSize().background(AppBackground)) {
                    // All three tabs are always in the composition, just
                    // shifted off to the side when not selected (via
                    // graphicsLayer, computed from the box's own measured
                    // size - no magic numbers). Because none of these
                    // composables is ever removed from the tree, their
                    // remembered state - including the LaunchedEffect(Unit)
                    // that fetches workouts/templates/profile once - survives
                    // switching tabs, so it's never re-fetched.
                    //
                    // Crucially, this whole Box (tabs + floating tab bar) sits
                    // OUTSIDE the `when` below over screenStack's top entry -
                    // whichever chevron-reached screen that is gets drawn as an
                    // overlay ON TOP of it instead of replacing it, so
                    // opening a workout's detail, a template's detail, the
                    // calendar, Targets, or All Workouts (all the screens
                    // reached via a chevron rather than the tab bar) never tears
                    // this Box down either. Before this, that if/else was the
                    // parent of this whole Box, so every one of those chevron
                    // screens disposed Home/Workouts/Profile entirely - that's
                    // exactly what made them look like they reloaded from
                    // scratch every time you came back from one.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationX = if (selectedTab == MainTab.HOME) 0f else size.width * 2
                            }
                    ) {
                        HomeScreen(
                            onStartWorkout = { workoutName ->
                                coroutineScope.launch {
                                    // Belt-and-suspenders guard behind the disabled
                                    // Quick Start button - a second workout can't
                                    // start while ActiveWorkoutState already holds one.
                                    if (ActiveWorkoutState.workout != null) return@launch
                                    try {
                                        val started = startWorkoutAnywhere(workoutName)
                                        Log.d("StartWorkout", "Created workout: $started")
                                        pendingPrefillExercises = emptyList()
                                        ActiveWorkoutState.start(started)
                                    } catch (e: Exception) {
                                        Log.e("StartWorkout", "Failed to start workout", e)
                                    }
                                }
                            },
                            onOpenWorkout = { tapped -> push(Screen.WorkoutDetail(tapped)) },
                            onOpenCalendar = { push(Screen.Calendar) },
                            onOpenAllWorkouts = { push(Screen.AllWorkouts) },
                            onOpenTrainingPlan = { push(Screen.TrainingPlan) },
                            onStartPlannedWorkout = { label ->
                                coroutineScope.launch {
                                    startPlannedWorkout(
                                        label
                                    )
                                }
                            },
                            // "Getting started" steps (logging a workout is handled on Home).
                            onGuideStep = { step ->
                                when (step) {
                                    GuideStep.SEE_BODY_MAP -> AppDataCache.workoutSummaries?.firstOrNull()
                                        ?.let { push(Screen.WorkoutDetail(it)) }

                                    GuideStep.SET_SPLIT -> push(Screen.TrainingPlan)
                                    GuideStep.TAP_MUSCLE -> selectedTab = MainTab.PROGRESS
                                    GuideStep.OPEN_CALENDAR -> push(Screen.Calendar)
                                    GuideStep.FIRST_WORKOUT -> startEmptyWorkout()
                                }
                                Unit
                            }
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationX = if (selectedTab == MainTab.WORKOUTS) 0f else size.width * 2
                            }
                    ) {
                        WorkoutsScreen(
                            onOpenTemplate = { tapped -> push(Screen.TemplateDetail(tapped)) }
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationX = if (selectedTab == MainTab.PROGRESS) 0f else size.width * 2
                            }
                    ) {
                        ProgressScreen(
                            onOpenExercise = { exerciseId, name -> push(Screen.ExerciseHistory(exerciseId, name)) },
                            onStartWorkout = { startEmptyWorkout() }
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationX = if (selectedTab == MainTab.PROFILE) 0f else size.width * 2
                            }
                    ) {
                        ProfileScreen(
                            onOpenTargets = { push(Screen.Targets) },
                            onOpenTrainingPlan = { push(Screen.TrainingPlan) },
                            onOpenAccountDetails = { push(Screen.AccountDetails) },
                            onOpenWeight = { push(Screen.Weight) }
                        )
                    }

                    FloatingTabBar(
                        selectedTab = selectedTab,
                        // Tapping the tab you're on scrolls it back to the top.
                        onSelectTab = { tab -> if (tab == selectedTab) TabReselect.reselect(tab.ordinal) else selectedTab = tab },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 16.dp)
                    )

                    // Whichever chevron-reached screen is on top of the stack,
                    // drawn on top of the tab view above (each of these
                    // already fills the screen with its own opaque
                    // background) rather than replacing it - see the
                    // comment above. Its own onBack only ever pops the
                    // stack, so it reveals whatever was open before it
                    // rather than jumping to a single hardcoded screen.
                    // Opening a chevron screen slides it in from the right over
                    // the current one (which drifts a little to the left);
                    // going back slides it off to the right, revealing
                    // the previous screen - or the tabs, when the stack empties.
                    AnimatedContent(
                        targetState = screenStack,
                        modifier = Modifier.fillMaxSize(),
                        contentKey = { it.lastOrNull() },
                        transitionSpec = {
                            val forward = targetState.size >= initialState.size
                            val spec = tween<IntOffset>(durationMillis = 320, easing = FastOutSlowInEasing)
                            if (forward) {
                                (slideInHorizontally(spec) { fullWidth -> fullWidth })
                                    .togetherWith(slideOutHorizontally(spec) { fullWidth -> -fullWidth / 4 })
                                    .apply { targetContentZIndex = 1f }
                            } else {
                                (slideInHorizontally(spec) { fullWidth -> -fullWidth / 4 })
                                    .togetherWith(slideOutHorizontally(spec) { fullWidth -> fullWidth })
                                    .apply { targetContentZIndex = -1f }
                            }
                        },
                        label = "chevronScreens"
                    ) { stack ->
                        val topScreen = stack.lastOrNull()
                        if (topScreen != null) screenStates.SaveableStateProvider(stackKey(stack.size, topScreen)) {
                        when (val top = topScreen) {
                            is Screen.WorkoutDetail -> {
                                LaunchedEffect(Unit) { GuideStore.markDone(GuideStep.SEE_BODY_MAP) }
                                WorkoutDetailScreen(
                                    workout = top.workout,
                                    // Names where back goes, e.g. "Calendar".
                                    backLabel = when (stack.getOrNull(stack.size - 2)) {
                                        Screen.Calendar -> "Calendar"
                                        Screen.AllWorkouts -> "All workouts"
                                        is Screen.ExerciseHistory -> "Exercise"
                                        else -> "Home"
                                    },
                                    onBack = { pop() },
                                    onOpenExerciseHistory = { exerciseId, exerciseName ->
                                        push(Screen.ExerciseHistory(exerciseId, exerciseName))
                                    },
                                    onRepeatWorkout = { name, exercises ->
                                        coroutineScope.launch {
                                            // One workout at a time (the button is off while one runs).
                                            if (ActiveWorkoutState.workout != null) return@launch
                                            try {
                                                val started = startWorkoutAnywhere(name)
                                                pendingPrefillExercises = exercises
                                                clearStack()
                                                ActiveWorkoutState.start(started)
                                            } catch (e: Exception) {
                                                Log.e("StartWorkout", "Failed to repeat workout", e)
                                            }
                                        }
                                    }
                                )
                            }
                            is Screen.ExerciseHistory -> {
                                ExerciseHistoryScreen(
                                    exerciseId = top.exerciseId,
                                    exerciseName = top.exerciseName,
                                    onBack = { pop() },
                                    onOpenWorkout = { workoutId ->
                                        AppDataCache.workoutSummaries?.firstOrNull { it.id == workoutId }
                                            ?.let { push(Screen.WorkoutDetail(it)) }
                                    }
                                )
                            }
                            is Screen.TemplateDetail -> {
                                WorkoutTemplateDetailScreen(
                                    templateSummary = top.template,
                                    onBack = { pop() },
                                    onStartWorkout = { templateDetail ->
                                        coroutineScope.launch {
                                            // Same belt-and-suspenders guard as onStartWorkout
                                            // above, behind StartWorkoutButton's own disabled state.
                                            if (ActiveWorkoutState.workout != null) return@launch
                                            try {
                                                val started = startWorkoutAnywhere(templateDetail.name)
                                                Log.d("StartWorkout", "Created workout from template: $started")
                                                pendingPrefillExercises = templateDetail.exercises
                                                // Starting a workout leaves this whole chevron
                                                // stack behind, not just its top entry - when the
                                                // workout ends you land back on the tab view.
                                                clearStack()
                                                ActiveWorkoutState.start(started)
                                            } catch (e: Exception) {
                                                Log.e("StartWorkout", "Failed to start workout from template", e)
                                            }
                                        }
                                    }
                                )
                            }
                            Screen.Calendar -> {
                                LaunchedEffect(Unit) {
                                    GuideStore.markDone(GuideStep.OPEN_CALENDAR)
                                    AppTour.done(TourStep.CALENDAR)
                                }
                                WorkoutCalendarScreen(
                                    onBack = { pop() },
                                    onOpenWorkout = { tapped -> push(Screen.WorkoutDetail(tapped)) },
                                    onLogPastWorkout = { date -> openPastSheet(date) }
                                )
                            }
                            Screen.Targets -> {
                                TargetsScreen(onBack = { pop() })
                            }
                            Screen.Weight -> {
                                WeightScreen(onBack = { pop() })
                            }
                            Screen.TrainingPlan -> {
                                TrainingPlanScreen(onBack = { pop() })
                            }
                            Screen.AccountDetails -> {
                                AccountDetailsScreen(onBack = { pop() })
                            }
                            Screen.AllWorkouts -> {
                                AllWorkoutsScreen(
                                    onBack = { pop() },
                                    onOpenWorkout = { tapped -> push(Screen.WorkoutDetail(tapped)) }
                                )
                            }
                            null -> Unit
                        }
                        }
                    }

                    // ActiveWorkoutScreen itself - presented like an iOS modal,
                    // easing up from the bottom over the tabs when a workout
                    // starts and back down when it truly ends. In between, while
                    // merely minimized rather than ended, it is NOT removed from
                    // composition (AnimatedVisibility only toggles on start/end,
                    // driven by activeWorkout itself) - it just gets slid off the
                    // bottom of the screen via graphicsLayer, exactly like the
                    // tabs above are slid off to the side. That's what lets its
                    // timer and pause state (now hoisted above) and its
                    // exercises/notes keep running untouched while minimized.
                    AnimatedVisibility(
                        visible = ActiveWorkoutState.workout != null,
                        enter = slideInVertically(
                            initialOffsetY = { fullHeight -> fullHeight },
                            animationSpec = tween(350, easing = FastOutSlowInEasing)
                        ) + fadeIn(animationSpec = tween(250)),
                        exit = fadeOut(animationSpec = tween(200)) + slideOutVertically(
                            targetOffsetY = { fullHeight -> fullHeight },
                            animationSpec = tween(300, easing = FastOutSlowInEasing)
                        )
                    ) {
                        val workout = ActiveWorkoutState.workout
                        if (workout != null) {
                            val minimizeProgress by animateFloatAsState(
                                targetValue = if (ActiveWorkoutState.isMinimized) 1f else 0f,
                                animationSpec = tween(300, easing = FastOutSlowInEasing),
                                label = "workoutMinimizeProgress"
                            )
                            ActiveWorkoutScreen(
                                workout = workout,
                                elapsedSeconds = ActiveWorkoutState.elapsedSeconds,
                                onTick = { ActiveWorkoutState.tick() },
                                isPaused = ActiveWorkoutState.isPaused,
                                onTogglePause = { ActiveWorkoutState.isPaused = !ActiveWorkoutState.isPaused },
                                prefillExercises = pendingPrefillExercises,
                                onMinimize = { ActiveWorkoutState.isMinimized = true },
                                onClose = {
                                    // Discarded: drop it here and remove the
                                    // empty, never-finished workout from the
                                    // server too (best effort).
                                    val discardedId = workout.id
                                    endActiveWorkout()
                                    AppTour.workoutDiscarded()
                                    coroutineScope.launch {
                                        try {
                                            // A phone-made workout never reached the server.
                                            if (!isLocalWorkoutId(discardedId)) NetworkClient.workoutApi.deleteWorkout(discardedId)
                                        } catch (e: Exception) {
                                            Log.e("DiscardWorkout", "Couldn't delete discarded workout $discardedId", e)
                                        }
                                    }
                                },
                                onEndWorkout = { notes ->
                                    // ActiveWorkoutScreen has already synced the sets and
                                    // notes to the backend by the time this fires - this
                                    // just closes the screen.
                                    Log.d("EndWorkout", "Ended workout ${workout.id}: $notes")
                                    val pastLabel = ActiveWorkoutState.pastDateLabel
                                    AppTour.workoutLogged(workout.id, workout.workoutName)
                                    endActiveWorkout()
                                    if (pastLabel == null) {
                                        // Trained today - no gym reminder needed today.
                                        TrainingPlanStore.markTrainedToday(this@MainActivity)
                                    } else {
                                        pastSavedMessage = "Saved to $pastLabel"
                                    }
                                    // Pull the finished workout into Home's list
                                    // (and the totals it changes) right away.
                                    coroutineScope.launch { AppDataCache.refreshAfterWorkoutEnded() }
                                },
                                modifier = Modifier.graphicsLayer {
                                    translationY = size.height * minimizeProgress
                                }
                            )
                        }
                    }

                    // The draggable floating mini-player - only present once a
                    // workout is both active and minimized, drawn last so it
                    // floats above the tabs, any chevron screen, and everything
                    // else. Tapping it (anywhere but the pause button) restores
                    // the full ActiveWorkoutScreen.
                    val minimizedWorkout = ActiveWorkoutState.workout
                    if (minimizedWorkout != null && ActiveWorkoutState.isMinimized) {
                        FloatingActiveWorkoutBar(
                            workoutName = minimizedWorkout.workoutName,
                            elapsedSeconds = ActiveWorkoutState.elapsedSeconds,
                            isPaused = ActiveWorkoutState.isPaused,
                            onTogglePause = { ActiveWorkoutState.isPaused = !ActiveWorkoutState.isPaused },
                            onRestore = { ActiveWorkoutState.isMinimized = false },
                            pastLabel = ActiveWorkoutState.pastDateLabel
                        )
                    }

                    LogPastWorkoutSheet(
                        visible = showPastSheet,
                        initialDate = pastSheetDate,
                        onDismiss = { showPastSheet = false },
                        onStart = { startMillis, minutes, day ->
                            showPastSheet = false
                            coroutineScope.launch { startPastWorkout(startMillis, minutes, day) }
                        }
                    )
                    DeletedToast(
                        visible = pastSavedMessage != null,
                        message = pastSavedMessage.orEmpty(),
                        tint = AppAccent,
                        aboveTabBar = true
                    )
                    // "Push day" deleted - from Home, All Workouts or the workout
                    // page (which has closed by then), so it's drawn here.
                    LaunchedEffect(WorkoutDeletion.toastTick) {
                        if (WorkoutDeletion.toastMessage != null) {
                            kotlinx.coroutines.delay(2800)
                            WorkoutDeletion.dismissToast()
                        }
                    }
                    var lastDeleteMessage by remember { mutableStateOf("") }
                    WorkoutDeletion.toastMessage?.let { lastDeleteMessage = it }
                    DeletedToast(
                        visible = WorkoutDeletion.toastMessage != null,
                        message = lastDeleteMessage,
                        tint = if (WorkoutDeletion.toastIsError) AppDanger else AppSuccess,
                        aboveTabBar = screenStack.isEmpty()
                    )

                    // ---- New users: one-time tips, then (on top) the welcome cards ----
                    val activeTip: GuideTip? = when {
                        GuideStore.welcomePending -> null
                        ActiveWorkoutState.workout != null && !ActiveWorkoutState.isMinimized -> GuideTip.EXERCISE_CARD
                        ActiveWorkoutState.workout != null -> null
                        screenStack.lastOrNull() == Screen.Calendar -> GuideTip.CALENDAR
                        screenStack.isNotEmpty() -> null
                        selectedTab == MainTab.PROGRESS -> GuideTip.PROGRESS
                        selectedTab == MainTab.HOME && !AppDataCache.workoutSummaries.isNullOrEmpty() -> GuideTip.HEATMAP
                        else -> null
                    }?.takeIf { GuideStore.shouldShowTip(it) }
                    GuideTipOverlay(activeTip)
                    if (GuideStore.welcomePending) {
                        WelcomeCards(onDone = { GuideStore.finishWelcome() })
                    }

                    // ---- The guided tour: offered once on Home, replayable from Profile ----
                    if (GuideStore.tourRunning) {
                        // Steps moved on with Next take you to the next screen.
                        TourLayer(TourHost.MAIN, onNext = { step ->
                            when (step) {
                                TourStep.CALENDAR_DAY -> {
                                    clearStack()
                                    selectedTab = MainTab.PROGRESS
                                }
                                TourStep.RECOVERY -> selectedTab = MainTab.WORKOUTS
                                else -> Unit
                            }
                            AppTour.done(step)
                        })
                        if (AppTour.step == null) TourDoneSheet(onClose = { selectedTab = MainTab.HOME })
                    } else if (
                        GuideStore.showTourOffer && ActiveWorkoutState.workout == null &&
                        screenStack.isEmpty() && selectedTab == MainTab.HOME
                    ) {
                        TourOfferSheet(onStart = { GuideStore.startTour() }, onDecline = { GuideStore.declineTour() })
                    }
                }
            }
        }
    }

    /** Leaving the app: redraw the home-screen widgets, so a workout that
     *  ended or was deleted, or a changed plan, shows there right away. */
    override fun onStop() {
        super.onStop()
        TrainLogWidgets.requestRefresh(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** A notification tap arrives here as [ActiveWorkoutNotificationService.ACTION_RESTORE] -
     *  just un-minimizes, so ActiveWorkoutScreen (already alive - see the
     *  AnimatedVisibility above) comes back to the front. */
    private fun handleIntent(intent: Intent?) {
        if (intent?.action == ActiveWorkoutNotificationService.ACTION_RESTORE) {
            ActiveWorkoutState.isMinimized = false
        }
        // "Start workout" on a gym reminder - picked up by the LaunchedEffect
        // in setContent once the user is signed in.
        if (intent?.action == GymReminderReceiver.ACTION_START) {
            androidx.core.app.NotificationManagerCompat.from(this).cancel(GymReminderReceiver.NOTIFICATION_ID)
            TrainingPlanStore.pendingStartPlanLabel =
                intent.getStringExtra(GymReminderReceiver.EXTRA_PLAN_LABEL) ?: ""
            // Consumed - don't start it again if the activity is recreated.
            intent.action = null
        }
    }
}

/** A single floating pill - not a full-width Material NavigationBar - holding
 *  the tab icons side by side. A soft rounded highlight slides behind
 *  whichever icon is selected.
 *
 *  Both the highlight and the icons are positioned from the same two
 *  numbers - [slotWidth] and [indicatorSize] - instead of the highlight's
 *  position being measured off the icon's real on-screen bounds; computing
 *  both from one shared layout guarantees they always land in the same
 *  place. The indicator (46dp) is taller than the icon row (24dp), so both
 *  are explicitly centered with the same [Alignment.CenterStart] - leaving
 *  the Row at its default top-aligned placement, while the taller indicator
 *  sits centered, was exactly what made them look misaligned before. */
@Composable
private fun FloatingTabBar(
    selectedTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val slotWidth = 64.dp
    val indicatorSize = 46.dp

    val targetOffsetX = (slotWidth * selectedTab.ordinal) + (slotWidth - indicatorSize) / 2
    val animatedOffsetX by animateDpAsState(
        targetValue = targetOffsetX,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "tabIndicatorX"
    )

    Box(
        modifier = modifier
            .shadow(
                elevation = 24.dp,
                shape = RoundedCornerShape(36.dp),
                ambientColor = Color.Black.copy(alpha = 0.7f),
                spotColor = Color.Black.copy(alpha = 0.7f)
            )
            .clip(RoundedCornerShape(36.dp))
            .background(AppSurface)
            .border(1.dp, AppBorder, RoundedCornerShape(36.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        // The sliding highlight, drawn behind the Row of icons below it.
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = animatedOffsetX)
                .size(indicatorSize)
                .background(AppSurfaceVariant, CircleShape)
        )

        Row(
            modifier = Modifier.align(Alignment.CenterStart),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TabBarItem(
                label = "Home",
                icon = Icons.Filled.Home,
                selected = selectedTab == MainTab.HOME,
                onClick = { onSelectTab(MainTab.HOME) },
                modifier = Modifier.width(slotWidth)
            )
            TabBarItem(
                label = "Workouts",
                icon = Icons.Filled.FitnessCenter,
                selected = selectedTab == MainTab.WORKOUTS,
                onClick = { onSelectTab(MainTab.WORKOUTS) },
                modifier = Modifier.width(slotWidth)
            )
            TabBarItem(
                label = "Progress",
                icon = Icons.Filled.Insights,
                selected = selectedTab == MainTab.PROGRESS,
                onClick = { onSelectTab(MainTab.PROGRESS) },
                modifier = Modifier.width(slotWidth)
            )
            TabBarItem(
                label = "Profile",
                icon = Icons.Filled.Person,
                selected = selectedTab == MainTab.PROFILE,
                onClick = { onSelectTab(MainTab.PROFILE) },
                modifier = Modifier.width(slotWidth)
            )
        }
    }
}

@Composable
private fun TabBarItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = if (selected) AppAccent else AppTextMuted
    Box(
        modifier = modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick
        ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(24.dp)
        )
    }
}

/** The floating mini-player shown once an active workout is minimized -
 *  the workout's name, its live timer, and a pause/resume button, all in
 *  a small pill that can be dragged anywhere on screen (the drag offset is
 *  plain unclamped pixels, so it's free to be parked wherever is out of the
 *  way) and hovers above every other screen in the app. Tapping it anywhere
 *  outside the pause button restores the full ActiveWorkoutScreen. */
@Composable
private fun FloatingActiveWorkoutBar(
    workoutName: String,
    elapsedSeconds: Int,
    isPaused: Boolean,
    onTogglePause: () -> Unit,
    onRestore: () -> Unit,
    /** "Wed 22 Oct" for a past workout - shown instead of the clock. */
    pastLabel: String? = null
) {
    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .statusBarsPadding()
            .padding(top = 16.dp, start = 16.dp, end = 16.dp)
            .offset { IntOffset(dragOffset.x.roundToInt(), dragOffset.y.roundToInt()) }
            .shadow(
                elevation = 24.dp,
                shape = RoundedCornerShape(28.dp),
                ambientColor = Color.Black.copy(alpha = 0.7f),
                spotColor = Color.Black.copy(alpha = 0.7f)
            )
            .clip(RoundedCornerShape(28.dp))
            .background(AppSurface)
            .border(1.dp, AppBorder, RoundedCornerShape(28.dp))
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    dragOffset += dragAmount
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onRestore
            )
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(AppAccent, CircleShape)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = workoutName,
                    style = MaterialTheme.typography.labelMedium,
                    color = AppTextPrimary,
                    maxLines = 1
                )
                Text(
                    text = pastLabel?.let { "For $it" } ?: formatElapsed(elapsedSeconds),
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTextMuted
                )
            }
            if (pastLabel == null) {
                Spacer(modifier = Modifier.width(14.dp))
                IconButton(
                    onClick = onTogglePause,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = if (isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                        contentDescription = if (isPaused) "Resume" else "Pause",
                        tint = AppAccent
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(8.dp))
            }
        }
    }
}
