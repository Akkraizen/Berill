package dev.akkraizen.berill.plugins.workouts.data

import dev.akkraizen.berill.api.Item
import dev.akkraizen.berill.api.ui.toDateOrNull
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

enum class DayStatus { DONE, STARTED, MISSED, PLANNED }

/** How a whole week went: every day done, some, none though the week is over, or not yet. */
enum class WeekState { DONE, PARTIAL, MISSED, UPCOMING, EMPTY }

/** One training day of a cycle week: what was planned and what the journal recorded for it. */
data class DayProgress(
  val day: Int,
  val status: DayStatus,
  val logId: String?,
  val plannedSets: Int,
  val doneSets: Int,
  val plannedTonnage: Double,
  val tonnage: Double,
)

data class WeekProgress(val week: Int, val days: List<DayProgress>, val ended: Boolean = false) {
  val state: WeekState
    get() = when {
      days.isEmpty() -> WeekState.EMPTY
      doneDays == days.size -> WeekState.DONE
      days.any { it.status == DayStatus.DONE || it.status == DayStatus.STARTED } -> WeekState.PARTIAL
      ended -> WeekState.MISSED
      else -> WeekState.UPCOMING
    }

  val doneDays get() = days.count { it.status == DayStatus.DONE }
  val missedDays get() = days.count { it.status == DayStatus.MISSED }
  val plannedSets get() = days.sumOf { it.plannedSets }
  val doneSets get() = days.sumOf { it.doneSets }
  val plannedTonnage get() = days.sumOf { it.plannedTonnage }
  val tonnage get() = days.sumOf { it.tonnage }
}

/** The day to train next: the first one the journal has nothing for yet, or null once every day has a workout. */
fun WeekProgress.nextDay(): Int? = days.firstOrNull { it.status == DayStatus.PLANNED }?.day

fun cycleSource(cycleId: String, week: Int, day: Int) = "cycle:$cycleId:$week:$day"

/** The week has ended once its seventh day is behind [today]; without a start date no week ever ends. */
fun Cycle.weekEnded(week: Int, today: LocalDate): Boolean {
  val start = start.toDateOrNull() ?: return false
  return start.daysUntil(today) >= week * 7
}

fun Cycle.weekProgress(
  cycleId: String,
  week: Int,
  logs: List<Item<WorkoutLog>>,
  maxes: Map<String, Double>,
  rounding: Double,
  today: LocalDate,
): WeekProgress {
  val ended = weekEnded(week, today)
  val days = daysForWeek(week).mapIndexed { d, day ->
    val planned = day.exercises.indices.map { planned(week, d, it, maxes, rounding) }
    val source = cycleSource(cycleId, week, d)
    val log = logs.filter { it.value.source == source }
      .maxWithOrNull(
        compareBy<Item<WorkoutLog>> {
          it.value.finished
        }.thenBy { it.value.doneSets() }.thenBy { it.value.createdAt },
      )
    DayProgress(
      day = d,
      status = when {
        log?.value?.finished == true -> DayStatus.DONE
        log != null -> DayStatus.STARTED
        ended -> DayStatus.MISSED
        else -> DayStatus.PLANNED
      },
      logId = log?.id,
      plannedSets = planned.sumOf { it.sets },
      doneSets = log?.value?.doneSets() ?: 0,
      plannedTonnage = planned.sumOf { it.plannedTonnage() },
      tonnage = log?.value?.tonnage() ?: 0.0,
    )
  }
  return WeekProgress(week, days, ended)
}

fun Cycle.progress(
  cycleId: String,
  logs: List<Item<WorkoutLog>>,
  maxes: Map<String, Double>,
  rounding: Double,
  today: LocalDate,
): List<WeekProgress> {
  val own = logs.filter { it.value.source?.startsWith("cycle:$cycleId:") == true }
  return (1..weeks.coerceAtLeast(1)).map { weekProgress(cycleId, it, own, maxes, rounding, today) }
}

internal fun PlannedExercise.plannedTonnage(): Double {
  if (durationSeconds != null)
    return 0.0
  val w = weight ?: return 0.0
  return w * sets * (targetReps(reps) ?: 0)
}
