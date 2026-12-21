package dev.akkraizen.berill.plugins.health.data

import dev.akkraizen.berill.api.DailyMetric
import dev.akkraizen.berill.api.DailyMetricSource
import dev.akkraizen.berill.api.MetricRole
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.isoDateOrNull
import dev.akkraizen.berill.api.ui.formatInt
import dev.akkraizen.berill.plugins.health.i18n.HealthText
import dev.akkraizen.berill.plugins.health.ui.formatDuration
import dev.akkraizen.berill.plugins.health.ui.formatNumber
import kotlinx.datetime.LocalDate

/** Sleep and steps, and how the day felt, for the links the home screen finds with other sections. */
internal class HealthMetrics(private val ctx: PluginContext) : DailyMetricSource {
  override fun metrics(): List<DailyMetric> = listOf(
    activity("sleep", { HealthText.metricSleep() }, { formatDuration(it.toInt()) }) { from -> sleep(from) },
    activity("steps", { HealthText.steps().lowercase() }, { formatInt(it.toLong()) }) { from ->
      daysFrom(from, activity(ctx).all().mapNotNull { item -> item.value.steps?.let { item.id to it.toDouble() } })
    },
    feeling("wellbeing", { HealthText.wellbeing().lowercase() }) { it.wellbeing },
    feeling("mood", { HealthText.mood().lowercase() }) { it.mood },
    feeling("energy", { HealthText.energy().lowercase() }) { it.energy },
  )

  private fun activity(
    id: String,
    label: () -> String,
    format: (Double) -> String,
    values: (LocalDate) -> Map<LocalDate, Double>,
  ) = DailyMetric("${ctx.pluginId}.$id", ctx.pluginId, MetricRole.ACTIVITY, label, format, values = values)

  private fun feeling(id: String, label: () -> String, value: (WellbeingDay) -> Int?) = DailyMetric(
    "${ctx.pluginId}.$id",
    ctx.pluginId,
    MetricRole.FEELING,
    label,
    ::formatNumber,
  ) { from ->
    daysFrom(from, wellbeing(ctx).all().mapNotNull { item -> value(item.value)?.let { item.id to it.toDouble() } })
  }

  /** Imported sleep where there is some, else the night the user logged. */
  private fun sleep(from: LocalDate): Map<LocalDate, Double> {
    val logged = sleepLog(ctx).all().mapNotNull { item -> item.value.minutes()?.let { item.id to it.toDouble() } }
    val imported = activity(ctx).all().mapNotNull { item -> item.value.sleepMinutes?.let { item.id to it.toDouble() } }
    return daysFrom(from, logged) + daysFrom(from, imported)
  }
}

private fun daysFrom(from: LocalDate, values: List<Pair<String, Double>>): Map<LocalDate, Double> =
  values.mapNotNull { (key, value) -> isoDateOrNull(key)?.takeIf { it >= from }?.let { it to value } }.toMap()
