package com.example.workoutlog_androidstudio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.workoutlog_androidstudio.api.NetworkClient
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DayTextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** One weigh-in as the server sends it (always in kg). */
@Serializable
data class WeightEntryResponse(val id: Int, val date: String, val weightKg: Double)

/** Logging a weigh-in. [date] is an ISO day; null = today. */
@Serializable
data class WeightEntryRequest(val weightKg: Double, val date: String? = null)

/** After this many days without a weigh-in the weight shows as out of date. */
private const val STALE_AFTER_DAYS = 21L

private val ENTRY_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d/M", Locale.ENGLISH)

private fun oneDp(x: Double): String = formatDecimal(Math.round(x * 10) / 10.0)

private fun daysAgo(iso: String): Long? =
    runCatching { ChronoUnit.DAYS.between(LocalDate.parse(iso), LocalDate.now()) }.getOrNull()

private fun entryDateLabel(iso: String): String = when (daysAgo(iso)) {
    0L -> "Today"
    1L -> "Yesterday"
    else -> runCatching { LocalDate.parse(iso).format(ENTRY_DATE) }.getOrDefault(iso)
}

private fun weighedLabel(iso: String?): String = when (val d = iso?.let { daysAgo(it) }) {
    null -> "Not logged yet"
    0L -> "Weighed today"
    1L -> "Weighed yesterday"
    else -> "Last weighed $d days ago"
}

/**
 * Profile -> Weight: the current weight with a button to log a new one, the
 * trend (a 7-day average over the raw weigh-ins, so day-to-day water swings
 * don't look like progress or failure), every weigh-in, and the optional
 * weekly reminder. The profile's weight always follows the newest weigh-in
 * (the server keeps it in step).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeightScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var entries by remember { mutableStateOf<List<WeightEntryResponse>?>(null) } // newest first
    var profile by remember { mutableStateOf(AppDataCache.profile) }
    var loadFailed by remember { mutableStateOf(false) }
    var range by remember { mutableStateOf(1) } // 0 = 30 D, 1 = 90 D, 2 = ALL
    var showAll by remember { mutableStateOf(false) }
    var showLogSheet by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<WeightEntryResponse?>(null) }
    var showDayDialog by remember { mutableStateOf(false) }
    var showTimeDialog by remember { mutableStateOf(false) }
    var actionError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { WeightReminderStore.init(context) }

    suspend fun load() {
        try {
            val loaded = NetworkClient.workoutApi.getWeightEntries().sortedByDescending { it.date }
            entries = loaded
            WeightReminderStore.setLastWeighed(context, loaded.firstOrNull()?.date)
            val fresh = NetworkClient.workoutApi.getProfile()
            AppDataCache.replaceProfile(fresh)
            profile = fresh
            loadFailed = false
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            if (entries == null) loadFailed = true
        }
    }

    LaunchedEffect(Unit) { load() }

    val list = entries.orEmpty()
    val latest = list.firstOrNull()
    val first = list.lastOrNull()
    val currentKg = profile?.weightKg
    val targetKg = profile?.targetWeightKg
    val staleDays = latest?.let { daysAgo(it.date) }?.takeIf { it >= STALE_AFTER_DAYS }
    val isStale = staleDays != null

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppBackground)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 24.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BackChevronRow(onBack = onBack, label = "Profile")
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp, bottom = 40.dp)
        ) {
            Text(
                text = "Weight",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = AppTextPrimary
            )
            Spacer(modifier = Modifier.height(16.dp))

            // ---- Current weight + log button ----
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AppSurface, RoundedCornerShape(20.dp))
                    .padding(18.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "CURRENT", style = MaterialTheme.typography.labelSmall, color = AppTextMuted)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (currentKg != null) "${Units.weightText(currentKg)} ${Units.weightLabelUpper}" else "-",
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (isStale) AppTextSecondary else AppTextPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = weighedLabel(latest?.date),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isStale) AppTextMuted else AppTextSecondary
                        )
                    }
                    if (latest != null && first != null && list.size >= 2) {
                        val change = Units.fromKg(latest.weightKg - first.weightKg)
                        if (Math.abs(change) >= 0.05) {
                            Box(
                                modifier = Modifier
                                    .background(AppAccent.copy(alpha = 0.14f), RoundedCornerShape(50))
                                    .padding(horizontal = 9.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "${if (change > 0) "+" else "−"}${oneDp(Math.abs(change))} ${Units.weightLabelUpper}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = AppAccent
                                )
                            }
                        }
                    }
                }

                if (targetKg != null && currentKg != null) {
                    Spacer(modifier = Modifier.height(14.dp))
                    if (isStale) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(AppSurfaceVariant, RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = "Your target is ${Units.weightWithUnit(targetKg)}. Weigh in to see how far you are.",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppTextSecondary
                            )
                        }
                    } else {
                        val startKg = first?.weightKg ?: currentKg
                        val totalGap = Math.abs(targetKg - startKg)
                        val reached = if (targetKg < startKg) currentKg <= targetKg else currentKg >= targetKg
                        // How much of the way from the start weight to the target (either
                        // direction); moving the wrong way counts as 0.
                        val progress = when {
                            reached -> 1f
                            totalGap < 0.05 -> 0f
                            else -> ((startKg - currentKg) / (startKg - targetKg)).toFloat().coerceIn(0f, 1f)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(AppSurfaceVariant)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progress)
                                    .height(6.dp)
                                    .background(AppAccent, RoundedCornerShape(3.dp))
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Start ${Units.weightWithUnit(startKg)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppTextMuted,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (reached) "Target reached" else "${oneDp(Math.abs(Units.fromKg(targetKg - currentKg)))} ${Units.weightLabel} to target (${Units.weightText(targetKg)})",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = AppAccent
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = { showLogSheet = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = AppAccent, contentColor = AppOnAccent)
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isStale) "UPDATE WEIGHT" else "LOG WEIGHT",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                actionError?.let {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = it, style = MaterialTheme.typography.bodySmall, color = AppTextSecondary)
                }
            }

            // ---- Trend ----
            if (list.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                UnitToggle(
                    options = listOf("30 D", "90 D", "ALL"),
                    selectedIndex = range,
                    onSelect = { range = it },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                val oldestShown = when (range) {
                    0 -> LocalDate.now().minusDays(30)
                    1 -> LocalDate.now().minusDays(90)
                    else -> LocalDate.MIN
                }
                val shown = list
                    .filter { runCatching { !LocalDate.parse(it.date).isBefore(oldestShown) }.getOrDefault(true) }
                    .sortedBy { it.date }
                val weekAverage = latest?.let { newest ->
                    val newestDay = LocalDate.parse(newest.date)
                    list.filter { ChronoUnit.DAYS.between(LocalDate.parse(it.date), newestDay) in 0L..6L }
                        .map { it.weightKg }.average()
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AppSurface, RoundedCornerShape(20.dp))
                        .padding(16.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "7-DAY AVERAGE", style = MaterialTheme.typography.labelSmall, color = AppTextMuted)
                            Text(
                                text = weekAverage?.let { "${oneDp(Units.fromKg(it))} ${Units.weightLabel}" } ?: "-",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = AppTextPrimary
                            )
                        }
                        if (targetKg != null) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(text = "TARGET", style = MaterialTheme.typography.labelSmall, color = AppTextMuted)
                                Text(
                                    text = Units.weightWithUnit(targetKg),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = AppTextSecondary
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    WeightChart(entries = shown, targetKg = targetKg, modifier = Modifier.fillMaxWidth().height(140.dp))
                }

                // ---- Entries ----
                Text(
                    text = "ENTRIES · ${list.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTextMuted,
                    modifier = Modifier.padding(top = 24.dp, bottom = 10.dp)
                )
                val visible = if (showAll) list else list.take(5)
                visible.forEachIndexed { index, entry ->
                    val older = list.getOrNull(list.indexOf(entry) + 1)
                    SwipeToDeleteBox(
                        onRequestDelete = { pendingDelete = entry },
                        contentDescription = "Delete weigh-in",
                        cornerRadius = 14.dp,
                        modifier = Modifier.padding(bottom = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(AppSurface)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = entryDateLabel(entry.date),
                                style = MaterialTheme.typography.bodyMedium,
                                color = AppTextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = Units.weightWithUnit(entry.weightKg),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = AppTextPrimary
                            )
                            val change = older?.let { Units.fromKg(entry.weightKg - it.weightKg) }
                            Text(
                                text = change?.takeIf { Math.abs(it) >= 0.05 }
                                    ?.let { "${if (it > 0) "+" else "−"}${oneDp(Math.abs(it))}" }
                                    ?: "",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = AppAccent,
                                textAlign = TextAlign.End,
                                modifier = Modifier.width(56.dp)
                            )
                        }
                    }
                }
                if (list.size > 5) {
                    TextButton(onClick = { showAll = !showAll }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (showAll) "SHOW FEWER" else "SHOW ALL ENTRIES",
                            color = AppAccent,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else if (loadFailed) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Couldn't load your weigh-ins. Check your connection and try again.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTextSecondary
                )
            } else if (entries != null) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Log your first weigh-in to start your trend.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppTextSecondary
                )
            }

            // ---- Weekly reminder ----
            Text(
                text = "WEEKLY REMINDER",
                style = MaterialTheme.typography.labelSmall,
                color = AppTextMuted,
                modifier = Modifier.padding(top = 24.dp, bottom = 10.dp)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppSurface)
            ) {
                ReminderRow(
                    title = "Remind me weekly",
                    subtitle = "A quiet nudge to weigh in",
                    onClick = { WeightReminderStore.update(context, enabled = !WeightReminderStore.enabled) }
                ) {
                    Switch(
                        checked = WeightReminderStore.enabled,
                        onCheckedChange = { WeightReminderStore.update(context, enabled = it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = AppOnAccent,
                            checkedTrackColor = AppAccent,
                            uncheckedThumbColor = AppTextMuted,
                            uncheckedTrackColor = AppSurfaceVariant,
                            uncheckedBorderColor = AppBorder
                        )
                    )
                }
                if (WeightReminderStore.enabled) {
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(AppBorder))
                    ReminderRow(title = "Day", subtitle = null, onClick = { showDayDialog = true }) {
                        Text(
                            text = WeightReminderStore.day.getDisplayName(DayTextStyle.FULL, Locale.ENGLISH),
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppTextSecondary
                        )
                    }
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(AppBorder))
                    ReminderRow(title = "Time", subtitle = null, onClick = { showTimeDialog = true }) {
                        Text(
                            text = formatGymTime(context, WeightReminderStore.hour, WeightReminderStore.minute),
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppTextSecondary
                        )
                    }
                }
            }
        }
    }

    // ---- Log sheet ----
    LogWeightSheet(
        visible = showLogSheet,
        startKg = currentKg,
        lastEntry = latest,
        onDismiss = { showLogSheet = false },
        onSave = { kg, date ->
            showLogSheet = false
            actionError = null
            scope.launch {
                try {
                    NetworkClient.workoutApi.addWeightEntry(WeightEntryRequest(weightKg = kg, date = date.toString()))
                    load()
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    actionError = serverRefusal(e) ?: "Couldn't save your weight. Check your connection and try again."
                }
            }
        }
    )

    // ---- Delete confirmation ----
    pendingDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = AppSurface,
            title = { Text("Delete this weigh-in?", color = AppTextPrimary, style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    "${Units.weightWithUnit(entry.weightKg)} on ${entryDateLabel(entry.date)} will be removed.",
                    color = AppTextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    actionError = null
                    scope.launch {
                        try {
                            NetworkClient.workoutApi.deleteWeightEntry(entry.id)
                            load()
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            actionError = "Couldn't delete that weigh-in. Check your connection and try again."
                        }
                    }
                }) { Text("Delete", color = AppDanger) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel", color = AppTextSecondary) } }
        )
    }

    // ---- Reminder day / time ----
    if (showDayDialog) {
        AlertDialog(
            onDismissRequest = { showDayDialog = false },
            containerColor = AppSurface,
            title = { Text("Which day?", color = AppTextPrimary, style = MaterialTheme.typography.titleMedium) },
            text = {
                Column {
                    DayOfWeek.values().forEach { d ->
                        val selected = d == WeightReminderStore.day
                        Text(
                            text = d.getDisplayName(DayTextStyle.FULL, Locale.ENGLISH),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) AppAccent else AppTextPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    WeightReminderStore.update(context, day = d)
                                    showDayDialog = false
                                }
                                .padding(vertical = 10.dp)
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showDayDialog = false }) { Text("Cancel", color = AppTextSecondary) } }
        )
    }
    if (showTimeDialog) {
        val state = rememberTimePickerState(
            initialHour = WeightReminderStore.hour,
            initialMinute = WeightReminderStore.minute,
            is24Hour = android.text.format.DateFormat.is24HourFormat(context)
        )
        AlertDialog(
            onDismissRequest = { showTimeDialog = false },
            containerColor = AppSurface,
            title = { Text("What time?", color = AppTextPrimary, style = MaterialTheme.typography.titleMedium) },
            text = { TimePicker(state = state) },
            confirmButton = {
                TextButton(onClick = {
                    showTimeDialog = false
                    WeightReminderStore.update(context, hour = state.hour, minute = state.minute)
                }) { Text("Save", color = AppAccent) }
            },
            dismissButton = { TextButton(onClick = { showTimeDialog = false }) { Text("Cancel", color = AppTextSecondary) } }
        )
    }
}

@Composable
private fun ReminderRow(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = AppTextPrimary)
            if (subtitle != null) {
                Text(text = subtitle, style = MaterialTheme.typography.labelMedium, color = AppTextMuted)
            }
        }
        trailing()
    }
}

/**
 * The "Log weight" sheet: your last weight is already in the box, so a small
 * change is a tap or two. Type a number or use the - / + buttons (0.1 at a
 * time), pick today, yesterday or any earlier day, and save.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LogWeightSheet(
    visible: Boolean,
    startKg: Double?,
    lastEntry: WeightEntryResponse?,
    onDismiss: () -> Unit,
    onSave: (kg: Double, date: LocalDate) -> Unit
) {
    var text by remember(visible) { mutableStateOf(startKg?.let { Units.weightText(it) } ?: "") }
    var date by remember(visible) { mutableStateOf(LocalDate.now()) }
    var showPicker by remember { mutableStateOf(false) }

    val kg = Units.kgFromInput(text, startKg)
    val valid = kg != null && kg in 20.0..400.0

    fun nudge(delta: Double) {
        val current = text.toDoubleOrNull() ?: 0.0
        val next = (Math.round((current + delta) * 10) / 10.0).coerceAtLeast(0.0)
        text = formatDecimal(next)
    }

    AppBottomSheet(visible = visible, onDismissRequest = onDismiss) {
        Text("Log weight", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = AppTextPrimary)
        if (lastEntry != null) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Last: ${Units.weightWithUnit(lastEntry.weightKg)}, ${entryDateLabel(lastEntry.date).lowercase()}",
                style = MaterialTheme.typography.bodySmall,
                color = AppTextSecondary
            )
        }
        Spacer(modifier = Modifier.height(20.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StepButton(icon = Icons.Filled.Remove, description = "Less") { nudge(-0.1) }
            Column(
                modifier = Modifier.padding(horizontal = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { v -> text = v.replace(',', '.').filter { it.isDigit() || it == '.' }.take(6) },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = AppTextPrimary,
                        fontSize = 48.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center
                    ),
                    cursorBrush = SolidColor(AppAccent),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.width(150.dp)
                )
                Text(text = Units.weightLabel, style = MaterialTheme.typography.labelMedium, color = AppTextSecondary)
            }
            StepButton(icon = Icons.Filled.Add, description = "More") { nudge(0.1) }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            val today = LocalDate.now()
            DateChip("Today", date == today) { date = today }
            DateChip("Yesterday", date == today.minusDays(1)) { date = today.minusDays(1) }
            val other = date != today && date != today.minusDays(1)
            DateChip(if (other) date.format(ENTRY_DATE) else "Pick date", other) { showPicker = true }
        }
        Spacer(modifier = Modifier.height(18.dp))
        Button(
            onClick = { if (valid) onSave(kg!!, date) },
            enabled = valid,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = AppAccent,
                contentColor = AppOnAccent,
                disabledContainerColor = AppSurfaceVariant,
                disabledContentColor = AppTextMuted
            )
        ) {
            Text("SAVE", fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(8.dp))
    }

    if (showPicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    !Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate().isAfter(LocalDate.now())
            }
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let {
                        date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    showPicker = false
                }) { Text("OK", color = AppAccent) }
            },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text("Cancel", color = AppTextSecondary) } }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@Composable
private fun StepButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(AppSurfaceVariant)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = AppTextPrimary, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun DateChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) AppAccent.copy(alpha = 0.14f) else AppSurfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) AppAccent else AppTextSecondary
        )
    }
}

/**
 * Weigh-ins as grey dots, with a 7-day average line over them (each point is
 * the mean of the weigh-ins within 3 days either side) and a dashed target
 * line. [entries] is oldest first.
 */
@Composable
private fun WeightChart(entries: List<WeightEntryResponse>, targetKg: Double?, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = AppTextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    if (entries.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text("No weigh-ins in this range.", style = MaterialTheme.typography.bodySmall, color = AppTextMuted)
        }
        return
    }
    val days = entries.map { LocalDate.parse(it.date).toEpochDay() }
    val values = entries.map { Units.fromKg(it.weightKg) }
    val average = days.indices.map { i ->
        val near = days.indices.filter { Math.abs(days[it] - days[i]) <= 3 }
        near.map { values[it] }.average()
    }
    val target = targetKg?.let { Units.fromKg(it) }
    val low = (values + listOfNotNull(target)).min()
    val high = (values + listOfNotNull(target)).max()
    val pad = Math.max(0.5, (high - low) * 0.12)
    val yMin = low - pad
    val yMax = high + pad
    val firstDay = days.first()
    val daySpan = Math.max(1L, days.last() - firstDay).toFloat()

    Canvas(modifier = modifier) {
        val inset = 8.dp.toPx()
        val w = size.width - inset * 2
        val h = size.height - inset * 2
        fun x(day: Long): Float = if (days.size == 1) size.width / 2f else inset + (day - firstDay) / daySpan * w
        fun y(v: Double): Float = inset + ((yMax - v) / (yMax - yMin)).toFloat() * h

        if (target != null) {
            val ty = y(target)
            drawLine(
                color = AppTextMuted,
                start = Offset(inset, ty),
                end = Offset(size.width - inset, ty),
                strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
            )
            val layout = measurer.measure("TARGET ${formatDecimal(Math.round(target * 10) / 10.0)}", labelStyle)
            drawText(layout, topLeft = Offset(size.width - inset - layout.size.width, ty - layout.size.height - 2.dp.toPx()))
        }
        days.indices.forEach { i ->
            drawCircle(AppTextMuted, radius = 2.5.dp.toPx(), center = Offset(x(days[i]), y(values[i])))
        }
        if (days.size >= 2) {
            val path = Path()
            days.indices.forEach { i ->
                val px = x(days[i])
                val py = y(average[i])
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            drawPath(path, AppAccent, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val last = days.lastIndex
        drawCircle(AppAccent, radius = 4.dp.toPx(), center = Offset(x(days[last]), y(average[last])))
    }
}
