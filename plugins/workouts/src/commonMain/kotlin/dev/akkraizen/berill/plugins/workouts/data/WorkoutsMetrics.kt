package dev.akkraizen.berill.plugins.workouts.data

import dev.akkraizen.berill.api.DailyMetric
import dev.akkraizen.berill.api.DailyMetricSource
import dev.akkraizen.berill.api.MetricRole
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.isoDateOrNull
import dev.akkraizen.berill.plugins.workouts.i18n.WorkoutsText
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import kotlin.time.Clock

/** Whether the user trained that day, for the links the home screen finds with how days felt. */
internal class WorkoutsMetrics(private val ctx: PluginContext) : DailyMetricSource {
  override fun metrics(): List<DailyMetric> = listOf(
    DailyMetric(
      "${ctx.pluginId}.trained",
      ctx.pluginId,
      MetricRole.ACTIVITY,
      { WorkoutsText.metricTrained() },
      { if (it >= 0.5) "1" else "0" },
      yesNo = true,
      values = ::trained,
    ),
  )

  /** Every day from the first logged workout on: 1 with a workout, 0 without. */
  private fun trained(from: LocalDate): Map<LocalDate, Double> {
    val days = logs(ctx).all().mapNotNull { isoDateOrNull(it.value.date) }.toSet()
    val first = days.minOrNull() ?: return emptyMap()
    val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
    return generateSequence(maxOf(first, from)) { it.plus(1, DateTimeUnit.DAY) }
      .takeWhile { it <= today }
      .associateWith { if (it in days) 1.0 else 0.0 }
  }
}
