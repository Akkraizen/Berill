package dev.akkraizen.berill.core

import dev.akkraizen.berill.api.DailyMetric
import dev.akkraizen.berill.api.MetricRole
import dev.akkraizen.berill.core.insights.LinkInsight
import dev.akkraizen.berill.core.insights.WeekdayInsight
import dev.akkraizen.berill.core.insights.crossInsights
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CrossInsightsTest {
  private val start = LocalDate(2026, 10, 5)
  private val days = (0 until 42).map { start.plus(it, DateTimeUnit.DAY) }

  private fun metric(id: String, plugin: String, role: MetricRole, yesNo: Boolean = false, byWeekday: Boolean = false) =
    DailyMetric(id, plugin, role, { id }, { it.toString() }, yesNo, byWeekday) { emptyMap() }

  @Test
  fun aWorkoutThatGoesWithMoreEnergyIsFound() {
    val trained = metric("trained", "workouts", MetricRole.ACTIVITY, yesNo = true)
    val energy = metric("energy", "health", MetricRole.FEELING)
    val workouts = days.associateWith { if (it.dayOfWeek.ordinal % 2 == 0) 1.0 else 0.0 }
    val felt = days.associateWith { if (workouts.getValue(it) == 1.0) 4.0 + (it.day % 2) * 0.5 else 3.0 }
    val link = crossInsights(mapOf(trained to workouts, energy to felt)).single() as LinkInsight
    assertEquals(null, link.threshold)
    assertTrue(link.higher > link.lower)
    assertTrue(link.correlation > 0.6)
  }

  @Test
  fun unrelatedNumbersAndOneSectionsOwnNumbersAreLeftOut() {
    val sleep = metric("sleep", "health", MetricRole.ACTIVITY)
    val mood = metric("mood", "health", MetricRole.FEELING)
    val steps = metric("steps", "other", MetricRole.ACTIVITY)
    val slept = days.associateWith { 400.0 + it.day * 3 }
    val felt = days.associateWith { slept.getValue(it) / 100 }
    val walked = days.associateWith { if (it.day % 3 == 0) 9000.0 else if (it.day % 3 == 1) 4000.0 else 6500.0 }
    val noise = days.associateWith { listOf(3.0, 4.0, 3.0, 4.0, 4.0, 3.0, 3.0)[it.day % 7] }
    assertTrue(crossInsights(mapOf(sleep to slept, mood to felt)).isEmpty(), "same section")
    assertTrue(crossInsights(mapOf(steps to walked, mood to noise)).none { it is LinkInsight && it.days < 14 })
  }

  @Test
  fun tooFewDaysTellNothing() {
    val trained = metric("trained", "workouts", MetricRole.ACTIVITY, yesNo = true)
    val energy = metric("energy", "health", MetricRole.FEELING)
    val few = days.take(10)
    assertTrue(
      crossInsights(
        mapOf(
          trained to few.associateWith { (it.day % 2).toDouble() },
          energy to few.associateWith { 3.0 + it.day % 2 },
        ),
      ).isEmpty(),
    )
  }

  @Test
  fun aClearBestAndWorstWeekdayIsTold() {
    val habits = metric("done", "habits", MetricRole.ACTIVITY, byWeekday = true)
    val done = days.associateWith {
      if (it.dayOfWeek ==
        DayOfWeek.SUNDAY
      ) 0.2 else if (it.dayOfWeek == DayOfWeek.TUESDAY) 0.9 else 0.6
    }
    val found = crossInsights(mapOf(habits to done)).single() as WeekdayInsight
    assertEquals(DayOfWeek.TUESDAY, found.best)
    assertEquals(DayOfWeek.SUNDAY, found.worst)
    assertEquals(6, found.weeks)
  }
}
