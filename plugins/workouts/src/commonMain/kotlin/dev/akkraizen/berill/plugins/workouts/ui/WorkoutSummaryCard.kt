package dev.akkraizen.berill.plugins.workouts.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Scale
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.ui.cards.SectionCard
import dev.akkraizen.berill.api.ui.cards.Stat
import dev.akkraizen.berill.api.ui.cards.StatTiles
import dev.akkraizen.berill.api.ui.dayMonth
import dev.akkraizen.berill.api.ui.toDateOrNull
import dev.akkraizen.berill.plugins.workouts.data.MAX_STEP
import dev.akkraizen.berill.plugins.workouts.data.WorkoutLog
import dev.akkraizen.berill.plugins.workouts.data.formatKg
import dev.akkraizen.berill.plugins.workouts.data.maxSuggestions
import dev.akkraizen.berill.plugins.workouts.data.roundTo
import dev.akkraizen.berill.plugins.workouts.data.tonnage
import dev.akkraizen.berill.plugins.workouts.data.workoutSummary
import dev.akkraizen.berill.plugins.workouts.i18n.WorkoutsText
import kotlin.math.abs

/**
 * What a finished workout came to: sets and tonnage, how the tonnage compares with the last time
 * the same workout was done, the exercises that beat their best, and any 1RM those sets outgrew.
 */
@Composable
internal fun WorkoutSummaryCard(
  ctx: PluginContext,
  log: WorkoutLog,
  others: List<WorkoutLog>,
  modifier: Modifier = Modifier,
) {
  val prefs = rememberWorkoutPrefs(ctx)
  val dismissed = rememberDismissedMaxes(ctx)
  val summary = remember(log, others) { workoutSummary(log, others) }
  val suggestions = remember(log, prefs.maxes, dismissed) { maxSuggestions(listOf(log), prefs.maxes, dismissed) }
  val colors = MaterialTheme.colorScheme
  SectionCard(WorkoutsText.summary(), Icons.Outlined.EmojiEvents, modifier = modifier) {
    StatTiles(
      listOf(
        Stat(WorkoutsText.sets(), "${summary.doneSets} / ${summary.totalSets}", icon = Icons.Outlined.CheckCircle),
        Stat(
          WorkoutsText.tonnageTitle(),
          "${formatKg(summary.tonnage)} ${WorkoutsText.kg()}",
          icon = Icons.Outlined.Scale,
        ),
      ),
      minTileWidth = 140.dp,
    )
    val previous = summary.previous
    Text(
      if (previous == null) {
        WorkoutsText.summaryFirst()
      } else {
        val date = previous.date.toDateOrNull()?.dayMonth() ?: previous.date
        val delta = summary.tonnage - previous.tonnage()
        if (abs(delta) < SAME_TONNAGE)
          WorkoutsText.summarySameAsLast(date)()
        else
          WorkoutsText.summaryVsLast((if (delta > 0) "+" else "−") + formatKg(abs(delta)), date)()
      },
      style = MaterialTheme.typography.bodyMedium,
      color = colors.onSurfaceVariant,
    )
    if (summary.records.isNotEmpty()) {
      Text(WorkoutsText.records(), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        summary.records.forEach { r ->
          Column {
            Text(r.exercise, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
              WorkoutsText.record(
                formatKg(r.set.weight),
                r.set.reps,
                formatKg(roundTo(r.set.estimate, MAX_STEP)),
                formatKg(roundTo(r.previous, MAX_STEP)),
              )(),
              style = MaterialTheme.typography.bodySmall,
              color = colors.primary,
            )
          }
        }
      }
    }
    if (suggestions.isNotEmpty()) {
      Text(WorkoutsText.maxUpdates(), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
      MaxSuggestionsList(ctx, suggestions)
    }
  }
}

/** A tonnage within half a kilogram of the last one counts as the same. */
private const val SAME_TONNAGE = 0.5
