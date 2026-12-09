package com.example.workoutlog_androidstudio

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import com.example.workoutlog_androidstudio.api.ExerciseResponse
import com.example.workoutlog_androidstudio.api.NetworkClient
import com.example.workoutlog_androidstudio.api.NewWorkoutTemplateRequest
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.workoutlog_androidstudio.api.WorkoutTemplateDetailResponse
import com.example.workoutlog_androidstudio.api.WorkoutTemplateSummaryResponse

@Composable
fun WorkoutTemplateDetailScreen(
    templateSummary: WorkoutTemplateSummaryResponse,
    onBack: () -> Unit,
    onStartWorkout: (WorkoutTemplateDetailResponse) -> Unit,
    modifier: Modifier = Modifier
) {

    var detail by remember { mutableStateOf(AppDataCache.templateDetails[templateSummary.id]) }
    var isLoading by remember { mutableStateOf(AppDataCache.templateDetails[templateSummary.id] == null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isStarting by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(templateSummary.id) {
        isLoading = detail == null
        errorMessage = null
        try {
            detail = AppDataCache.loadTemplateDetail(templateSummary.id)
        } catch (e: Exception) {
            errorMessage = "Couldn't load this workout. Check your connection."
        } finally {
            isLoading = false
        }
    }

    // ---- Edit mode (your own templates only; the built-in ones are read-only) ----
    // Saved, so a half-done edit survives the activity being recreated. The
    // exercises are kept as ids and looked up again below.
    var isEditing by rememberSaveable { mutableStateOf(false) }
    var editedName by rememberSaveable { mutableStateOf("") }
    var editedNotes by rememberSaveable { mutableStateOf("") }
    var editedIds by rememberSaveable { mutableStateOf<List<Int>>(emptyList()) }
    var isSaving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var showAddExercise by rememberSaveable { mutableStateOf(false) }
    var showReorder by rememberSaveable { mutableStateOf(false) }
    var showDiscardConfirm by rememberSaveable { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var allExercises by remember { mutableStateOf(AppDataCache.exercises ?: emptyList()) }
    LaunchedEffect(isEditing) {
        if (isEditing) runCatching { AppDataCache.loadExercises() }.onSuccess { allExercises = it }
    }
    val exerciseById: Map<Int, ExerciseResponse> = remember(detail, allExercises) {
        (allExercises + detail?.exercises.orEmpty()).associateBy { it.id }
    }
    val editedExercises: List<ExerciseResponse> = editedIds.mapNotNull { exerciseById[it] }

    fun startEditing() {
        val template = detail ?: return
        editedName = template.name
        editedNotes = template.notes.orEmpty()
        editedIds = template.exercises.map { it.id }
        saveError = null
        isEditing = true
    }
    fun cancelEditing() {
        isEditing = false
        saveError = null
    }
    fun hasUnsavedEdits(): Boolean {
        val template = detail ?: return false
        return editedName.trim() != template.name ||
            editedNotes.trim() != template.notes.orEmpty().trim() ||
            editedIds != template.exercises.map { it.id }
    }
    fun saveEdits() {
        val template = detail ?: return
        if (isSaving) return
        val name = editedName.trim()
        when {
            name.isEmpty() -> { saveError = "Give it a name."; return }
            editedIds.isEmpty() -> { saveError = "Add at least one exercise."; return }
        }
        isSaving = true
        saveError = null
        coroutineScope.launch {
            try {
                val updated = NetworkClient.workoutApi.updateWorkoutTemplate(
                    template.id,
                    NewWorkoutTemplateRequest(name = name, notes = editedNotes.trim().ifBlank { null }, exerciseIds = editedIds)
                )
                detail = updated
                AppDataCache.putTemplateDetail(updated)
                isEditing = false
                // The Workouts tab's card shows the new name, count and duration.
                runCatching { AppDataCache.loadTemplates(force = true) }
            } catch (e: Exception) {
                saveError = serverRefusal(e) ?: "Couldn't save your changes. Check your connection and try again."
            } finally {
                isSaving = false
            }
        }
    }

    // Back while editing: never drop changes silently (not while a workout in
    // progress is open full screen on top - back minimizes that).
    BackHandler(enabled = isEditing && !isSaving && !showReorder && (ActiveWorkoutState.workout == null || ActiveWorkoutState.isMinimized)) {
        if (hasUnsavedEdits()) showDiscardConfirm = true else cancelEditing()
    }
    if (showDiscardConfirm) {
        DeleteConfirmationPopup(
            title = "Discard changes?",
            message = "Your edits to this workout haven't been saved.",
            confirmLabel = "Discard",
            onConfirm = { showDiscardConfirm = false; cancelEditing() },
            onCancel = { showDiscardConfirm = false }
        )
    }
    if (showDeleteConfirm) {
        val name = detail?.name ?: templateSummary.name
        DeleteConfirmationPopup(
            title = "Delete this workout routine?",
            message = "\"$name\" will be permanently deleted. This can't be undone.",
            onConfirm = {
                showDeleteConfirm = false
                WorkoutDeletion.deleteTemplate(templateSummary.id, name)
                onBack()
            },
            onCancel = { showDeleteConfirm = false }
        )
    }
    AddExerciseDialog(
        visible = showAddExercise,
        exercises = allExercises,
        isLoading = allExercises.isEmpty(),
        errorMessage = null,
        onDismiss = { showAddExercise = false },
        onSelect = { picked ->
            editedIds = editedIds + picked.id
            showAddExercise = false
        },
        onAddMany = { picked ->
            editedIds = editedIds + picked.map { it.id }
            showAddExercise = false
        },
        // New exercises are made while logging a workout; here the picker
        // just closes when asked for one.
        onRequestCustomExercise = { showAddExercise = false }
    )
    if (showReorder) {
        // The same reorder screen as during a workout.
        ReorderExercisesScreen(
            exercises = editedExercises.map { e ->
                ActiveExercise(
                    exerciseId = e.id,
                    name = e.name,
                    muscleGroup = e.muscleGroup?.uppercase() ?: "",
                    restLabel = "",
                    isBodyweight = false,
                    sets = emptyList()
                )
            },
            workoutName = editedName.ifBlank { templateSummary.name },
            subtitleFor = { it.muscleGroup.lowercase().replaceFirstChar { c -> c.uppercase() } },
            onDone = { reordered ->
                editedIds = reordered.map { it.exerciseId }
                showReorder = false
            },
            onCancel = { showReorder = false }
        )
    }

    // The back / Edit row stays pinned in a glass bar.
    val listState = rememberLazyListState()
    val editorListState = rememberLazyListState()
    GlassHeaderScaffold(
        scrolled = rememberScrolledPast(if (isEditing) editorListState else listState),
        modifier = modifier,
        header = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, enabled = !isEditing) {
                Icon(
                    imageVector = Icons.Filled.ChevronLeft,
                    contentDescription = "Back",
                    tint = if (isEditing) AppTextMuted else AppTextPrimary
                )
            }
            val template = detail
            if (template != null && template.isCustom) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isEditing) {
                        TextButton(onClick = { if (hasUnsavedEdits()) showDiscardConfirm = true else cancelEditing() }, enabled = !isSaving) {
                            Text(text = "Cancel", color = AppTextSecondary, style = MaterialTheme.typography.labelMedium)
                        }
                        HeaderPill(label = "Save", busy = isSaving, onClick = { saveEdits() })
                    } else {
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(imageVector = Icons.Filled.Delete, contentDescription = "Delete workout routine", tint = AppTextSecondary)
                        }
                        HeaderPill(label = "Edit", busy = false, onClick = { startEditing() })
                    }
                }
            }
        }
        }
    ) { topPadding ->
        when {
            isLoading -> {
                Box(modifier = Modifier.fillMaxSize().padding(top = topPadding), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AppAccent)
                }
            }
            errorMessage != null || detail == null -> {
                Box(modifier = Modifier.fillMaxSize().padding(top = topPadding).padding(20.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = errorMessage ?: "Workout not found.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppTextSecondary
                    )
                }
            }
            isEditing -> {
                TemplateEditor(
                    name = editedName,
                    onNameChange = { editedName = it },
                    notes = editedNotes,
                    onNotesChange = { editedNotes = it },
                    exercises = editedExercises,
                    error = saveError,
                    onRemove = { index -> editedIds = editedIds.filterIndexed { i, _ -> i != index } },
                    onAdd = { showAddExercise = true },
                    onReorder = { showReorder = true },
                    listState = editorListState,
                    topPadding = topPadding,
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                val template = detail!!
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp),
                    contentPadding = PaddingValues(top = topPadding + 4.dp, bottom = 16.dp)
                ) {
                    item {
                        Text(
                            text = "WORKOUT DETAILS",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppTextMuted
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = template.name,
                            style = MaterialTheme.typography.displaySmall,
                            color = AppTextPrimary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CategoryBadge(text = template.category)
                            CategoryBadge(text = template.level)
                        }
                        if (template.muscleGroups.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = template.muscleGroups.joinToString("   "),
                                style = MaterialTheme.typography.labelSmall,
                                color = AppTextMuted
                            )
                        }
                        Spacer(modifier = Modifier.height(20.dp))
                        StatGrid(template = template)
                        Spacer(modifier = Modifier.height(20.dp))
                        StartWorkoutButton(
                            isStarting = isStarting,
                            onClick = {
                                if (isStarting) return@StartWorkoutButton
                                isStarting = true
                                onStartWorkout(template)
                            }
                        )
                        Spacer(modifier = Modifier.height(28.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Sequence Plan",
                                style = MaterialTheme.typography.headlineSmall,
                                color = AppTextPrimary
                            )
                            Text(
                                text = lastLoggedLabel(template.lastLoggedDaysAgo),
                                style = MaterialTheme.typography.labelSmall,
                                color = AppTextMuted
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    itemsIndexed(template.exercises) { index, exercise ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(AppSurface, RoundedCornerShape(16.dp))
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .background(AppSurfaceVariant, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = (index + 1).toString().padStart(2, '0'),
                                    color = AppTextPrimary,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = exercise.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = AppTextPrimary
                                )
                                val subtitle = listOfNotNull(exercise.muscleGroup, exercise.equipment).joinToString(" • ")
                                if (subtitle.isNotBlank()) {
                                    Text(
                                        text = subtitle.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AppTextMuted
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    if (!template.notes.isNullOrBlank()) {
                        item {
                            Spacer(modifier = Modifier.height(8.dp))
                            CoachNoteCard(text = template.notes)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatGrid(template: WorkoutTemplateDetailResponse) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile(
                icon = Icons.Filled.Timer,
                label = "EST. DURATION",
                value = "${template.estimatedMinutes} MIN",
                modifier = Modifier.weight(1f)
            )
            StatTile(
                icon = Icons.Filled.FitnessCenter,
                label = "MOVEMENTS",
                value = "${template.exercises.size}",
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile(
                icon = Icons.Filled.Speed,
                label = "LEVEL",
                value = template.level.uppercase(),
                modifier = Modifier.weight(1f)
            )
            StatTile(
                icon = Icons.Filled.History,
                label = "TYPE",
                value = if (template.isCustom) "CUSTOM" else "BUILT-IN",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun StatTile(icon: ImageVector, label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(AppSurface, RoundedCornerShape(14.dp))
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(imageVector = icon, contentDescription = null, tint = AppAccent, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = AppTextMuted)
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = value, style = MaterialTheme.typography.titleMedium, color = AppTextPrimary, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun StartWorkoutButton(isStarting: Boolean, onClick: () -> Unit) {
    // Same guard as HomeScreen's Quick Start button - starting a second
    // workout while ActiveWorkoutState already has one running would orphan
    // whichever one loses the race.
    val workoutAlreadyActive = ActiveWorkoutState.workout != null
    Button(
        onClick = onClick,
        enabled = !isStarting && !workoutAlreadyActive,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
    ) {
        if (isStarting) {
            CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(20.dp))
        } else {
            Icon(imageVector = Icons.Filled.PlayArrow, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (workoutAlreadyActive) "Workout In Progress" else "Start Workout",
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun CoachNoteCard(text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(AppSurface, RoundedCornerShape(14.dp))
            .border(1.dp, AppAccent.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
            .padding(16.dp)
    ) {
        Text(
            text = "COACH NOTE",
            style = MaterialTheme.typography.labelSmall,
            color = AppAccent,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = AppTextSecondary
        )
    }
}

/** The orange pill in the header - "Edit", or "Save" while editing - the
 *  same as on a past workout's page. */
@Composable
private fun HeaderPill(label: String, busy: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(AppAccent, RoundedCornerShape(50))
            .clickable(enabled = !busy, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        if (busy) {
            CircularProgressIndicator(color = AppOnAccent, modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
        } else {
            Text(text = label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = AppOnAccent)
        }
    }
}

/** A custom template in edit mode: its name, coach note and exercises
 *  (remove, add with the usual exercise picker, reorder with the usual
 *  reorder screen). Nothing is sent until Save. */
@Composable
private fun TemplateEditor(
    name: String,
    onNameChange: (String) -> Unit,
    notes: String,
    onNotesChange: (String) -> Unit,
    exercises: List<ExerciseResponse>,
    error: String?,
    onRemove: (index: Int) -> Unit,
    onAdd: () -> Unit,
    onReorder: () -> Unit,
    listState: LazyListState,
    topPadding: Dp,
    modifier: Modifier = Modifier
) {
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = AppTextPrimary,
        unfocusedTextColor = AppTextPrimary,
        focusedBorderColor = AppAccent,
        unfocusedBorderColor = AppBorder,
        cursorColor = AppAccent
    )
    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = topPadding + 4.dp, bottom = 24.dp)
    ) {
        item {
            Text(text = "NAME", style = MaterialTheme.typography.labelSmall, color = AppTextMuted)
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = name,
                onValueChange = onNameChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.fillMaxWidth(),
                colors = fieldColors
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(text = "COACH NOTE", style = MaterialTheme.typography.labelSmall, color = AppTextMuted)
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = notes,
                onValueChange = onNotesChange,
                maxLines = 4,
                placeholder = { Text(text = "Add a note...", color = AppTextMuted) },
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = AppTextSecondary),
                modifier = Modifier.fillMaxWidth(),
                colors = fieldColors
            )
            if (error != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(text = error, style = MaterialTheme.typography.bodyMedium, color = AppDanger)
            }
            Spacer(modifier = Modifier.height(22.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "Sequence Plan", style = MaterialTheme.typography.headlineSmall, color = AppTextPrimary)
                if (exercises.size > 1) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(AppSurfaceVariant)
                            .clickable(onClick = onReorder)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(imageVector = Icons.Filled.SwapVert, contentDescription = null, tint = AppAccent, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = "Reorder", style = MaterialTheme.typography.labelMedium, color = AppAccent)
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
        itemsIndexed(exercises) { index, exercise ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AppSurface, RoundedCornerShape(16.dp))
                    .padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(AppSurfaceVariant, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = (index + 1).toString().padStart(2, '0'), color = AppTextPrimary, style = MaterialTheme.typography.labelSmall)
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = exercise.name, style = MaterialTheme.typography.bodyLarge, color = AppTextPrimary)
                    val subtitle = listOfNotNull(exercise.muscleGroup, exercise.equipment).joinToString(" • ")
                    if (subtitle.isNotBlank()) {
                        Text(text = subtitle.uppercase(), style = MaterialTheme.typography.labelSmall, color = AppTextMuted)
                    }
                }
                IconButton(onClick = { onRemove(index) }) {
                    Icon(imageVector = Icons.Filled.Delete, contentDescription = "Remove ${exercise.name}", tint = AppTextSecondary)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, AppBorder, RoundedCornerShape(16.dp))
                    .clickable(onClick = onAdd),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(imageVector = Icons.Filled.Add, contentDescription = null, tint = AppAccent, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = "Add exercise", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = AppAccent)
            }
        }
    }
}
