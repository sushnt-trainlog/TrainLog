package com.example.workoutlog_androidstudio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.workoutlog_androidstudio.api.NetworkClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Deleting a finished workout - the same steps wherever it's started from
 *  (Home's swipe, All Workouts' swipe, the workout page's trash icon), and
 *  one toast for all of them, drawn by MainActivity above everything else so
 *  it still shows after the workout page has closed. */
object WorkoutDeletion {
    /** The toast's text while it shows, else null. */
    var toastMessage by mutableStateOf<String?>(null)
        private set
    /** Bumped for every new toast, so a second delete restarts its timer. */
    var toastTick by mutableStateOf(0)
        private set
    var toastIsError by mutableStateOf(false)
        private set

    fun dismissToast() { toastMessage = null }

    private fun showToast(message: String, isError: Boolean) {
        toastMessage = message
        toastIsError = isError
        toastTick++
    }

    /** Not tied to any screen, so leaving the page right after deleting
     *  (the workout page closes itself) never cancels the server call. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Hides the workout everywhere right away, then deletes it on the
     *  server. If that fails it comes back, with a toast saying so. */
    fun delete(workout: WorkoutSummary) {
        AppDataCache.removeWorkout(workout.id)
        // Its sets no longer count towards PRs, charts or exercise history.
        AppDataCache.invalidateAllExerciseHistories()
        showToast("\"${workout.title}\" deleted", isError = false)
        scope.launch {
            try {
                // One that never uploaded only lived on the phone.
                if (!isLocalWorkoutId(workout.id)) NetworkClient.workoutApi.deleteWorkout(workout.id)
            } catch (e: Exception) {
                AppDataCache.addWorkout(workout)
                showToast("Couldn't delete \"${workout.title}\". Check your connection.", isError = true)
            }
        }
    }

    /** The same for one of your own templates (from its page): gone from
     *  the Workouts tab at once, put back if the server delete fails. */
    fun deleteTemplate(id: Int, name: String) {
        AppDataCache.removeTemplate(id)
        showToast("\"$name\" deleted", isError = false)
        scope.launch {
            try {
                NetworkClient.workoutApi.deleteWorkoutTemplate(id)
            } catch (e: Exception) {
                runCatching { AppDataCache.loadTemplates(force = true) }
                showToast("Couldn't delete \"$name\". Check your connection.", isError = true)
            }
        }
    }
}
