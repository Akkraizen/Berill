package dev.akkraizen.berill.plugins.workouts.data

import dev.akkraizen.berill.api.ui.toDateOrNull
import kotlinx.datetime.LocalDate

/** Whether two names mean one exercise: equal ignoring case, or aliases of the same built-in exercise. */
fun sameExercise(a: String, b: String): Boolean {
  val x = a.trim().lowercase()
  val y = b.trim().lowercase()
  if (x.isEmpty() || y.isEmpty())
    return false
  if (x == y)
    return true
  return builtinExercises().any { it.matches(a) && it.matches(b) }
}

data class BestSet(val weight: Double, val reps: Int, val estimate: Double)

/**
 * The done set with the highest estimated 1RM. Sets past [MAX_ESTIMATE_REPS] are left out:
 * the formulas overshoot there, and a light set of twenty should not raise a max.
 */
fun LoggedExercise.bestSet(): BestSet? = sets
  .filter { it.done && (it.weight ?: 0.0) > 0 && (it.reps ?: 0) in 1..MAX_ESTIMATE_REPS }
  .mapNotNull { set -> estimateOneRepMax(set.weight!!, set.reps!!)?.let { BestSet(set.weight, set.reps, it) } }
  .maxByOrNull { it.estimate }

/** A saved 1RM that the journal shows was beaten, by [set] on [date]. */
data class MaxSuggestion(val exercise: String, val current: Double, val suggested: Double, val set: BestSet, val date: String)

/**
 * Saved 1RMs that sets logged since [since] beat by at least [MIN_GAIN] kg, the biggest gain first.
 * A suggestion turned down stays quiet until a set beats the value it offered ([dismissed]).
 */
fun maxSuggestions(
  logs: List<WorkoutLog>,
  maxes: Map<String, Double>,
  dismissed: Map<String, Double> = emptyMap(),
  since: LocalDate? = null,
): List<MaxSuggestion> {
  val recent = logs.filter { log -> since == null || log.date.toDateOrNull()?.let { it >= since } == true }
  return maxes.mapNotNull { (name, current) ->
    val (best, date) = recent
      .flatMap { log ->
        log.exercises.filter { sameExercise(it.name, name) }.mapNotNull { e -> e.bestSet()?.let { it to log.date } }
      }
      .maxByOrNull { it.first.estimate } ?: return@mapNotNull null
    val suggested = roundTo(best.estimate, MAX_STEP)
    val turnedDown = dismissed.entries.firstOrNull { sameExercise(it.key, name) }?.value
    if (suggested < current + MIN_GAIN || turnedDown != null && suggested <= turnedDown)
      null
    else
      MaxSuggestion(name, current, suggested, best, date)
  }.sortedByDescending { it.suggested - it.current }
}

/** An exercise whose best set this time beats every earlier one. */
data class WorkoutRecord(val exercise: String, val set: BestSet, val previous: Double)

data class WorkoutSummary(
  val doneSets: Int,
  val totalSets: Int,
  val tonnage: Double,
  /** The last finished time this workout was done: the same cycle day or program day, else the same title. */
  val previous: WorkoutLog?,
  val records: List<WorkoutRecord>,
)

/** What a finished workout came to, measured against [others], the rest of the journal. */
fun workoutSummary(log: WorkoutLog, others: List<WorkoutLog>): WorkoutSummary {
  val earlier = others.filter { it.isBefore(log) }
  val previous = earlier
    .filter { it.finished }
    .filter { other ->
      if (log.source != null)
        sameDay(other.source, log.source)
      else
        log.title.isNotBlank() && other.title.trim().equals(log.title.trim(), ignoreCase = true)
    }
    .maxWithOrNull(compareBy<WorkoutLog> { it.date }.thenBy { it.createdAt })
  val records = log.exercises.mapNotNull { exercise ->
    val best = exercise.bestSet() ?: return@mapNotNull null
    val before = earlier
      .flatMap { other -> other.exercises.filter { sameExercise(it.name, exercise.name) } }
      .mapNotNull { it.bestSet()?.estimate }
      .maxOrNull() ?: return@mapNotNull null
    if (best.estimate > before + RECORD_EPSILON)
      WorkoutRecord(exercise.name, best, before)
    else
      null
  }
  return WorkoutSummary(log.doneSets(), log.totalSets(), log.tonnage(), previous, records)
}

/**
 * Whether two sources name the same day of the same plan. A cycle day is the same in every week
 * ("cycle:id:week:day" with the week left out), so this week's bench day is compared with last week's.
 */
private fun sameDay(a: String?, b: String): Boolean {
  if (a == null)
    return false
  if (a.startsWith(CYCLE_PREFIX) && b.startsWith(CYCLE_PREFIX)) {
    val x = a.split(':')
    val y = b.split(':')
    return x.size == 4 && y.size == 4 && x[1] == y[1] && x[3] == y[3]
  }
  return a == b
}

private const val CYCLE_PREFIX = "cycle:"

private fun WorkoutLog.isBefore(other: WorkoutLog): Boolean =
  date < other.date || date == other.date && createdAt < other.createdAt

const val MAX_ESTIMATE_REPS = 12
const val MAX_STEP = 0.5
const val MIN_GAIN = 1.0
private const val RECORD_EPSILON = 0.01
