package dev.akkraizen.berill.plugins.workouts.data

import dev.akkraizen.berill.api.Item
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class CycleProgressTest {
  private val cycle = Cycle(
    weeks = 2,
    start = "2026-11-02",
    days = listOf(
      WorkoutDay("A", listOf(Exercise("Squat", sets = 3, reps = "5", weight = 100.0))),
      WorkoutDay("B", listOf(Exercise("Plank", durationSeconds = 60))),
    ),
    progression = Progression(PROGRESSION_NONE),
  )

  private fun log(id: String, source: String, finished: Boolean, done: Int, createdAt: Long = 0) = Item(
    id,
    WorkoutLog(
      source = source,
      finished = finished,
      exercises = listOf(LoggedExercise("Squat", List(3) { LoggedSet(100.0, 5, done = it < done) })),
      createdAt = createdAt,
    ),
  )

  @Test
  fun pastWeekMarksMissedDaysAndCountsOnlyDoneSets() {
    val history = listOf(
      log("a", cycleSource("c", 1, 0), finished = true, done = 2),
      log("other", cycleSource("x", 1, 1), finished = true, done = 3),
    )
    val week = cycle.weekProgress("c", 1, history, emptyMap(), 2.5, LocalDate(2026, 11, 9))
    assertEquals(listOf(DayStatus.DONE, DayStatus.MISSED), week.days.map { it.status })
    assertEquals("a", week.days[0].logId)
    assertEquals(1, week.doneDays)
    assertEquals(1, week.missedDays)
    assertEquals(4, week.plannedSets)
    assertEquals(2, week.doneSets)
    assertEquals(1500.0, week.plannedTonnage)
    assertEquals(1000.0, week.tonnage)
    assertEquals(WeekState.PARTIAL, week.state)
  }

  @Test
  fun weekStateSummarizesItsDays() {
    val day = DayProgress(0, DayStatus.PLANNED, null, 0, 0, 0.0, 0.0)
    assertEquals(WeekState.EMPTY, WeekProgress(1, emptyList(), ended = true).state)
    assertEquals(WeekState.DONE, WeekProgress(1, listOf(day.copy(status = DayStatus.DONE))).state)
    assertEquals(WeekState.PARTIAL, WeekProgress(1, listOf(day.copy(status = DayStatus.STARTED), day)).state)
    assertEquals(WeekState.MISSED, WeekProgress(1, listOf(day.copy(status = DayStatus.MISSED)), ended = true).state)
    assertEquals(WeekState.UPCOMING, WeekProgress(1, listOf(day)).state)
  }

  @Test
  fun currentWeekKeepsUnloggedDaysPlannedAndPrefersTheFinishedLog() {
    val source = cycleSource("c", 2, 0)
    val history = listOf(
      log("draft", source, finished = false, done = 3, createdAt = 5),
      log("final", source, finished = true, done = 1, createdAt = 1),
      log("started", cycleSource("c", 2, 1), finished = false, done = 0),
    )
    val weeks = cycle.progress("c", history, emptyMap(), 2.5, LocalDate(2026, 11, 12))
    assertEquals(listOf(DayStatus.MISSED, DayStatus.MISSED), weeks[0].days.map { it.status })
    assertEquals(listOf(DayStatus.DONE, DayStatus.STARTED), weeks[1].days.map { it.status })
    assertEquals("final", weeks[1].days[0].logId)
    assertEquals(
      DayStatus.PLANNED,
      cycle.weekProgress("c", 2, emptyList(), emptyMap(), 2.5, LocalDate(2026, 11, 12)).days[0].status,
    )
  }

  @Test
  fun cycleWithoutStartNeverMarksDaysMissed() {
    val week = cycle.copy(start = null).weekProgress("c", 1, emptyList(), emptyMap(), 2.5, LocalDate(2030, 1, 1))
    assertEquals(listOf(DayStatus.PLANNED, DayStatus.PLANNED), week.days.map { it.status })
  }

  @Test
  fun nextDayIsTheFirstOneWithoutAWorkout() {
    val started = listOf(log("a", cycleSource("c", 1, 0), finished = false, done = 1))
    val week = cycle.weekProgress("c", 1, started, emptyMap(), 2.5, LocalDate(2026, 11, 4))
    assertEquals(1, week.nextDay())

    val both = started + log("b", cycleSource("c", 1, 1), finished = true, done = 3)
    assertEquals(null, cycle.weekProgress("c", 1, both, emptyMap(), 2.5, LocalDate(2026, 11, 4)).nextDay())

    // A workout outside the program does not move the plan on.
    val outside = listOf(log("q", "program:p:0", finished = true, done = 3))
    assertEquals(0, cycle.weekProgress("c", 1, outside, emptyMap(), 2.5, LocalDate(2026, 11, 4)).nextDay())
  }
}
