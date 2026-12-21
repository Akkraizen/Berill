package dev.akkraizen.berill.plugins.nutrition

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.runtime.Composable
import dev.akkraizen.berill.api.BerillPlugin
import dev.akkraizen.berill.api.Capability
import dev.akkraizen.berill.api.CollectionDaySource
import dev.akkraizen.berill.api.DailyReminderSource
import dev.akkraizen.berill.api.HomeCard
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.PluginPage
import dev.akkraizen.berill.api.PluginPermissions
import dev.akkraizen.berill.api.QuickAction
import dev.akkraizen.berill.api.label
import dev.akkraizen.berill.api.ui.formatMinutes
import dev.akkraizen.berill.api.ui.today
import dev.akkraizen.berill.plugins.nutrition.data.NutritionHealth
import dev.akkraizen.berill.plugins.nutrition.data.NutritionMetrics
import dev.akkraizen.berill.plugins.nutrition.data.mealByHour
import dev.akkraizen.berill.plugins.nutrition.data.nutritionPrefs
import dev.akkraizen.berill.plugins.nutrition.i18n.NutritionText
import dev.akkraizen.berill.plugins.nutrition.mcp.NutritionMcp
import dev.akkraizen.berill.plugins.nutrition.ui.BarChart
import dev.akkraizen.berill.plugins.nutrition.ui.DiaryPage
import dev.akkraizen.berill.plugins.nutrition.ui.NormContent
import dev.akkraizen.berill.plugins.nutrition.ui.NormPage
import dev.akkraizen.berill.plugins.nutrition.ui.NutritionHomeCard
import dev.akkraizen.berill.plugins.nutrition.ui.QuickFoodDialog
import dev.akkraizen.berill.plugins.nutrition.ui.StatsPage
import dev.akkraizen.berill.plugins.nutrition.ui.WeightPage
import dev.akkraizen.berill.plugins.nutrition.ui.openAdd
import dev.akkraizen.berill.plugins.nutrition.widgets.nutritionWidgets
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

object NutritionPlugin : BerillPlugin {
  override fun provides(ctx: PluginContext): List<Capability> =
    baseProvides(ctx) + NutritionMcp(ctx) + NutritionMetrics(ctx)

  const val HEALTH = "health_days"
  const val FOODS = "food_entries"
  const val WEIGHTS = "body_weight"
  const val WATER = "water_days"

  const val PAGE_DIARY = "diary"
  const val PAGE_WEIGHT = "weight"
  const val PAGE_STATS = "stats"
  const val PAGE_NORM = "norm"

  internal const val ADD_ROUTE = "add:"

  override val id = "nutrition"
  override val title: String
    get() = NutritionText.title()

  override val icon = Icons.Outlined.LocalFireDepartment
  override val order = 13
  override val description: String
    get() = NutritionText.description()

  override val installedByDefault = true
  override val collections = listOf(HEALTH, FOODS, WEIGHTS, WATER)

  override val permissions = PluginPermissions(
    network = listOf(
      "world.openfoodfacts.org",
      "images.openfoodfacts.org",
      "static.openfoodfacts.org",
    ),
  )
  override val hasSettings = true

  @Composable
  override fun Settings(ctx: PluginContext) = NormContent(ctx)

  override val pages = listOf(
    PluginPage(PAGE_DIARY, NutritionText.pageDiary, Icons.Outlined.Restaurant) { ctx ->
      DiaryPage(ctx)
    },
    PluginPage(PAGE_WEIGHT, NutritionText.pageWeight, Icons.Outlined.MonitorWeight) { ctx ->
      WeightPage(ctx)
    },
    PluginPage(PAGE_STATS, NutritionText.pageStats, Icons.Outlined.BarChart) { ctx ->
      StatsPage(ctx)
    },
    PluginPage(PAGE_NORM, NutritionText.pageNorm, Icons.Outlined.Tune) { ctx ->
      NormPage(ctx)
    },
  )

  override fun homeCards(ctx: PluginContext) =
    listOf(HomeCard("today", NutritionText.homeCard, order = 26) { NutritionHomeCard(ctx) })

  override fun quickActions(ctx: PluginContext) = listOf(
    QuickAction("food", NutritionText.quickFood, Icons.Outlined.Restaurant) {
      val hour = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).hour
      openAdd(ctx, today().toString(), mealByHour(hour))
    }.withPopup { close, error -> QuickFoodDialog(ctx, close, error) },
  )

  private fun baseProvides(ctx: PluginContext): List<Capability> = listOf(
    NutritionHealth(ctx),
    CollectionDaySource(ctx, HEALTH, {
      "Health Connect"
    }, describe = {
      "${it.fields["steps"] ?: 0} · " +
        formatMinutes(it.fields["sleepMinutes"]?.toString()?.toIntOrNull() ?: 0)
    }),
    DailyReminderSource(ctx, { title }, listOf(12, 15, 18), {
      (
        ctx.data.raw(WATER).get(today().toString())?.fields?.get("ml")?.toString()?.toIntOrNull()
          ?: 0
        ) <
        nutritionPrefs(ctx).norm.waterMl
    }),
    CollectionDaySource(ctx, WEIGHTS, {
      title
    }, describe = { "${it.fields["kg"]} kg" }),
    CollectionDaySource(ctx, FOODS, { title }, describe = {
      it.label() +
        " · " +
        (it.fields["grams"]?.toString() ?: "") +
        " g"
    }),
    CollectionDaySource(ctx, WATER, { title }, describe = { "${it.fields["ml"]} ml" }),
  )

  override fun widgets(ctx: PluginContext) = nutritionWidgets(ctx)
}
