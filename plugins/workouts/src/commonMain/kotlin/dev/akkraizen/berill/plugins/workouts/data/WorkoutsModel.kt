package dev.akkraizen.berill.plugins.workouts.data

import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.TodayItem
import dev.akkraizen.berill.api.TodayKind
import dev.akkraizen.berill.api.TodaySource
import dev.akkraizen.berill.api.ui.formatDecimal
import dev.akkraizen.berill.api.ui.nowMillis
import dev.akkraizen.berill.api.ui.toDateOrNull
import dev.akkraizen.berill.api.ui.today
import dev.akkraizen.berill.plugins.workouts.WorkoutsPlugin
import dev.akkraizen.berill.plugins.workouts.i18n.WorkoutsText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.serialization.Serializable
import kotlin.math.floor
import kotlin.math.round

@Serializable
data class Exercise(
  val name: String = "",
  val sets: Int = 3,
  val reps: String = "8",
  val weight: Double? = null,
  val percent: Double? = null,
  val note: String? = null,
  val durationSeconds: Int? = null,
  val durationPerSet: Boolean = false,
  val restSeconds: Int = 60,
)

@Serializable
data class WorkoutDay(val title: String = "", val exercises: List<Exercise> = emptyList())

@Serializable
data class Program(
  val title: String = "",
  val days: List<WorkoutDay> = emptyList(),
  val notes: String? = null,
  val createdAt: Long = 0,
)

@Serializable
data class Progression(val kind: String = PROGRESSION_KG, val step: Double = 2.5, val repsStep: Int = 0)

const val PROGRESSION_KG = "kg"
const val PROGRESSION_PERCENT = "percent"
const val PROGRESSION_NONE = "none"

@Serializable
data class ExerciseOverride(
  val sets: Int? = null,
  val reps: String? = null,
  val weight: Double? = null,
  val durationSeconds: Int? = null,
  val percent: Double? = null,
)

@Serializable
data class Cycle(
  val title: String = "",
  val weeks: Int = 4,
  val start: String? = null,
  val days: List<WorkoutDay> = emptyList(),
  val progression: Progression = Progression(),
  val deloadLast: Boolean = false,
  val overrides: Map<String, ExerciseOverride> = emptyMap(),
  val createdAt: Long = 0,
  val weekPrograms: Map<Int, ProgramWeek> = emptyMap(),
)

@Serializable
data class ProgramWeek(val title: String = "", val days: List<WorkoutDay> = emptyList(), val programId: String? = null)

const val MAX_PROGRAM_DAYS = 7

internal fun List<WorkoutDay>.appendDay(day: WorkoutDay): List<WorkoutDay> =
  if (size < MAX_PROGRAM_DAYS) this + day else this

fun Cycle.daysForWeek(week: Int): List<WorkoutDay> = weekPrograms[week]?.days ?: days

/** A run of consecutive weeks that share one plan; [plan] is null where the cycle's own day template applies. */
data class WeekSpan(val from: Int, val to: Int, val plan: ProgramWeek?)

fun Cycle.weekSpans(): List<WeekSpan> {
  val spans = mutableListOf<WeekSpan>()
  for (week in 1..weeks.coerceAtLeast(1)) {
    val plan = weekPrograms[week]
    val last = spans.lastOrNull()
    if (last != null && last.to == week - 1 && last.plan == plan)
      spans[spans.lastIndex] = last.copy(to = week)
    else
      spans += WeekSpan(week, week, plan)
  }
  return spans
}

/** Weeks of the same program share a key wherever they recur; null is the cycle's own template. */
internal val WeekSpan.programKey: String?
  get() = plan?.let { it.programId ?: it.title }

/**
 * Which spans carry their program's name: the first one of each program that [fits] it. Programs with no such span
 * are left out, so they have to be named elsewhere.
 */
internal fun List<WeekSpan>.namedSpans(fits: (WeekSpan) -> Boolean): Set<WeekSpan> =
  filter(fits).distinctBy { it.programKey }.toSet()

fun Cycle.applyProgram(program: Program, selectedWeeks: Set<Int>, programId: String? = null): Cycle {
  require(program.days.size <= MAX_PROGRAM_DAYS)
  require(selectedWeeks.isNotEmpty() && selectedWeeks.all { it in 1..weeks })
  val plans = selectedWeeks.associateWith {
    ProgramWeek(
      program.title,
      program.days.map { day ->
        day.copy(exercises = day.exercises.map { it.copy() })
      },
      programId,
    )
  }
  return copy(
    weekPrograms = weekPrograms + plans,
    overrides = overrides.filterKeys { it.substringBefore(':').toIntOrNull() !in selectedWeeks },
  )
}

fun overrideKey(week: Int, day: Int, exercise: Int) = "$week:$day:$exercise"

@Serializable
data class LoggedSet(
  val weight: Double? = null,
  val reps: Int? = null,
  val done: Boolean = false,
  val durationSeconds: Int? = null,
)

@Serializable
data class LoggedExercise(
  val name: String = "",
  val sets: List<LoggedSet> = emptyList(),
  val durationPerSet: Boolean = false,
  val restSeconds: Int = 60,
)

@Serializable
data class WorkoutLog(
  val date: String = "",
  val title: String = "",
  val source: String? = null,
  val exercises: List<LoggedExercise> = emptyList(),
  val notes: String? = null,
  val finished: Boolean = false,
  val createdAt: Long = 0,
)

data class PlannedExercise(
  val name: String,
  val sets: Int,
  val reps: String,
  val weight: Double?,
  val percent: Double?,
  val missingMax: Boolean,
  val overridden: Boolean,
  val deload: Boolean,
  val durationSeconds: Int? = null,
  val durationPerSet: Boolean = false,
  val restSeconds: Int = 60,
)

fun roundTo(weight: Double, step: Double): Double = if (step <= 0.0) weight else round(weight / step) * step

fun Map<String, Double>.maxFor(name: String): Double? {
  val key = name.trim().lowercase()
  return entries.firstOrNull { it.key.trim().lowercase() == key }?.value
    ?: builtinByName(name)?.let { exercise ->
      entries.firstOrNull { exercise.matches(it.key) }?.value
    }
}

fun Cycle.planned(week: Int, day: Int, exercise: Int, maxes: Map<String, Double>, rounding: Double): PlannedExercise {
  val base = daysForWeek(week)[day].exercises[exercise]
  if (base.durationSeconds != null) {
    val override = overrides[overrideKey(week, day, exercise)]
    return PlannedExercise(
      base.name, if (base.durationPerSet) (override?.sets ?: base.sets).coerceIn(1, 50) else 1,
      "", null, null, false, override != null, false,
      override?.durationSeconds ?: base.durationSeconds, base.durationPerSet, base.restSeconds,
    )
  }
  val n = (week - 1).coerceAtLeast(0)
  val deload = deloadLast && weeks > 1 && week == weeks
  val growth = if (deload) 0 else n
  var percent = base.percent?.let { p ->
    if (progression.kind == PROGRESSION_PERCENT)
      p + progression.step * growth
    else
      p
  }
  val max = maxes.maxFor(base.name)
  var weight: Double? = when {
    percent != null -> max?.let { it * percent / 100.0 }

    base.weight != null ->
      base.weight + if (progression.kind == PROGRESSION_KG) progression.step * growth else 0.0

    else -> null
  }
  var sets = base.sets
  var reps = base.reps
  val numericReps = base.reps.trim().toIntOrNull()
  if (numericReps != null && progression.repsStep != 0 && !deload)
    reps = (numericReps + progression.repsStep * n).toString()
  if (deload) {
    weight = weight?.let { it * 0.9 }
    sets = (sets - 1).coerceAtLeast(1)
  }
  val o = overrides[overrideKey(week, day, exercise)]
  if (o != null) {
    o.sets?.let { sets = it }
    o.reps?.let { reps = it }
    when {
      o.percent != null -> {
        percent = o.percent
        weight = max?.let { it * o.percent / 100.0 }
      }

      o.weight != null -> {
        percent = null
        weight = o.weight
      }
    }
  }
  return PlannedExercise(
    name = base.name,
    sets = sets,
    reps = reps,
    weight = weight?.let { if (o?.weight != null && o.percent == null) it else roundTo(it, rounding) },
    percent = percent,
    missingMax = percent != null && max == null && o?.weight == null,
    overridden = o != null,
    deload = deload,
    durationPerSet = base.durationPerSet,
    restSeconds = base.restSeconds,
  )
}

fun Cycle.currentWeek(daysSinceStart: Int?): Int? {
  if (daysSinceStart == null || daysSinceStart < 0)
    return null
  val week = daysSinceStart / 7 + 1
  return week.takeIf { it <= weeks }
}

fun targetReps(reps: String): Int? = Regex("""\d+""").find(reps)?.value?.toIntOrNull()

fun logFromPlan(exercises: List<PlannedExercise>): List<LoggedExercise> = exercises.map { exercise ->
  loggedExercise(
    exercise.name,
    exercise.sets,
    exercise.reps,
    exercise.weight,
    exercise.durationSeconds,
    exercise.durationPerSet,
    exercise.restSeconds,
  )
}

internal fun Exercise.resolvedWeight(maxes: Map<String, Double>, rounding: Double): Double? = if (durationSeconds !=
  null
) null else percent?.let { p -> maxes.maxFor(name)?.let { roundTo(it * p / 100.0, rounding) } }
  ?: weight.takeIf { percent == null }

fun logFromDay(
  day: WorkoutDay,
  maxes: Map<String, Double> = emptyMap(),
  rounding: Double = DEFAULT_ROUNDING,
): List<LoggedExercise> = day.exercises.map { exercise ->
  loggedExercise(
    exercise.name,
    exercise.sets,
    exercise.reps,
    exercise.resolvedWeight(maxes, rounding),
    exercise.durationSeconds,
    exercise.durationPerSet,
    exercise.restSeconds,
  )
}

private fun loggedExercise(
  name: String,
  sets: Int,
  reps: String,
  weight: Double?,
  durationSeconds: Int?,
  durationPerSet: Boolean,
  restSeconds: Int,
): LoggedExercise {
  val loggedSets = if (durationSeconds != null) {
    val count = if (durationPerSet) sets.coerceIn(1, 50) else 1
    List(count) { LoggedSet(durationSeconds = durationSeconds) }
  } else {
    List(sets.coerceAtLeast(1)) { LoggedSet(weight, targetReps(reps)) }
  }
  return LoggedExercise(name, loggedSets, durationPerSet, restSeconds)
}

fun WorkoutLog.tonnage(): Double = exercises.sumOf { e ->
  e.sets.filter { it.done }.sumOf {
    (it.weight ?: 0.0) *
      (it.reps ?: 0)
  }
}

fun WorkoutLog.doneSets(): Int = exercises.sumOf { e -> e.sets.count { it.done } }

fun WorkoutLog.totalSets(): Int = exercises.sumOf { it.sets.size }

fun estimateOneRepMax(weight: Double, reps: Int): Double? {
  if (weight <= 0 || reps <= 0)
    return null
  if (reps == 1)
    return weight
  val epley = weight * (1 + reps / 30.0)
  val brzycki = if (reps < 37) weight * 36.0 / (37 - reps) else epley
  return (epley + brzycki) / 2
}

fun repsAtPercent(percent: Double): Int = if (percent >=
  100
) 1 else floor(30 * (100 / percent - 1)).toInt().coerceAtLeast(1)

data class PlateLoad(val perSide: List<Double>, val total: Double, val remainder: Double)

fun loadPlates(target: Double, bar: Double, plates: List<Double>): PlateLoad {
  val sorted = plates.filter { it > 0 }.distinct().sortedDescending()
  var side = ((target - bar) / 2).coerceAtLeast(0.0)
  val result = mutableListOf<Double>()
  for (plate in sorted) {
    while (side + 1e-9 >= plate) {
      result += plate
      side -= plate
    }
  }
  val total = bar + result.sum() * 2
  return PlateLoad(result, total, ((target - total).coerceAtLeast(0.0) * 1000).let { round(it) / 1000 })
}

/** A weight for reading: "107,5" in Russian, thousands grouped ("3 420"). Input fields use [formatKgInput]. */
fun formatKg(weight: Double): String = formatDecimal(weight, 2)

/** A weight as plain digits for an input field to start from, e.g. "107.5". */
fun formatKgInput(weight: Double): String {
  val r = round(weight * 100) / 100
  return if (r % 1.0 == 0.0) r.toLong().toString() else r.toString().trimEnd('0').trimEnd('.')
}

val DEFAULT_PLATES = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25)
const val DEFAULT_BAR = 20.0
const val DEFAULT_ROUNDING = 2.5

internal fun LoggedExercise.markAllSetsDone(): LoggedExercise = copy(sets = sets.map { it.copy(done = true) })

internal fun WorkoutLog.markAllSetsDone(): WorkoutLog = copy(exercises = exercises.map { it.markAllSetsDone() })

internal fun programs(ctx: PluginContext) = ctx.data.collection(WorkoutsPlugin.PROGRAMS, Program.serializer())

internal fun cycles(ctx: PluginContext) = linkedCycles(ctx)

internal fun logs(ctx: PluginContext) = ctx.data.collection(WorkoutsPlugin.LOGS, WorkoutLog.serializer())

internal fun createWorkout(
  ctx: PluginContext,
  title: String,
  source: String?,
  exercises: List<LoggedExercise>,
  date: String = today().toString(),
): String {
  val id = ctx.data.newId()
  val suggested = withPreviousWeights(exercises, logs(ctx).all().map { it.value })
  logs(ctx).save(id, WorkoutLog(date, title, source, suggested, createdAt = nowMillis()))
  return id
}

internal fun startWorkout(ctx: PluginContext, title: String, source: String?, exercises: List<LoggedExercise>) {
  val id = createWorkout(ctx, title, source, exercises)
  ctx.nav.openPlugin(WorkoutsPlugin.id, WorkoutsPlugin.LOG_ROUTE + id, WorkoutsPlugin.PAGE_JOURNAL)
}

internal fun withPreviousWeights(exercises: List<LoggedExercise>, history: List<WorkoutLog>): List<LoggedExercise> {
  val completed = history.filter {
    it.finished
  }.sortedWith(compareByDescending<WorkoutLog> { it.date }.thenByDescending { it.createdAt })
  return exercises.map { exercise ->
    val previous = completed.firstNotNullOfOrNull { log ->
      log.exercises.firstOrNull {
        it.name.equals(exercise.name, ignoreCase = true) && it.sets.any { set -> set.done && set.weight != null }
      }
    }
    exercise.copy(
      sets = exercise.sets.mapIndexed { index, set ->
        val old = previous?.sets?.getOrNull(index)?.takeIf { it.done } ?: previous?.sets?.lastOrNull { it.done }
        if (set.weight == null && set.durationSeconds == null && old?.weight != null)
          set.copy(weight = old.weight)
        else
          set
      },
    )
  }
}

internal class WorkoutsToday(private val ctx: PluginContext) : TodaySource {
  override fun today(date: LocalDate): Flow<List<TodayItem>> =
    combine(cycles(ctx).observe(), logs(ctx).observe()) { all, done ->
      val todayLogs = done.filter { it.value.date == date.toString() }
      val active = all.mapNotNull { item ->
        val start = item.value.start.toDateOrNull() ?: return@mapNotNull null
        val offset = start.daysUntil(date)
        if (offset < 0 || offset >= item.value.weeks * 7)
          return@mapNotNull null
        Triple(item, offset / 7 + 1, item.value)
      }.maxByOrNull { it.third.createdAt }
      when {
        todayLogs.isNotEmpty() -> todayLogs.map { log ->
          TodayItem(
            id = "${ctx.pluginId}/${log.id}",
            title = log.value.title,
            kind = TodayKind.WORKOUT,
            pluginId = ctx.pluginId,
            // Started is not done: the row is ticked off when the workout is finished.
            detail = when {
              log.value.finished ->
                "${WorkoutsText.setsDone(
                  log.value.doneSets(),
                  log.value.totalSets(),
                )()} · ${WorkoutsText.tonnage(formatKg(log.value.tonnage()))()}"

              log.value.exercises.any { exercise -> exercise.sets.any { it.done } } ->
                WorkoutsText.feedInProgress(log.value.doneSets(), log.value.totalSets())()

              else -> WorkoutsText.exercises(log.value.exercises.size)
            },
            done = log.value.finished,
          ) { ctx.nav.openPlugin(ctx.pluginId, WorkoutsPlugin.LOG_ROUTE + log.id, WorkoutsPlugin.PAGE_JOURNAL) }
        }

        active != null -> {
          val (item, week, cycle) = active
          val days = cycle.daysForWeek(week)
          // Statuses only: planned weights do not matter here, so no 1RMs are needed.
          val next = cycle.weekProgress(item.id, week, done, emptyMap(), DEFAULT_ROUNDING, date).nextDay()
          if (next == null)
            emptyList()
          else listOf(
            TodayItem(
              id = "${ctx.pluginId}/${item.id}/$week",
              title = days[next].title.ifBlank { cycle.title },
              kind = TodayKind.WORKOUT,
              pluginId = ctx.pluginId,
              detail = listOf(
                cycle.weekPrograms[week]?.title ?: cycle.title,
                WorkoutsText.weekOf(week, cycle.weeks)(),
                WorkoutsText.exercises(days[next].exercises.size),
              ).joinToString(" · "),
              done = false,
            ) { ctx.nav.openPlugin(ctx.pluginId, page = WorkoutsPlugin.PAGE_TODAY) },
          )
        }

        else -> emptyList()
      }
    }
}
