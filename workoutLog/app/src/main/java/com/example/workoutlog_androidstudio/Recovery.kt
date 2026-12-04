package com.example.workoutlog_androidstudio

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * Recovery: how tired each muscle still is, hour by hour.
 *
 * 1. Each workout leaves fatigue on every shape it worked, in sets: a set
 *    counts fully for the exercise's main muscles and half for its helping
 *    muscles (the same credit as the workout body map, see [creditByRegion]),
 *    times how hard it was ([effortMultiplier]). Capped per workout.
 * 2. That fatigue fades from the moment the workout ended:
 *    remaining = fatigue x e^(-hours / tau), tau depending on the muscle's size.
 * 3. Everything still left from the last [RecoveryTuning.LOOKBACK_DAYS] days
 *    is added up, and turned into a percentage:
 *    recovered % = 100 x (1 - min(1, total / FULL_FATIGUE)).
 *
 * All the numbers live in [RecoveryTuning] - they're starting points, tune freely.
 */
object RecoveryTuning {
    /** Fatigue (in sets) that counts as 0% recovered. */
    const val FULL_FATIGUE = 6.0
    /** Most fatigue one workout can leave on one shape. */
    const val MAX_FATIGUE_PER_WORKOUT = 10.0
    /** At or above this the muscle is Ready ("optimal to train"). */
    const val READY_PERCENT = 85
    /** At or above this (and below Ready) it's Almost ready - still fine for Up next. */
    const val ALMOST_PERCENT = 60
    /** Workouts older than this are ignored (their fatigue is long gone). */
    const val LOOKBACK_DAYS = 7L

    /** Decay time constants, in hours: after tau hours ~37% of the fatigue is left. */
    const val TAU_SMALL_HOURS = 24.0   // arms, forearms, calves, abs
    const val TAU_MEDIUM_HOURS = 36.0  // chest, shoulders, upper back, lats
    const val TAU_LARGE_HOURS = 48.0   // quads, hamstrings, glutes, lower back

    /** Effort from RPE: RPE 7 -> 0.8, RPE 10 -> 1.1 (linear, clamped). No RPE -> 1.0. */
    const val EFFORT_AT_RPE7 = 0.8
    const val EFFORT_PER_RPE = 0.1
    const val EFFORT_MIN = 0.5
    const val EFFORT_MAX = 1.1

    /** When a workout has no end time (older server / queued offline),
     *  assume it ended at this hour of its day. */
    const val ASSUMED_END_HOUR = 18
}

enum class RecoveryState { READY, ALMOST, RECOVERING }

/** How hard a set was, from its RPE (null = not logged = 1.0). Warm-ups
 *  should count 0 once they're logged as such. */
fun effortMultiplier(rpe: Double?): Double {
    rpe ?: return 1.0
    val e = RecoveryTuning.EFFORT_AT_RPE7 + (rpe - 7.0) * RecoveryTuning.EFFORT_PER_RPE
    return e.coerceIn(RecoveryTuning.EFFORT_MIN, RecoveryTuning.EFFORT_MAX)
}

/** Decay time constant for a shape: bigger muscles take longer. */
fun recoveryTauHours(region: BodyRegion): Double = when (region) {
    BodyRegion.QUAD_OUTER, BodyRegion.QUAD_FRONT, BodyRegion.QUAD_INNER, BodyRegion.ADDUCTORS,
    BodyRegion.HAM_OUTER, BodyRegion.HAM_INNER, BodyRegion.GLUTES, BodyRegion.GLUTE_MED,
    BodyRegion.LOWER_BACK -> RecoveryTuning.TAU_LARGE_HOURS

    BodyRegion.UPPER_CHEST, BodyRegion.MID_CHEST, BodyRegion.LOWER_CHEST,
    BodyRegion.FRONT_DELT, BodyRegion.SIDE_DELT, BodyRegion.REAR_DELT,
    BodyRegion.UPPER_TRAPS, BodyRegion.MID_TRAPS, BodyRegion.UPPER_BACK,
    BodyRegion.LATS -> RecoveryTuning.TAU_MEDIUM_HOURS

    else -> RecoveryTuning.TAU_SMALL_HOURS
}

/** Fatigue one workout left on each shape, right when it ended. */
fun workoutFatigue(w: WorkoutSummary): Map<BodyRegion, Double> {
    val out = HashMap<BodyRegion, Double>()
    if (w.exerciseSets.isNotEmpty()) {
        // Same credit as the workout's own body map, weighted by effort.
        w.exerciseSets.groupBy { effortMultiplier(it.averageRpe) }.forEach { (effort, list) ->
            creditByRegion(list).forEach { (r, sets) -> out[r] = (out[r] ?: 0.0) + sets * effort }
        }
    } else {
        // Older server: only muscle groups are known.
        w.muscleSets.ifEmpty { w.tags.associateWith { 1 } }.forEach { (muscle, sets) ->
            regionsOfMuscle(muscle).forEach { r -> out[r] = (out[r] ?: 0.0) + sets }
        }
    }
    return out.filterValues { it > 0.0 }.mapValues { minOf(it.value, RecoveryTuning.MAX_FATIGUE_PER_WORKOUT) }
}

/** When the workout ended: the server's time, or [RecoveryTuning.ASSUMED_END_HOUR]
 *  on its day (never later than [now]). */
fun WorkoutSummary.endTime(now: LocalDateTime): LocalDateTime? {
    endedAt?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }?.let { return it }
    val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return null
    val assumed = day.atTime(RecoveryTuning.ASSUMED_END_HOUR, 0)
    return if (assumed.isAfter(now)) now else assumed
}

private const val READY_FATIGUE = RecoveryTuning.FULL_FATIGUE * (1.0 - RecoveryTuning.READY_PERCENT / 100.0)

fun recoveryPercent(fatigue: Double): Int =
    (100.0 * (1.0 - minOf(1.0, fatigue / RecoveryTuning.FULL_FATIGUE))).roundToInt()

fun recoveryState(percent: Int): RecoveryState = when {
    percent >= RecoveryTuning.READY_PERCENT -> RecoveryState.READY
    percent >= RecoveryTuning.ALMOST_PERCENT -> RecoveryState.ALMOST
    else -> RecoveryState.RECOVERING
}

/** Where every muscle stands at [at]. */
class RecoverySnapshot(private val fatigue: Map<BodyRegion, Double>, val at: LocalDateTime) {
    fun fatigueOf(region: BodyRegion): Double = fatigue[region] ?: 0.0
    fun percentOf(region: BodyRegion): Int = recoveryPercent(fatigueOf(region))
    fun stateOf(region: BodyRegion): RecoveryState = recoveryState(percentOf(region))

    /** Hours until the shape is Ready. Every workout's fatigue on one shape
     *  fades with the same tau, so the total does too: solve f·e^(-h/tau) = ready. */
    fun hoursUntilReady(region: BodyRegion): Double {
        val f = fatigueOf(region)
        return if (f <= READY_FATIGUE) 0.0 else recoveryTauHours(region) * ln(f / READY_FATIGUE)
    }

    /** Body-map shading: grey when Ready, otherwise orange by how tired. */
    fun levelOf(region: BodyRegion): Float =
        if (stateOf(region) == RecoveryState.READY) 0f
        else (fatigueOf(region) / RecoveryTuning.FULL_FATIGUE).coerceIn(0.25, 1.0).toFloat()

    // A muscle group (CHEST, LATS...) is as tired as its most tired shape.
    fun percentOfMuscle(muscle: String): Int =
        regionsOfMuscle(muscle).minOfOrNull { percentOf(it) } ?: 100
    fun stateOfMuscle(muscle: String): RecoveryState = recoveryState(percentOfMuscle(muscle))
    fun hoursUntilMuscleReady(muscle: String): Double =
        regionsOfMuscle(muscle).maxOfOrNull { hoursUntilReady(it) } ?: 0.0

    // A set of muscles (a split day, a Progress group): its weakest muscle.
    fun percentOfMuscles(muscles: Collection<String>): Int = muscles.minOfOrNull { percentOfMuscle(it) } ?: 100
    fun hoursUntilMusclesReady(muscles: Collection<String>): Double = muscles.maxOfOrNull { hoursUntilMuscleReady(it) } ?: 0.0

    /** Shapes that aren't Ready yet. */
    val notReady: Set<BodyRegion> get() = fatigue.keys.filter { stateOf(it) != RecoveryState.READY }.toSet()
}

/** Adds up what's left of every recent workout's fatigue at [at]. */
fun recoverySnapshot(workouts: List<WorkoutSummary>, at: LocalDateTime = LocalDateTime.now()): RecoverySnapshot {
    val total = HashMap<BodyRegion, Double>()
    workouts.forEach { w ->
        val end = w.endTime(at) ?: return@forEach
        val hours = max(0.0, Duration.between(end, at).toMinutes() / 60.0)
        if (hours > RecoveryTuning.LOOKBACK_DAYS * 24) return@forEach
        workoutFatigue(w).forEach { (r, f) ->
            total[r] = (total[r] ?: 0.0) + f * exp(-hours / recoveryTauHours(r))
        }
    }
    return RecoverySnapshot(total, at)
}

/** "Optimal to train now" / "Optimal to train in ~9h" / "... in ~2 days". */
fun optimalToTrainPhrase(hours: Double): String = when {
    hours <= 0.0 -> "Optimal to train now"
    hours < 1.0 -> "Optimal to train in under an hour"
    hours < 48.0 -> "Optimal to train in ~${hours.roundToInt()}h"
    else -> "Optimal to train in ~${(hours / 24.0).roundToInt()} days"
}

/** Short form for lists: "now", "~9h", "~2 days". */
fun optimalInShort(hours: Double): String = when {
    hours <= 0.0 -> "now"
    hours < 1.0 -> "<1h"
    hours < 48.0 -> "~${hours.roundToInt()}h"
    else -> "~${(hours / 24.0).roundToInt()} days"
}
