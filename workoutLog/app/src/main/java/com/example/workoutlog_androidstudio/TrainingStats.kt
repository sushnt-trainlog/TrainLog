package com.example.workoutlog_androidstudio

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/*
 * Training stats worked out on the phone from the finished-workout list
 * (WorkoutSummary.muscleSets): sets per muscle group this week against a
 * usual week, push vs pull balance, muscle groups that haven't been trained
 * lately, and the weekly-target streak. Pure functions, no UI - the
 * Progress tab's "This week" section shows them.
 *
 * Muscle names are the exercise list's, upper-cased (CHEST, LATS, ...).
 */

/** The groups "This week" counts, with the muscles in each. Abs left out -
 *  they turn up in everything. Same groups as the Progress tab's chips. */
internal val STATS_GROUPS: List<Pair<String, Set<String>>> = listOf(
    "Chest" to setOf("CHEST"),
    "Back" to setOf("LATS", "MIDDLE BACK", "LOWER BACK", "TRAPS"),
    "Shoulders" to setOf("SHOULDERS"),
    "Arms" to setOf("BICEPS", "TRICEPS", "FOREARMS"),
    "Legs" to setOf("QUADRICEPS", "HAMSTRINGS", "GLUTES", "CALVES", "ADDUCTORS", "ABDUCTORS")
)

private val PUSH = setOf("CHEST", "SHOULDERS", "TRICEPS")
private val PULL = setOf("LATS", "MIDDLE BACK", "TRAPS", "BICEPS")

/** How many past weeks make "a usual week". */
private const val USUAL_WEEKS = 4

/** A group not trained for this many days (while it usually is) gets named. */
private const val SKIPPED_AFTER_DAYS = 10

/** Push vs pull is called uneven when one side has this much more. */
private const val BALANCE_RATIO = 1.5

/** One group's sets: this week so far, and the average of the last 4 full
 *  weeks (null until there's at least one full week of history). */
data class GroupWeek(val group: String, val thisWeek: Int, val usual: Double?)

data class PushPull(val push: Int, val pull: Int) {
    /** "PUSH" or "PULL" when that side has 1.5x the other (with enough sets
     *  to judge), else null. */
    val ahead: String? get() = when {
        push + pull < 12 -> null
        push >= pull * BALANCE_RATIO -> "PUSH"
        pull >= push * BALANCE_RATIO -> "PULL"
        else -> null
    }
}

data class SkippedGroup(val group: String, val days: Long)

data class TrainingStats(
    val weeks: List<GroupWeek>,
    /** Last 28 days. */
    val pushPull: PushPull,
    /** Groups usually trained (2+ times in the 8 weeks before) but not in
     *  the last 10 days, longest gap first. */
    val skipped: List<SkippedGroup>,
    /** Weeks in a row on the weekly target (see weeksOnTarget). */
    val streakWeeks: Int,
    val daysThisWeek: Int,
    val target: Int
)

private fun WorkoutSummary.day(): LocalDate? = runCatching { LocalDate.parse(date) }.getOrNull()

private fun Map<String, Int>.setsIn(muscles: Set<String>): Int = filterKeys { it in muscles }.values.sum()

fun trainingStats(workouts: List<WorkoutSummary>, target: Int, today: LocalDate = LocalDate.now()): TrainingStats {
    val dated = workouts.mapNotNull { w -> w.day()?.let { it to w.muscleWork() } }
    val thisWeekStart = weekStartOf(today)

    // ---- Sets per group: this week vs a usual week ----
    val firstDay = dated.minOfOrNull { it.first }
    // Full weeks of history before this one, at most 4 - a new user's
    // "usual" is the weeks they've actually had.
    val fullWeeks = if (firstDay == null) 0
        else ChronoUnit.WEEKS.between(weekStartOf(firstDay), thisWeekStart).toInt().coerceIn(0, USUAL_WEEKS)
    val usualFrom = thisWeekStart.minusWeeks(fullWeeks.toLong())
    val weeks = STATS_GROUPS.map { (group, muscles) ->
        val now = dated.filter { !it.first.isBefore(thisWeekStart) }.sumOf { it.second.setsIn(muscles) }
        val usual = if (fullWeeks == 0) null else
            dated.filter { !it.first.isBefore(usualFrom) && it.first.isBefore(thisWeekStart) }
                .sumOf { it.second.setsIn(muscles) }.toDouble() / fullWeeks
        GroupWeek(group, now, usual)
    }

    // ---- Push vs pull, last 28 days ----
    val recent = dated.filter { !it.first.isBefore(today.minusDays(27)) }
    val pushPull = PushPull(recent.sumOf { it.second.setsIn(PUSH) }, recent.sumOf { it.second.setsIn(PULL) })

    // ---- Groups not trained lately ----
    val skipped = STATS_GROUPS.mapNotNull { (group, muscles) ->
        val days = dated.filter { it.second.setsIn(muscles) > 0 }.map { it.first }
        val last = days.maxOrNull() ?: return@mapNotNull null
        val gap = ChronoUnit.DAYS.between(last, today)
        if (gap < SKIPPED_AFTER_DAYS) return@mapNotNull null
        // Usually trained: at least twice in the 8 weeks before the gap.
        val before = days.count { !it.isBefore(last.minusWeeks(8)) }
        if (before < 2 || gap > 60) null else SkippedGroup(group, gap)
    }.sortedByDescending { it.days }

    val trainedDates = dated.map { it.first }.toSet()
    val daysThisWeek = trainedDates.count { !it.isBefore(thisWeekStart) && !it.isAfter(today) }
    return TrainingStats(
        weeks = weeks,
        pushPull = pushPull,
        skipped = skipped,
        streakWeeks = weeksOnTarget(trainedDates, target, today),
        daysThisWeek = daysThisWeek,
        target = target.coerceIn(1, 7)
    )
}
