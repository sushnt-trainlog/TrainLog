package com.example.workoutlog_androidstudio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun AllWorkoutsScreen(
    onBack: () -> Unit,
    onOpenWorkout: (WorkoutSummary) -> Unit,
    modifier: Modifier = Modifier
) {

    // Read straight from the shared cache (Compose state), so a delete or an
    // edit made here or on a workout's page shows the moment you're back.
    val workouts = AppDataCache.workoutSummaries ?: emptyList()
    var isLoading by remember { mutableStateOf(AppDataCache.workoutSummaries == null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<WorkoutSummary?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    // Workouts matching the search, grouped by month, newest first.
    val byMonth: List<Pair<String, List<WorkoutSummary>>> = remember(workouts, query) {
        val q = query.trim().lowercase()
        workouts
            .filter { w ->
                q.isEmpty() || w.title.lowercase().contains(q) ||
                    w.exerciseSets.any { it.name.lowercase().contains(q) } ||
                    w.tags.any { it.lowercase().contains(q) }
            }
            .groupBy { w ->
                runCatching { java.time.LocalDate.parse(w.date) }.getOrNull()
                    ?.let { d -> "${d.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault()).uppercase()} ${d.year}" }
                    ?: "EARLIER"
            }
            .toList()
    }

    LaunchedEffect(Unit) {
        try {
            AppDataCache.loadWorkoutSummaries()
            errorMessage = null
        } catch (e: Exception) {
            errorMessage = "Couldn't load your workouts. Check your connection."
        } finally {
            isLoading = false
        }
    }

    // The title row and the search field stay pinned in a glass bar.
    val listState = rememberLazyListState()
    GlassHeaderScaffold(
        scrolled = rememberScrolledPast(listState),
        modifier = modifier,
        header = {
        Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BackChevronRow(onBack = onBack)
            Text(
                text = "ALL WORKOUTS",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = AppTextPrimary
            )
        }

        // Search by the workout's name or any exercise in it - the same
        // search field as the Progress tab's.
        if (workouts.isNotEmpty()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = AppTextMuted) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search", tint = AppTextMuted)
                        }
                    }
                },
                placeholder = { Text(text = "Search workouts or exercises", color = AppTextMuted) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                shape = RoundedCornerShape(50),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = AppSurface,
                    unfocusedContainerColor = AppSurface,
                    focusedBorderColor = AppBorder,
                    unfocusedBorderColor = AppBorder,
                    focusedTextColor = AppTextPrimary,
                    unfocusedTextColor = AppTextPrimary,
                    cursorColor = AppAccent
                )
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        }
        }
    ) { topPadding ->
        LoadingOrError(isLoading = isLoading, errorMessage = errorMessage, modifier = Modifier.padding(top = topPadding)) {
            if (workouts.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(top = topPadding).padding(20.dp), contentAlignment = Alignment.Center) {
                    Text(text = "No workouts logged yet.", style = MaterialTheme.typography.bodyMedium, color = AppTextSecondary)
                }
            } else if (byMonth.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(top = topPadding).padding(20.dp), contentAlignment = Alignment.Center) {
                    Text(text = "No workouts match \"${query.trim()}\".", style = MaterialTheme.typography.bodyMedium, color = AppTextSecondary)
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
                    contentPadding = PaddingValues(top = topPadding, bottom = 40.dp)
                ) {
                  byMonth.forEach { (month, monthWorkouts) ->
                    // "DECEMBER 2026 · 4"
                    item(key = "month-$month") {
                        Text(
                            text = "$month · ${monthWorkouts.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppTextMuted,
                            modifier = Modifier.padding(top = 22.dp, bottom = 6.dp)
                        )
                    }
                    items(monthWorkouts, key = { it.id }) { workout ->
                        // Swipe left to delete, the same as Home's workout cards.
                        SwipeToDeleteBox(
                            onRequestDelete = { pendingDelete = workout },
                            contentDescription = "Delete workout",
                            cornerRadius = 0.dp
                        ) {
                            WorkoutRow(workout = workout, onClick = { onOpenWorkout(workout) })
                        }
                    }
                  }
                }
            }
        }
    }

    AllWorkoutsDeletePopup(
        workout = pendingDelete,
        onDone = { pendingDelete = null },
        onConfirm = { workout -> WorkoutDeletion.delete(workout) }
    )
}

@Composable
private fun AllWorkoutsDeletePopup(workout: WorkoutSummary?, onDone: () -> Unit, onConfirm: (WorkoutSummary) -> Unit) {
    if (workout == null) return
    DeleteConfirmationPopup(
        title = "Delete workout?",
        message = "\"${workout.title}\" will be permanently deleted. This can't be undone.",
        onCancel = onDone,
        onConfirm = { onDone(); onConfirm(workout) }
    )
}

@Composable
private fun WorkoutRow(workout: WorkoutSummary, onClick: () -> Unit) {
    Column(modifier = Modifier.background(AppBackground)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = workout.title,
                style = MaterialTheme.typography.bodyLarge,
                color = AppTextPrimary
            )
            Text(
                text = workout.dateLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = AppTextSecondary
            )
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(AppBorder))
    }
}
