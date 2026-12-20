package dev.akkraizen.berill.plugins.workouts.data

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkoutReviewTest {
  private fun log(
    date: String,
    title: String,
    vararg exercises: Pair<String, List<Pair<Double, Int>>>,
    finished: Boolean = true,
    source: String? = null,
  ) = WorkoutLog(
    date = date,
    title = title,
    source = source,
    finished = finished,
    exercises = exercises.map { (name, sets) ->
      LoggedExercise(name, sets.map { (w, r) -> LoggedSet(w, r, done = true) })
    },
  )

  @Test fun aBeatenMaxIsSuggestedOnceItGainsEnough() {
    val logs = listOf(log("2026-12-10", "A", "Жим лёжа" to listOf(80.0 to 5, 70.0 to 8)))
    val suggestion = maxSuggestions(logs, mapOf("Жим лёжа" to 85.0)).single()
    assertEquals(85.0, suggestion.current)
    assertTrue(suggestion.suggested > 90.0)
    assertEquals(80.0, suggestion.set.weight)
    assertEquals("2026-12-10", suggestion.date)
    assertTrue(maxSuggestions(logs, mapOf("Жим лёжа" to suggestion.suggested)).isEmpty())
  }

  @Test fun turnedDownSuggestionsStayQuietAndOldOrLongSetsDoNotCount() {
    val logs = listOf(log("2026-12-10", "A", "жим лёжа" to listOf(80.0 to 5)))
    val offered = maxSuggestions(logs, mapOf("Жим лёжа" to 85.0)).single().suggested
    assertTrue(maxSuggestions(logs, mapOf("Жим лёжа" to 85.0), mapOf("Жим лёжа" to offered)).isEmpty())
    assertTrue(maxSuggestions(logs, mapOf("Жим лёжа" to 85.0), since = LocalDate(2026, 12, 11)).isEmpty())
    val long = listOf(log("2026-12-10", "A", "Жим лёжа" to listOf(60.0 to 20)))
    assertTrue(maxSuggestions(long, mapOf("Жим лёжа" to 70.0)).isEmpty())
  }

  @Test fun summaryComparesWithTheSameWorkoutAndFindsRecords() {
    val earlier = log("2026-12-03", "Жим", "Жим лёжа" to listOf(75.0 to 5), source = "cycle:c:2:1")
    val other = log("2026-12-05", "Ноги", "Присед" to listOf(100.0 to 5))
    val now =
      log("2026-12-10", "Жим", "Жим лёжа" to listOf(80.0 to 5), "Тяга" to listOf(60.0 to 8), source = "cycle:c:3:1")
    val summary = workoutSummary(now, listOf(earlier, other))
    assertEquals(earlier, summary.previous)
    assertEquals(400.0 + 480.0, summary.tonnage)
    val record = summary.records.single()
    assertEquals("Жим лёжа", record.exercise)
    assertEquals(80.0, record.set.weight)
    assertNull(workoutSummary(earlier, listOf(now, other)).previous)
  }
}
