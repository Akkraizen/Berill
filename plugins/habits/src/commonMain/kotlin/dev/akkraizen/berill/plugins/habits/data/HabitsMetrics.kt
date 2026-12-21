package dev.akkraizen.berill.plugins.habits.data

import dev.akkraizen.berill.api.DailyMetric
import dev.akkraizen.berill.api.DailyMetricSource
import dev.akkraizen.berill.api.MetricRole
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.isoDateOrNull
import dev.akkraizen.berill.plugins.habits.i18n.HabitsText
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import kotlin.math.roundToInt
import kotlin.time.Clock

/** The share of habits done each day, for links with how days felt and for the best and worst weekday. */
internal class HabitsMetrics(private val ctx: PluginContext) : DailyMetricSource {
  override fun metrics(): List<DailyMetric> = listOf(
    DailyMetric(
      "${ctx.pluginId}.done",
      ctx.pluginId,
      MetricRole.ACTIVITY,
      { HabitsText.metricDone() },
      { "${(it * 100).roundToInt()} %" },
      byWeekday = true,
      values = ::done,
    ),
  )

  /** Every day from the first marked one on, for the habits in use now. */
  private fun done(from: LocalDate): Map<LocalDate, Double> {
    val data = HabitsData(ctx)
    val habits = data.defs.all().active()
    if (habits.isEmpty())
      return emptyMap()
    val days = data.days.all().mapNotNull { day -> isoDateOrNull(day.id)?.let { it to day } }.toMap()
    val first = days.keys.minOrNull() ?: return emptyMap()
    val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
    return generateSequence(maxOf(first, from)) { it.plus(1, DateTimeUnit.DAY) }
      .takeWhile { it <= today }
      .associateWith { date -> habits.count { days[date].valueOf(it.id) > 0 }.toDouble() / habits.size }
  }
}
