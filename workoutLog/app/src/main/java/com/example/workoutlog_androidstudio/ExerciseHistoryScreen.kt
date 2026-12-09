package com.example.workoutlog_androidstudio

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.workoutlog_androidstudio.api.ExerciseHistoryPointResponse
import com.example.workoutlog_androidstudio.api.ExerciseHistoryResponse
import com.example.workoutlog_androidstudio.api.SetEntryResponse
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** The exercise analytics screen, opened by tapping an exercise card on a
 *  finished workout's detail screen. Shows a personal-records grid, a bar
 *  per session for the selected metric (heaviest set / total volume) with a
 *  timeframe selector, and every finished session that logged this exercise
 *  with its set-by-set breakdown - all backed by the single
 *  /exercises/{id}/history call (see AppDataCache.loadExerciseHistory), so
 *  this never re-fetches every workout individually. */
@Composable
fun ExerciseHistoryScreen(
    exerciseId: Int,
    exerciseName: String,
    onBack: () -> Unit,
    /** Opens the workout a session came from (its page). */
    onOpenWorkout: (workoutId: Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var history by remember(exerciseId) { mutableStateOf(AppDataCache.exerciseHistories[exerciseId]) }
    var isLoading by remember(exerciseId) { mutableStateOf(AppDataCache.exerciseHistories[exerciseId] == null) }
    var errorMessage by remember(exerciseId) { mutableStateOf<String?>(null) }

    suspend fun reload(force: Boolean = false) {
        isLoading = history == null
        errorMessage = null
        try {
            history = AppDataCache.loadExerciseHistory(exerciseId, force = force)
        } catch (e: Exception) {
            errorMessage = "Couldn't load this exercise's history. Check your connection."
        } finally {
            isLoading = false
        }
    }

    LaunchedEffect(exerciseId) { reload() }

    val scope = rememberCoroutineScope()
    var showAll by rememberSaveable(exerciseId) { mutableStateOf(false) }
    BackHandler(enabled = showAll) { showAll = false }
    var showMergePicker by remember(exerciseId) { mutableStateOf(false) }

    // The back / Merge row stays pinned in a glass bar. One list state per
    // page (main and "all sessions") so each keeps its own scroll.
    val mainListState = rememberLazyListState()
    val allListState = rememberLazyListState()
    GlassHeaderScaffold(
        scrolled = rememberScrolledPast(if (showAll) allListState else mainListState),
        modifier = modifier,
        header = {
        // The "same exercise under two names?" banner sits with the back row,
        // so it never overlaps the list.
        Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 24.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BackChevronRow(onBack = { if (showAll) showAll = false else onBack() }, label = "EXERCISE ANALYTICS")
            Spacer(modifier = Modifier.weight(1f))
            // Same exercise logged under two names? Combine them.
            if (!showAll) {
                TextButton(onClick = { showMergePicker = true }) {
                    Text(text = "Merge", color = AppAccent, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        ExerciseMergeControls(
            exerciseId = exerciseId,
            showPicker = showMergePicker,
            onDismissPicker = { showMergePicker = false },
            onMerged = { keptId, _ ->
                if (keptId == exerciseId) {
                    // The other one's sets are now this one's - reload.
                    scope.launch { reload(force = true) }
                } else {
                    // This exercise was merged away into the other one.
                    onBack()
                }
            }
        )
        }
        }
    ) { topPadding ->
        LoadingOrError(isLoading = isLoading, errorMessage = errorMessage, modifier = Modifier.padding(top = topPadding)) {
            val current = history
            if (current == null || current.history.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(top = topPadding).padding(20.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No history yet for $exerciseName - log a set to start tracking it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppTextSecondary
                    )
                }
            } else {
                if (showAll) {
                    AllSessionsPage(exerciseName = exerciseName, history = current, onOpenWorkout = onOpenWorkout, listState = allListState, topPadding = topPadding)
                } else {
                    ExerciseHistoryContent(
                        exerciseId = exerciseId,
                        exerciseName = exerciseName,
                        history = current,
                        onSeeAll = { showAll = true },
                        onOpenWorkout = onOpenWorkout,
                        listState = mainListState,
                        topPadding = topPadding
                    )
                }
            }
        }
    }
}

/** How far back the chart/session list looks. */
private enum class HistoryTimeRange(val label: String) {
    ONE_WEEK("W"),
    ONE_MONTH("M"),
    THREE_MONTHS("3M"),
    SIX_MONTHS("6M"),
    ONE_YEAR("Y"),
    ALL("All")
}

/** Which per-workout number the bar chart plots. Everything here comes
 *  straight from real logged data. */
private enum class HistoryMetric(val label: String) {
    HEAVIEST_SET("Heaviest set"),
    EST_1RM("Est. 1RM"),
    TOTAL_VOLUME("Volume")
}

private fun metricValue(point: ExerciseHistoryPointResponse, metric: HistoryMetric, isBodyweight: Boolean): Float =
    when (metric) {
        HistoryMetric.HEAVIEST_SET -> if (isBodyweight) point.maxReps.toFloat() else Units.fromKg(point.maxWeightKg ?: 0.0).toFloat()
        HistoryMetric.EST_1RM -> Units.fromKg(bestE1rm(point)?.first ?: 0.0).toFloat()
        HistoryMetric.TOTAL_VOLUME -> Units.fromKg(point.totalVolumeKg).toFloat()
    }

private fun oneDecimal(value: Double): String = formatDecimal((value * 10).roundToInt() / 10.0)

/** The best set of a session: heaviest weight, then most reps at that weight.
 *  Drop sets are left out - they're lighter on purpose. */
private fun topSetOf(sets: List<SetEntryResponse>): SetEntryResponse? =
    sets.filterNot { it.isDrop }.ifEmpty { sets }
        .maxWithOrNull(compareBy<SetEntryResponse>({ it.weightKg ?: 0.0 }, { it.reps }))

/** One tile in the "Personal records" grid. */
private data class RecordTile(
    val label: String,
    val value: String,
    val unit: String,
    val detail: String,
    val highlight: Boolean = false
)

/** All-time records across every session (not filtered by the range picker). */
private fun personalRecords(history: ExerciseHistoryResponse): List<RecordTile> {
    val points = history.history
    // Records come from working sets - drop sets are lighter on purpose.
    val allSets = points.flatMap { point -> point.sets.filterNot { it.isDrop }.map { point.date to it } }
    if (allSets.isEmpty()) return emptyList()

    val weighted = allSets.filter { (it.second.weightKg ?: 0.0) > 0.0 }

    val heaviest = weighted.maxWithOrNull(compareBy({ it.second.weightKg ?: 0.0 }, { it.second.reps }))?.let { (date, set) ->
        RecordTile(
            label = if (history.isBodyweight) "HEAVIEST ADDED" else "HEAVIEST",
            value = Units.weightText(set.weightKg ?: 0.0),
            unit = "${Units.weightLabel} × ${set.reps}",
            detail = formatHistoryDateShort(date)
        )
    }

    val mostReps = allSets.maxWithOrNull(compareBy({ it.second.reps }, { it.second.weightKg ?: 0.0 }))?.let { (date, set) ->
        val weight = set.weightKg
        val at = if (weight == null || weight <= 0.0) {
            if (history.isBodyweight) "bodyweight" else ""
        } else {
            "@ ${Units.weightWithUnit(weight)}"
        }
        RecordTile(label = "MOST REPS", value = set.reps.toString(), unit = at, detail = formatHistoryDateShort(date))
    }

    val bestVolume = points.maxByOrNull { it.totalVolumeKg }?.takeIf { it.totalVolumeKg > 0.0 }?.let { point ->
        RecordTile(
            label = "BEST VOLUME",
            value = oneDecimal(Units.fromKg(point.totalVolumeKg)),
            unit = Units.weightLabel,
            detail = formatHistoryDateShort(point.date)
        )
    }

    // Estimated one-rep max (Epley: weight × (1 + reps / 30)). Only from
    // sets of 15 reps or fewer - the formula gets unreliable past that.
    val oneRepMax = if (history.isBodyweight) {
        null
    } else {
        weighted
            .filter { it.second.reps in 1..15 }
            .maxByOrNull { (it.second.weightKg ?: 0.0) * (1 + it.second.reps / 30.0) }
            ?.let { (_, set) ->
                val weight = set.weightKg ?: 0.0
                RecordTile(
                    label = "EST. 1RM",
                    value = oneDecimal(Units.fromKg(weight * (1 + set.reps / 30.0))),
                    unit = Units.weightLabel,
                    detail = "from ${Units.weightText(weight)} × ${set.reps}"
                )
            }
    }

    val ordered = if (history.isBodyweight) {
        listOfNotNull(mostReps, bestVolume, heaviest)
    } else {
        listOfNotNull(heaviest, mostReps, bestVolume, oneRepMax)
    }
    return ordered.mapIndexed { index, tile -> if (index == 0) tile.copy(highlight = true) else tile }
}

@Composable
private fun ExerciseHistoryContent(
    exerciseId: Int,
    exerciseName: String,
    history: ExerciseHistoryResponse,
    onSeeAll: () -> Unit,
    onOpenWorkout: (workoutId: Int) -> Unit,
    listState: LazyListState,
    topPadding: Dp
) {
    val points = history.history

    var selectedRange by rememberSaveable { mutableStateOf(HistoryTimeRange.THREE_MONTHS) }
    var selectedMetric by rememberSaveable { mutableStateOf(HistoryMetric.HEAVIEST_SET) }

    val records = remember(history) { personalRecords(history) }

    // Which sessions set a new best for the selected metric, worked out over
    // the WHOLE history (so a bar is only orange if it beat everything before
    // it, even sessions outside the selected range).
    val newBestFlags: List<Boolean> = remember(points, selectedMetric) {
        var best = Float.NEGATIVE_INFINITY
        points.map { point ->
            val value = metricValue(point, selectedMetric, history.isBodyweight)
            val isNewBest = value > best && value > 0f
            if (value > best) best = value
            isNewBest
        }
    }

    // (point, isNewBest) pairs inside the selected range, oldest first.
    val today = remember { LocalDate.now() }
    val cutoff: LocalDate? = when (selectedRange) {
        HistoryTimeRange.ONE_WEEK -> today.minusWeeks(1)
        HistoryTimeRange.ONE_MONTH -> today.minusMonths(1)
        HistoryTimeRange.THREE_MONTHS -> today.minusMonths(3)
        HistoryTimeRange.SIX_MONTHS -> today.minusMonths(6)
        HistoryTimeRange.ONE_YEAR -> today.minusYears(1)
        HistoryTimeRange.ALL -> null
    }
    val filtered: List<Pair<ExerciseHistoryPointResponse, Boolean>> = remember(points, newBestFlags, cutoff) {
        points.zip(newBestFlags).filter { (point, _) ->
            cutoff == null || runCatching { !LocalDate.parse(point.date).isBefore(cutoff) }.getOrDefault(true)
        }
    }

    // Sessions the user has opened; the most recent one starts open.
    val expanded = remember(exerciseName) { mutableStateMapOf<String, Boolean>() }

    val firstDate = points.firstOrNull()?.date

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = topPadding + 12.dp, bottom = 12.dp)
    ) {
        item {
            Text(
                text = exerciseName,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = AppTextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = buildString {
                    history.muscleGroup?.takeIf { it.isNotBlank() }?.let { append(it.uppercase()).append(" · ") }
                    append("${points.size} ${if (points.size == 1) "SESSION" else "SESSIONS"}")
                    if (firstDate != null) append(" SINCE ${formatHistoryDateShort(firstDate).uppercase()}")
                },
                style = MaterialTheme.typography.labelSmall,
                color = AppTextMuted
            )

            if (records.isNotEmpty()) {
                Spacer(modifier = Modifier.height(24.dp))
                SectionLabel("PERSONAL RECORDS")
                Spacer(modifier = Modifier.height(8.dp))
                RecordsGrid(records)
            }

            Spacer(modifier = Modifier.height(28.dp))

            // Est. 1RM needs weight on the bar, so bodyweight moves don't get it.
            val metrics = if (history.isBodyweight) {
                listOf(HistoryMetric.HEAVIEST_SET, HistoryMetric.TOTAL_VOLUME)
            } else {
                HistoryMetric.values().toList()
            }
            ExerciseChartCard(
                history = history,
                filtered = filtered,
                metrics = metrics,
                selectedMetric = selectedMetric,
                onMetric = { selectedMetric = it },
                selectedRange = selectedRange,
                onRange = { selectedRange = it },
                windowStart = cutoff
                    ?: points.firstOrNull()?.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    ?: today,
                today = today
            )

            Spacer(modifier = Modifier.height(28.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = points.size > 5, onClick = onSeeAll)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionLabel("RECENT SESSIONS · ${minOf(filtered.size, 5)} OF ${points.size}")
                Spacer(modifier = Modifier.weight(1f))
                if (points.size > 5) {
                    Text("See all", style = MaterialTheme.typography.labelMedium, color = AppAccent)
                    Icon(Icons.Filled.ChevronRight, contentDescription = "See all sessions", tint = AppAccent, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (filtered.isEmpty()) {
            item {
                Text(
                    text = "No sessions logged in this range.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppTextMuted
                )
            }
        } else {
            val newestFirst = filtered.reversed()
            val recent = newestFirst.take(5)
            items(recent.size) { index ->
                val (point, _) = recent[index]
                val key = "${point.date}|${point.totalVolumeKg}|${point.sets.size}"
                val isOpen = expanded[key] ?: (index == 0)
                SessionHistoryCard(
                    point = point,
                    isOpen = isOpen,
                    onToggle = { expanded[key] = !isOpen },
                    onOpenWorkout = { onOpenWorkout(point.workoutId) }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        item {
            Spacer(modifier = Modifier.height(20.dp))
            FormAndActivation(
                exerciseId = exerciseId,
                exerciseName = exerciseName,
                muscleGroup = history.muscleGroup,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text = text, style = MaterialTheme.typography.labelSmall, color = AppTextMuted)
}

/** 2-column grid of record tiles; the first (headline) record gets an orange outline. */
@Composable
private fun RecordsGrid(records: List<RecordTile>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        records.chunked(2).forEach { rowTiles ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowTiles.forEach { tile ->
                    RecordTileCard(tile = tile, modifier = Modifier.weight(1f))
                }
                if (rowTiles.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun RecordTileCard(tile: RecordTile, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .background(AppSurface, shape)
            .then(if (tile.highlight) Modifier.border(1.dp, AppAccent, shape) else Modifier)
            .padding(14.dp)
    ) {
        Text(
            text = tile.label,
            style = MaterialTheme.typography.labelSmall,
            color = if (tile.highlight) AppAccent else AppTextMuted
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = tile.value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = AppTextPrimary,
                maxLines = 1
            )
            if (tile.unit.isNotBlank()) {
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = tile.unit,
                    style = MaterialTheme.typography.labelMedium,
                    color = AppTextSecondary,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = tile.detail, style = MaterialTheme.typography.labelSmall, color = AppTextMuted, maxLines = 1)
    }
}

/** Metric toggle inside the chart card - the selected one gets a filled background. */
@Composable
private fun ChartChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) AppSurfaceVariant else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) AppTextPrimary else AppTextSecondary
        )
    }
}

/** Day/month, e.g. "29/9". */
private fun formatBarDate(iso: String): String = try {
    LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d/M"))
} catch (e: Exception) {
    iso
}

/** One session: date, PR badge and total volume, tap to show/hide the full
 *  set table. Collapsed, it shows the set count and the session's top set. */
@Composable
private fun SessionHistoryCard(point: ExerciseHistoryPointResponse, isOpen: Boolean, onToggle: () -> Unit, onOpenWorkout: () -> Unit) {
    val sets = point.sets.sortedBy { it.setNumber }
    val topSet = topSetOf(sets)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AppSurface)
            .clickable(onClick = onToggle)
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formatHistoryDate(point.date),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = AppTextPrimary
                )
                if (point.isPr) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "PR",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = AppOnAccent,
                        modifier = Modifier
                            .background(AppAccent, RoundedCornerShape(5.dp))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                }
            }
            Text(
                text = "${oneDecimal(Units.fromKg(point.totalVolumeKg))} ${Units.weightLabel}",
                style = MaterialTheme.typography.labelMedium,
                color = AppTextSecondary
            )
        }

        if (!isOpen) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = buildString {
                    val working = sets.count { !it.isDrop }
                    val drops = sets.size - working
                    append("$working ${if (working == 1) "set" else "sets"}")
                    if (drops > 0) append(" + $drops ${if (drops == 1) "drop" else "drops"}")
                    if (topSet != null) append(" · top ${formatSetLoad(topSet.weightKg).lowercase()} × ${topSet.reps}")
                    append("  ›")
                },
                style = MaterialTheme.typography.labelMedium,
                color = AppTextMuted
            )
        } else if (sets.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Text("SET", style = MaterialTheme.typography.labelSmall, color = AppTextMuted, modifier = Modifier.width(48.dp))
                Text("LOAD", style = MaterialTheme.typography.labelSmall, color = AppTextMuted, modifier = Modifier.weight(1f))
                Text("REPS", style = MaterialTheme.typography.labelSmall, color = AppTextMuted, textAlign = TextAlign.End, modifier = Modifier.width(56.dp))
            }
            Spacer(modifier = Modifier.height(4.dp))
            val labels = setLabels(sets.map { it.isDrop })
            sets.forEachIndexed { i, set ->
                // The session's top set is picked out in orange.
                val isTop = set === topSet
                val color = if (isTop) AppAccent else AppTextPrimary
                val weight = if (isTop) FontWeight.SemiBold else FontWeight.Normal
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp)
                ) {
                    // A drop shows "D", nudged in under its set.
                    Text(
                        text = labels[i],
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isTop || set.isDrop) AppAccent else AppTextMuted,
                        fontWeight = weight,
                        modifier = Modifier.width(48.dp).padding(start = if (set.isDrop) 12.dp else 0.dp)
                    )
                    Text(
                        text = formatSetLoad(set.weightKg),
                        style = MaterialTheme.typography.bodyMedium,
                        color = color,
                        fontWeight = weight,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = set.reps.toString(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = color,
                        fontWeight = weight,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(56.dp)
                    )
                }
            }
            // The whole workout this session was part of.
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Open workout  ›",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = AppAccent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenWorkout)
                    .padding(vertical = 6.dp)
            )
        }
    }
}

/** Mirrors WorkoutDetailScreen's formatLoad so the set table reads the
 *  same way here as it does on the workout detail screen. */
private fun formatSetLoad(weightKg: Double?): String {
    if (weightKg == null) return "-"
    return "${Units.weightText(weightKg)} ${Units.weightLabelUpper}"
}

/** Short form cues, written in plain words and keyed by muscle group. They are
 *  general reminders, not tied to one exercise and not personal advice. */
private object FormCues {
    private val chest = listOf(
        "Set your shoulder blades back and down against the bench before you start.",
        "Keep your wrists stacked over your elbows as you press.",
        "Lower with control to mid-chest, elbows about 45 degrees from your body.",
        "Press to full lockout and keep your back on the bench throughout."
    )
    private val back = listOf(
        "Start each rep by pulling your shoulder blades together.",
        "Think of driving your elbows back, not yanking with your hands.",
        "Keep your chest up and your lower back flat, no swinging.",
        "Pause for a beat at the squeeze, then lower slowly."
    )
    private val shoulders = listOf(
        "Stand or sit tall and brace your core before the first rep.",
        "Keep a slight bend in your elbows and lead with them, not your hands.",
        "Do not shrug the weight up; keep your neck long.",
        "Lower slowly, stopping when the muscle stays under tension."
    )
    private val arms = listOf(
        "Pin your upper arms in place so only the elbow moves.",
        "Use a weight you can lift without swinging your body.",
        "Squeeze hard at the top of each rep.",
        "Take two to three seconds to lower the weight."
    )
    private val legs = listOf(
        "Plant your whole foot and push through the middle of it.",
        "Keep your knees in line with your toes, not caving inward.",
        "Brace your core and keep your chest up and your back neutral.",
        "Go as deep as you can control, then drive up smoothly."
    )
    private val hinge = listOf(
        "Push your hips back first, with a soft bend in the knees.",
        "Keep the weight close and your back flat the whole way.",
        "Feel the stretch in the back of your legs on the way down.",
        "Finish by squeezing your glutes, without leaning back."
    )
    private val core = listOf(
        "Keep your lower back neutral and ribs pulled down.",
        "Breathe out as you work, in as you reset.",
        "Move slowly; do not use momentum to swing through.",
        "Stop the set when your form starts to slip."
    )
    private val calves = listOf(
        "Use the full range: a deep stretch at the bottom.",
        "Rise as high as you can and hold the top for a second.",
        "Keep your knees steady and move only at the ankle.",
        "Lower slowly instead of dropping."
    )
    private val general = listOf(
        "Brace your core before you start the first rep.",
        "Keep a neutral spine and move at a steady, controlled pace.",
        "Use the full range of motion you can control.",
        "Stop a rep or two short of failure on your heaviest sets."
    )

    fun cuesFor(muscleGroup: String?): List<String> = when (muscleGroup?.trim()?.lowercase()) {
        "chest" -> chest
        "back", "lats", "traps" -> back
        "shoulders", "delts" -> shoulders
        "biceps", "triceps", "forearms", "arms" -> arms
        "legs", "quads", "quadriceps" -> legs
        "hamstrings", "glutes" -> hinge
        "core", "abs", "abdominals" -> core
        "calves" -> calves
        else -> general
    }
}

/** FORM & ACTIVATION: always open, part of the page. The body map shades the
 *  muscles this exercise works (main = full colour, helping = faded), with
 *  named chips under it and a few short form cues. */
@Composable
private fun FormAndActivation(
    exerciseId: Int,
    exerciseName: String,
    muscleGroup: String?,
    modifier: Modifier = Modifier
) {
    val known = AppDataCache.exercises?.firstOrNull { it.id == exerciseId }
    val (primaryRegions, helpingRegions) = remember(exerciseId, known) {
        val taggedMain = known?.primaryMuscles.orEmpty().mapNotNull { regionOf(it) }.toSet()
        if (taggedMain.isNotEmpty()) {
            taggedMain to (known?.secondaryMuscles.orEmpty().mapNotNull { regionOf(it) }.toSet() - taggedMain)
        } else {
            val (p, s) = suggestedMuscles(exerciseName, muscleGroup)
            val main = p.mapNotNull { regionOf(it) }.toSet()
            main to (s.mapNotNull { regionOf(it) }.toSet() - main)
        }
    }
    val level: (BodyRegion) -> Float = { r ->
        when (r) {
            in primaryRegions -> 1f
            in helpingRegions -> 0.4f
            else -> 0f
        }
    }
    val mainLabels = primaryRegions.map { regionLabel(it) }.distinct()
    val helpingLabels = helpingRegions.map { regionLabel(it) }.distinct().filterNot { it in mainLabels }

    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.FitnessCenter,
                contentDescription = null,
                tint = AppAccent,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            SectionLabel("FORM & ACTIVATION")
        }
        Spacer(modifier = Modifier.height(10.dp))

        if (primaryRegions.isNotEmpty() || helpingRegions.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(AppSurface)
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                BodyMapPair(level = level, figureWidth = 84.dp)
            }
            Spacer(modifier = Modifier.height(14.dp))
            SectionLabel("WORKS")
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                mainLabels.forEach { MuscleChip(it, main = true) }
                helpingLabels.forEach { MuscleChip(it, main = false) }
            }
            Spacer(modifier = Modifier.height(18.dp))
        }

        SectionLabel("HOW TO DO IT")
        Spacer(modifier = Modifier.height(8.dp))
        val specific = ExerciseCues.forExercise(exerciseName)
        (specific ?: FormCues.cuesFor(muscleGroup)).forEachIndexed { i, cue ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier.size(22.dp).clip(RoundedCornerShape(7.dp)).background(AppSurfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${i + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = AppAccent
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(text = cue, style = MaterialTheme.typography.bodyMedium, color = AppTextSecondary)
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "General guidance, not personal advice.",
            style = MaterialTheme.typography.labelSmall,
            color = AppTextMuted
        )
    }
}

@Composable
private fun MuscleChip(label: String, main: Boolean) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(AppSurface)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(if (main) AppAccent else AppAccent.copy(alpha = 0.4f), RoundedCornerShape(50))
        )
        Spacer(modifier = Modifier.width(7.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (main) FontWeight.SemiBold else FontWeight.Normal,
            color = if (main) AppTextPrimary else AppTextSecondary
        )
    }
}

/** Every logged session of this exercise, newest first (opened from the
 *  chevron next to SESSION HISTORY). */
@Composable
private fun AllSessionsPage(
    exerciseName: String,
    history: ExerciseHistoryResponse,
    onOpenWorkout: (workoutId: Int) -> Unit,
    listState: LazyListState,
    topPadding: Dp
) {
    val newestFirst = remember(history) { history.history.reversed() }
    val expanded = remember(exerciseName) { mutableStateMapOf<String, Boolean>() }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = topPadding + 12.dp, bottom = 12.dp)
    ) {
        item {
            Text(
                text = exerciseName,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = AppTextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            SectionLabel("ALL SESSIONS · ${newestFirst.size}")
            Spacer(modifier = Modifier.height(14.dp))
        }
        items(newestFirst.size) { index ->
            val point = newestFirst[index]
            val key = "${point.date}|${point.totalVolumeKg}|${point.sets.size}"
            val isOpen = expanded[key] ?: false
            SessionHistoryCard(point = point, isOpen = isOpen, onToggle = { expanded[key] = !isOpen }, onOpenWorkout = { onOpenWorkout(point.workoutId) })
            Spacer(modifier = Modifier.height(8.dp))
        }
        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

private fun formatHistoryDate(iso: String): String {
    return try {
        LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d MMM yyyy"))
    } catch (e: Exception) {
        iso
    }
}

private fun formatHistoryDateShort(iso: String): String {
    return try {
        LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d MMM"))
    } catch (e: Exception) {
        iso
    }
}

// ---------------------------------------------------------------------------
// Progress chart card (metric toggle, summary header, chart, range picker)
// ---------------------------------------------------------------------------

/**
 * The exercise's progress chart, health-app style: a big summary number on
 * top that turns into the touched session while you scrub, the chart, and a
 * segmented range picker underneath. Heaviest set / Est. 1RM are a line
 * (bests get a solid dot); volume is bars, one per day for W/M, summed per
 * week for 3M/6M and per month for Y/All so long ranges stay readable.
 */
@Composable
private fun ExerciseChartCard(
    history: ExerciseHistoryResponse,
    filtered: List<Pair<ExerciseHistoryPointResponse, Boolean>>,
    metrics: List<HistoryMetric>,
    selectedMetric: HistoryMetric,
    onMetric: (HistoryMetric) -> Unit,
    selectedRange: HistoryTimeRange,
    onRange: (HistoryTimeRange) -> Unit,
    windowStart: LocalDate,
    today: LocalDate
) {
    val isBodyweight = history.isBodyweight
    val isVolume = selectedMetric == HistoryMetric.TOTAL_VOLUME
    val window = ChartWindow(if (windowStart.isAfter(today)) today else windowStart, today)
    val bucketDays = if (!isVolume) 1 else when (selectedRange) {
        HistoryTimeRange.ONE_WEEK, HistoryTimeRange.ONE_MONTH -> 1
        HistoryTimeRange.THREE_MONTHS, HistoryTimeRange.SIX_MONTHS -> 7
        HistoryTimeRange.ONE_YEAR, HistoryTimeRange.ALL -> 30
    }
    fun dateOf(point: ExerciseHistoryPointResponse): LocalDate =
        runCatching { LocalDate.parse(point.date) }.getOrNull() ?: today

    // Bars: sessions grouped into buckets (each is the sessions it holds).
    val buckets: List<Pair<LocalDate, List<Pair<ExerciseHistoryPointResponse, Boolean>>>> =
        remember(filtered, bucketDays, isVolume) {
            if (!isVolume) emptyList()
            else filtered.groupBy { chartBucketStart(dateOf(it.first), bucketDays) }.toList().sortedBy { it.first.toEpochDay() }
        }
    val chartPoints: List<ChartPoint> = remember(filtered, buckets, selectedMetric) {
        if (isVolume) {
            buckets.map { (start, group) ->
                ChartPoint(
                    date = start,
                    value = group.sumOf { metricValue(it.first, selectedMetric, isBodyweight).toDouble() }.toFloat(),
                    highlight = group.any { it.second }
                )
            }
        } else {
            filtered.map { (point, isNewBest) ->
                ChartPoint(dateOf(point), metricValue(point, selectedMetric, isBodyweight), isNewBest)
            }
        }
    }

    var selected by remember(selectedRange, selectedMetric) { mutableStateOf<Int?>(null) }
    val unit = if (selectedMetric == HistoryMetric.HEAVIEST_SET && isBodyweight) "reps" else Units.weightLabel
    fun valueText(v: Float): String =
        if (isVolume) String.format("%,d", v.roundToInt()) else oneDecimal(v.toDouble())

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(AppSurface, RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            metrics.forEach { metric ->
                ChartChip(text = metric.label, selected = metric == selectedMetric, onClick = { onMetric(metric) })
                Spacer(modifier = Modifier.width(4.dp))
            }
        }
        Spacer(modifier = Modifier.height(14.dp))

        val pick = selected?.takeIf { it in chartPoints.indices }
        when {
            chartPoints.isEmpty() -> ChartSummaryHeader(
                label = selectedMetric.label,
                value = "-",
                unit = "",
                caption = chartWindowCaption(window.start, window.end)
            )
            pick != null && isVolume -> {
                val (start, group) = buckets[pick]
                val caption = when (bucketDays) {
                    1 -> start.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy"))
                    7 -> "Week of ${start.format(DateTimeFormatter.ofPattern("d MMM yyyy"))}"
                    else -> start.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
                } + if (bucketDays > 1) " · ${group.size} ${if (group.size == 1) "session" else "sessions"}" else ""
                ChartSummaryHeader(
                    label = "Total volume",
                    labelColor = AppAccent,
                    value = valueText(chartPoints[pick].value),
                    unit = unit,
                    caption = caption
                )
            }
            pick != null -> {
                val point = filtered[pick].first
                val detail = lineTooltip(point, selectedMetric, isBodyweight).second
                ChartSummaryHeader(
                    label = if (filtered[pick].second) "${selectedMetric.label} · new best" else selectedMetric.label,
                    labelColor = AppAccent,
                    value = valueText(chartPoints[pick].value),
                    unit = unit,
                    caption = "${formatHistoryDate(point.date)} · $detail"
                )
            }
            else -> {
                val values = chartPoints.map { it.value }
                val label: String
                val value: Float
                if (isVolume) {
                    label = when (bucketDays) {
                        1 -> "Avg per session"
                        7 -> "Avg per week"
                        else -> "Avg per month"
                    }
                    value = values.average().toFloat()
                } else {
                    label = "Latest"
                    value = values.last()
                }
                val delta = if (!isVolume && values.size >= 2) values.last() - values.first() else 0f
                ChartSummaryHeader(
                    label = label,
                    value = valueText(value),
                    unit = unit,
                    caption = chartWindowCaption(window.start, window.end),
                    badge = if (abs(delta) >= 0.05f) {
                        "${if (delta > 0f) "+" else "−"}${oneDecimal(abs(delta).toDouble())} $unit"
                    } else null,
                    badgePositive = delta > 0f
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        if (isVolume) {
            HealthBarChart(
                points = chartPoints,
                window = window,
                bucketDays = bucketDays,
                selectedIndex = selected,
                onSelect = { selected = it },
                emptyText = "No sessions in this range."
            )
        } else {
            HealthLineChart(
                points = chartPoints,
                window = window,
                selectedIndex = selected,
                onSelect = { selected = it },
                showAllDots = chartPoints.size <= 40,
                emptyText = "No sessions in this range."
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        val ranges = HistoryTimeRange.values()
        ChartRangePicker(
            options = ranges.map { it.label },
            selectedIndex = ranges.indexOf(selectedRange),
            onSelect = { onRange(ranges[it]) }
        )
    }
}

// ---------------------------------------------------------------------------
// Metric helpers
// ---------------------------------------------------------------------------

/** Best estimated one-rep max of a session (Epley: weight × (1 + reps / 30)),
 *  from sets of 1-15 reps with weight on the bar, and the set it came from. */
private fun bestE1rm(point: ExerciseHistoryPointResponse): Pair<Double, SetEntryResponse>? =
    point.sets
        .filter { (it.weightKg ?: 0.0) > 0.0 && it.reps in 1..15 }
        .map { (it.weightKg ?: 0.0) * (1 + it.reps / 30.0) to it }
        .maxByOrNull { it.first }

/** What a tapped dot shows: "14/10 · top set" over "17.5 kg × 10". */
private fun lineTooltip(point: ExerciseHistoryPointResponse, metric: HistoryMetric, isBodyweight: Boolean): Pair<String, String> {
    val date = formatBarDate(point.date)
    return when (metric) {
        HistoryMetric.EST_1RM -> {
            val best = bestE1rm(point)
            "$date · est. 1RM" to (best?.let { (e1rm, set) ->
                "${oneDecimal(Units.fromKg(e1rm))} ${Units.weightLabel} (${Units.weightText(set.weightKg ?: 0.0)} × ${set.reps})"
            } ?: "-")
        }
        else -> {
            val top = topSetOf(point.sets)
            "$date · top set" to when {
                top == null -> "-"
                isBodyweight && (top.weightKg ?: 0.0) <= 0.0 -> "${point.maxReps} reps"
                else -> "${Units.weightWithUnit(top.weightKg ?: 0.0)} × ${top.reps}"
            }
        }
    }
}
