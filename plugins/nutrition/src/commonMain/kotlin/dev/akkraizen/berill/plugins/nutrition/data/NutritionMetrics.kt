package dev.akkraizen.berill.plugins.nutrition.data

import dev.akkraizen.berill.api.DailyMetric
import dev.akkraizen.berill.api.DailyMetricSource
import dev.akkraizen.berill.api.MetricRole
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.isoDateOrNull
import dev.akkraizen.berill.api.ui.formatInt
import dev.akkraizen.berill.plugins.nutrition.i18n.NutritionText
import kotlinx.datetime.LocalDate
import kotlin.math.roundToLong

/** Calories eaten per day, for the links the home screen finds with how days felt. */
internal class NutritionMetrics(private val ctx: PluginContext) : DailyMetricSource {
  override fun metrics(): List<DailyMetric> = listOf(
    DailyMetric(
      "${ctx.pluginId}.kcal",
      ctx.pluginId,
      MetricRole.ACTIVITY,
      { NutritionText.metricKcal() },
      { NutritionText.metricKcalValue(formatInt(it.roundToLong()))() },
    ) { from ->
      foods(ctx).all()
        .mapNotNull { item -> isoDateOrNull(item.value.date)?.takeIf { it >= from }?.let { it to item.value.kcal } }
        .groupBy({ it.first }, { it.second })
        .mapValues { it.value.sum() }
        .filterValues { it > 0 }
    },
  )
}
