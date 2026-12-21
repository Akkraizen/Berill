package dev.akkraizen.berill.plugins.workouts.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.ui.cards.SectionCard
import dev.akkraizen.berill.api.ui.fields.DoubleField
import dev.akkraizen.berill.api.ui.fields.EditableList
import dev.akkraizen.berill.api.ui.parseAmount
import dev.akkraizen.berill.api.ui.selection.ChoiceButtons
import dev.akkraizen.berill.plugins.workouts.data.DEFAULT_BAR
import dev.akkraizen.berill.plugins.workouts.data.DEFAULT_PLATES
import dev.akkraizen.berill.plugins.workouts.data.DEFAULT_ROUNDING
import dev.akkraizen.berill.plugins.workouts.data.formatKg
import dev.akkraizen.berill.plugins.workouts.i18n.WorkoutsText
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

private const val BAR_KEY = "bar"
private const val PLATES_KEY = "plates"
private const val ROUNDING_KEY = "rounding"
private const val MAXES_KEY = "maxes"
private const val MAXES_DISMISSED_KEY = "maxesDismissed"
private const val RADAR_PLAN_KEY = "radarPlan"

internal data class WorkoutPrefs(
  val bar: Double,
  val plates: List<Double>,
  val rounding: Double,
  val maxes: Map<String, Double>,
)

private fun JsonElement?.asDouble(): Double? = (this as? JsonPrimitive)?.doubleOrNull

private fun JsonElement?.asPlates(): List<Double>? = (this as? JsonArray)
  ?.mapNotNull { it.asDouble() }
  ?.filter { it > 0 }
  ?.takeIf { it.isNotEmpty() }

private fun JsonElement?.asMaxes(): Map<String, Double> = (this as? JsonObject)?.mapNotNull { (k, v) ->
  v.asDouble()?.let {
    k to
      it
  }
}?.toMap().orEmpty()

/** A setting kept current. It is read from the database once, not again on every recomposition. */
@Composable
private fun rememberSetting(ctx: PluginContext, key: String): JsonElement? {
  val saved = remember(ctx, key) { ctx.settings.get(key) }
  val value by remember(ctx, key) { ctx.settings.observe(key) }.collectAsState(saved)
  return value
}

@Composable
internal fun rememberWorkoutPrefs(ctx: PluginContext): WorkoutPrefs {
  val bar = rememberSetting(ctx, BAR_KEY)
  val plates = rememberSetting(ctx, PLATES_KEY)
  val rounding = rememberSetting(ctx, ROUNDING_KEY)
  val maxes = rememberSetting(ctx, MAXES_KEY)
  return remember(bar, plates, rounding, maxes) {
    WorkoutPrefs(
      bar = bar.asDouble() ?: DEFAULT_BAR,
      plates = plates.asPlates() ?: DEFAULT_PLATES,
      rounding = rounding.asDouble() ?: DEFAULT_ROUNDING,
      maxes = maxes.asMaxes(),
    )
  }
}

/** The plan the muscle balance was last compared against, kept across launches. */
@Composable
internal fun rememberRadarPlan(ctx: PluginContext): String? =
  (rememberSetting(ctx, RADAR_PLAN_KEY) as? JsonPrimitive)?.contentOrNull

internal fun setRadarPlan(ctx: PluginContext, key: String) = ctx.settings.set(RADAR_PLAN_KEY, JsonPrimitive(key))

internal fun workoutPrefs(ctx: PluginContext): WorkoutPrefs {
  val s = ctx.settings
  return WorkoutPrefs(
    bar = s.get(BAR_KEY).asDouble() ?: DEFAULT_BAR,
    plates = s.get(PLATES_KEY).asPlates() ?: DEFAULT_PLATES,
    rounding = s.get(ROUNDING_KEY).asDouble() ?: DEFAULT_ROUNDING,
    maxes = s.get(MAXES_KEY).asMaxes(),
  )
}

internal fun setBar(ctx: PluginContext, value: Double) = ctx.settings.set(BAR_KEY, JsonPrimitive(value))

internal fun setRounding(ctx: PluginContext, value: Double) = ctx.settings.set(ROUNDING_KEY, JsonPrimitive(value))

internal fun setPlates(ctx: PluginContext, plates: List<Double>) = ctx.settings.set(
  PLATES_KEY,
  JsonArray(
    plates.distinct().sortedDescending().map {
      JsonPrimitive(it)
    },
  ),
)

internal fun setMax(ctx: PluginContext, exercise: String, value: Double?) {
  val name = exercise.trim()
  if (name.isEmpty())
    return
  val current = ctx.settings.get(MAXES_KEY).asMaxes().filterKeys { it.trim().lowercase() != name.lowercase() }
  val next = if (value == null) current else current + (name to value)
  ctx.settings.set(MAXES_KEY, JsonObject(next.mapValues { JsonPrimitive(it.value) }))
}

/** 1RM updates turned down, by exercise: each stays quiet until a set beats the value it offered. */
@Composable
internal fun rememberDismissedMaxes(ctx: PluginContext): Map<String, Double> {
  val dismissed = rememberSetting(ctx, MAXES_DISMISSED_KEY)
  return remember(dismissed) { dismissed.asMaxes() }
}

internal fun dismissMax(ctx: PluginContext, exercise: String, value: Double) {
  val name = exercise.trim()
  val current = ctx.settings.get(MAXES_DISMISSED_KEY).asMaxes().filterKeys { it.trim().lowercase() != name.lowercase() }
  ctx.settings.set(MAXES_DISMISSED_KEY, JsonObject((current + (name to value)).mapValues { JsonPrimitive(it.value) }))
}

private val ROUNDING_STEPS = listOf(0.5, 1.0, 1.25, 2.5, 5.0)

@Composable
internal fun WorkoutsSettings(ctx: PluginContext) {
  val prefs = rememberWorkoutPrefs(ctx)
  SectionCard(WorkoutsText.equipment(), Icons.Outlined.Album) {
    DoubleField(prefs.bar, { it?.let { v -> setBar(ctx, v) } }, WorkoutsText.defaultBar())
    Text(
      WorkoutsText.availablePlates(),
      style = MaterialTheme.typography.labelLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    EditableList(
      items = prefs.plates.map(::formatKg),
      onChange = { list ->
        setPlates(ctx, list.mapNotNull { parseAmount(it) }.filter { it > 0 })
      },
      placeholder = WorkoutsText.platePlaceholder(),
      onReset = { setPlates(ctx, DEFAULT_PLATES) },
      draftKey = "workouts/plates",
    )
    Text(
      WorkoutsText.rounding(),
      style = MaterialTheme.typography.labelLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    ChoiceButtons(ROUNDING_STEPS, prefs.rounding, { formatKg(it) }, { setRounding(ctx, it) })
  }
  MaxesCard(ctx, prefs)
}
