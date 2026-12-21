package dev.akkraizen.berill.core.insights

import dev.akkraizen.berill.api.DailyMetric
import dev.akkraizen.berill.api.MetricRole
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlin.math.abs
import kotlin.math.sqrt

/** Something the home screen tells about how sections go together. */
sealed interface CrossInsight

/**
 * On days when [activity] was at least [threshold] (or, for a yes/no one, happened), [feeling] averaged [higher];
 * on the other days [lower]. [days] days had both.
 */
data class LinkInsight(
  val activity: DailyMetric,
  val feeling: DailyMetric,
  val threshold: Double?,
  val higher: Double,
  val lower: Double,
  val days: Int,
  val correlation: Double,
) : CrossInsight

/** [metric] averaged [bestValue] on [best] and [worstValue] on [worst], over [weeks] weeks. */
data class WeekdayInsight(
  val metric: DailyMetric,
  val best: DayOfWeek,
  val bestValue: Double,
  val worst: DayOfWeek,
  val worstValue: Double,
  val weeks: Int,
) : CrossInsight

/**
 * The links worth telling between [series]: each activity of one section against each feeling of another, split at
 * the activity's median (or by yes/no), kept when the two go together at least moderately; and, for metrics that
 * ask for it, a clear best and worst weekday. The strongest come first, at most [MAX_INSIGHTS].
 */
fun crossInsights(series: Map<DailyMetric, Map<LocalDate, Double>>): List<CrossInsight> {
  val activities = series.filterKeys { it.role == MetricRole.ACTIVITY }
  val feelings = series.filterKeys { it.role == MetricRole.FEELING }
  val links = activities.flatMap { (activity, done) ->
    feelings.mapNotNull { (feeling, felt) ->
      if (activity.pluginId == feeling.pluginId)
        null
      else
        link(activity, done, feeling, felt)
    }
  }.sortedByDescending { abs(it.correlation) }
  val weekdays = series.filterKeys { it.byWeekday }.mapNotNull { (metric, values) -> weekday(metric, values) }
    .sortedByDescending { (it.bestValue - it.worstValue) / abs(it.bestValue).coerceAtLeast(EPSILON) }
  return (links.take(MAX_INSIGHTS - weekdays.size.coerceAtMost(1)) + weekdays.take(1)).take(MAX_INSIGHTS)
}

private fun link(
  activity: DailyMetric,
  done: Map<LocalDate, Double>,
  feeling: DailyMetric,
  felt: Map<LocalDate, Double>,
): LinkInsight? {
  val pairs = done.mapNotNull { (date, value) -> felt[date]?.let { value to it } }
  if (pairs.size < MIN_PAIRS)
    return null
  val threshold = if (activity.yesNo) null else median(pairs.map { it.first })
  val cut = threshold ?: YES
  val high = pairs.filter { it.first >= cut }.map { it.second }
  val low = pairs.filter { it.first < cut }.map { it.second }
  if (high.size < MIN_GROUP || low.size < MIN_GROUP)
    return null
  val correlation = pearson(pairs) ?: return null
  if (abs(correlation) < MIN_CORRELATION || high.average() == low.average())
    return null
  return LinkInsight(activity, feeling, threshold, high.average(), low.average(), pairs.size, correlation)
}

private fun weekday(metric: DailyMetric, values: Map<LocalDate, Double>): WeekdayInsight? {
  val byDay = values.entries.groupBy({ it.key.dayOfWeek }, { it.value })
  if (byDay.size < DayOfWeek.entries.size || byDay.values.any { it.size < MIN_WEEKS })
    return null
  val averages = byDay.mapValues { it.value.average() }
  val best = averages.maxBy { it.value }
  val worst = averages.minBy { it.value }
  if (best.value - worst.value < MIN_WEEKDAY_SHARE * abs(best.value))
    return null
  return WeekdayInsight(metric, best.key, best.value, worst.key, worst.value, byDay.values.minOf { it.size })
}

private fun median(values: List<Double>): Double {
  val sorted = values.sorted()
  val middle = sorted.size / 2
  return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
}

internal fun pearson(pairs: List<Pair<Double, Double>>): Double? {
  if (pairs.size < 2)
    return null
  val meanX = pairs.map { it.first }.average()
  val meanY = pairs.map { it.second }.average()
  var xy = 0.0
  var xx = 0.0
  var yy = 0.0
  for ((x, y) in pairs) {
    xy += (x - meanX) * (y - meanY)
    xx += (x - meanX) * (x - meanX)
    yy += (y - meanY) * (y - meanY)
  }
  if (xx == 0.0 || yy == 0.0)
    return null
  return xy / sqrt(xx * yy)
}

/** How far back the home screen looks for links. */
const val INSIGHT_WINDOW_DAYS = 60
const val MAX_INSIGHTS = 3
internal const val MIN_PAIRS = 14
internal const val MIN_GROUP = 5
internal const val MIN_CORRELATION = 0.3
internal const val MIN_WEEKS = 4
internal const val MIN_WEEKDAY_SHARE = 0.25
private const val YES = 0.5
private const val EPSILON = 1e-9
