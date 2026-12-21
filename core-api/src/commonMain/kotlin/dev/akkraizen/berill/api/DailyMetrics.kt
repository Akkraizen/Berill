package dev.akkraizen.berill.api

import kotlinx.datetime.LocalDate

/** What a daily number tells: something the user did that day, or how the day felt. */
enum class MetricRole { ACTIVITY, FEELING }

/**
 * Numbers a section keeps per day, for the links between sections the home screen looks for: whether the days
 * with more sleep, a workout or more habits done are also the days of better mood or energy.
 */
interface DailyMetricSource : Capability {
  fun metrics(): List<DailyMetric>
}

/**
 * One daily number of a section.
 *
 * [label] names it inside a sentence, in lower case: "sleep", "steps". A [yesNo] metric is 1 or 0 for a day, and
 * its [label] is a clause instead: "there was a workout". [values] reads the days that have a value, from
 * [from] on; it reads storage, so it is called off the UI thread.
 */
class DailyMetric(
  val id: String,
  val pluginId: String,
  val role: MetricRole,
  val label: () -> String,
  val format: (Double) -> String,
  val yesNo: Boolean = false,
  /** Whether a pattern by weekday is worth telling: how habits go on Mondays against Sundays. */
  val byWeekday: Boolean = false,
  val values: (from: LocalDate) -> Map<LocalDate, Double>,
)

/** A stored ISO date such as a record id "2026-12-21", or null for anything else. */
fun isoDateOrNull(text: String): LocalDate? = runCatching { LocalDate.parse(text) }.getOrNull()
