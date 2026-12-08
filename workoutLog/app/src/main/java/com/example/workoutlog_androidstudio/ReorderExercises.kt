package com.example.workoutlog_androidstudio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex

private val ROW_HEIGHT = 64.dp
private val ROW_GAP = 10.dp

/**
 * "Reorder" in the active workout: the workout's exercises as short rows,
 * dragged into a new order by their handle. Nothing changes until Done, so
 * Cancel (or Back) leaves the workout exactly as it was. Each exercise keeps
 * its own sets; only the exercises move. The saved workout follows this
 * order, since its sets are uploaded exercise by exercise.
 */
@Composable
fun ReorderExercisesScreen(
    exercises: List<ActiveExercise>,
    workoutName: String,
    /** The line under each name; by default how many of its sets are done. */
    subtitleFor: ((ActiveExercise) -> String)? = null,
    onDone: (List<ActiveExercise>) -> Unit,
    onCancel: () -> Unit
) {
    // Each row keeps a key of its own, since the same exercise can be in a
    // workout twice.
    val rows = remember { mutableStateListOf<Pair<Int, ActiveExercise>>().apply { addAll(exercises.withIndex().map { it.index to it.value }) } }
    var draggingKey by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val stepPx = with(LocalDensity.current) { (ROW_HEIGHT + ROW_GAP).toPx() }
    val haptics = LocalHapticFeedback.current

    fun move(from: Int, to: Int) {
        if (from == to || from !in rows.indices || to !in rows.indices) return
        rows.add(to, rows.removeAt(from))
    }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(AppBackground)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Reorder", style = MaterialTheme.typography.titleLarge, color = AppTextPrimary)
                    Text(
                        text = "$workoutName · drag to change the order",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = { onDone(rows.map { it.second }) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AppAccent, contentColor = AppOnAccent)
                ) {
                    Text(text = "Done", fontWeight = FontWeight.SemiBold)
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(ROW_GAP)
            ) {
                rows.forEachIndexed { index, (key, exercise) ->
                    val isDragging = key == draggingKey
                    val done = exercise.sets.count { it.reps.isNotBlank() }
                    Row(
                        modifier = Modifier
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer { translationY = if (isDragging) dragOffset else 0f }
                            .fillMaxWidth()
                            .height(ROW_HEIGHT)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isDragging) AppSurfaceVariant else AppSurface)
                            .border(if (isDragging) 1.5.dp else 1.dp, if (isDragging) AppAccent else AppBorder, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp)
                            // Screen readers move rows with actions instead of dragging.
                            .semantics {
                                customActions = listOfNotNull(
                                    if (index > 0) CustomAccessibilityAction("Move up") { move(index, index - 1); true } else null,
                                    if (index < rows.lastIndex) CustomAccessibilityAction("Move down") { move(index, index + 1); true } else null
                                )
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isDragging) AppAccent else AppSurfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${index + 1}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (isDragging) AppOnAccent else AppTextPrimary
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = exercise.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = AppTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = subtitleFor?.invoke(exercise) ?: if (done == 0) "not started" else "$done of ${exercise.sets.size} sets done",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppTextSecondary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .pointerInput(key) {
                                    detectDragGestures(
                                        onDragStart = {
                                            draggingKey = key
                                            dragOffset = 0f
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        },
                                        onDragEnd = { draggingKey = null; dragOffset = 0f },
                                        onDragCancel = { draggingKey = null; dragOffset = 0f },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            dragOffset += amount.y
                                            val at = rows.indexOfFirst { it.first == key }
                                            // Past half a row: swap with the neighbour and
                                            // keep the finger where it is.
                                            if (dragOffset > stepPx / 2 && at < rows.lastIndex) {
                                                move(at, at + 1)
                                                dragOffset -= stepPx
                                            } else if (dragOffset < -stepPx / 2 && at > 0) {
                                                move(at, at - 1)
                                                dragOffset += stepPx
                                            }
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DragHandle,
                                contentDescription = "Drag to reorder ${exercise.name}",
                                tint = if (isDragging) AppAccent else AppTextSecondary
                            )
                        }
                    }
                }
            }

            TextButton(
                onClick = onCancel,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Text(text = "Cancel", color = AppTextSecondary)
            }
        }
    }
}
