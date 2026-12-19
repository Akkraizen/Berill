package dev.akkraizen.berill.plugins.planner.data

import dev.akkraizen.berill.api.ui.plusDays
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class WeekAgendaTest {
  private val names = listOf(
    listOf("Пн", "Понедельник"),
    listOf("Вт", "Вторник"),
    listOf("Ср", "Среда"),
    listOf("Чт", "Четверг"),
    listOf("Пт", "Пятница"),
    listOf("Сб", "Суббота"),
    listOf("Вс", "Воскресенье"),
  )

  @Test
  fun leadingWeekdayIsReadAndStripped() {
    assertEquals(4 to "18:00 Созвон", splitWeekday("пт 18:00 Созвон", names))
    assertEquals(2 to "Сдать отчёт", splitWeekday("Среда, Сдать отчёт", names))
    assertEquals(null to "Пт", splitWeekday("Пт", names))
    assertEquals(null to "Пятничный отчёт", splitWeekday("Пятничный отчёт", names))
  }

  @Test
  fun freeDaysInARowShareARun() {
    val monday = LocalDate(2026, 12, 14)
    val days = (0..6).map { monday.plusDays(it) }
    val busy = setOf(days[0], days[4])
    val runs = agendaRuns(days) { it in busy }
    assertEquals(listOf(1, 3, 1, 2), runs.map { it.size })
    assertEquals(days[1], runs[1].first())
  }
}
