package dev.akkraizen.berill.plugins.workouts.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.ui.BerillIcons
import dev.akkraizen.berill.api.ui.animation.BerillMotion
import dev.akkraizen.berill.api.ui.cards.SectionCard
import dev.akkraizen.berill.api.ui.dayMonth
import dev.akkraizen.berill.api.ui.feedback.EmptyHint
import dev.akkraizen.berill.api.ui.interaction.BerillTextField
import dev.akkraizen.berill.api.ui.interaction.DialogKeys
import dev.akkraizen.berill.api.ui.interaction.interactive
import dev.akkraizen.berill.api.ui.parseAmount
import dev.akkraizen.berill.api.ui.toDateOrNull
import dev.akkraizen.berill.api.ui.today
import dev.akkraizen.berill.plugins.workouts.data.Cycle
import dev.akkraizen.berill.plugins.workouts.data.MaxSuggestion
import dev.akkraizen.berill.plugins.workouts.data.Program
import dev.akkraizen.berill.plugins.workouts.data.WorkoutDay
import dev.akkraizen.berill.plugins.workouts.data.WorkoutLog
import dev.akkraizen.berill.plugins.workouts.data.cycles
import dev.akkraizen.berill.plugins.workouts.data.formatKg
import dev.akkraizen.berill.plugins.workouts.data.formatKgInput
import dev.akkraizen.berill.plugins.workouts.data.logs
import dev.akkraizen.berill.plugins.workouts.data.maxFor
import dev.akkraizen.berill.plugins.workouts.data.maxSuggestions
import dev.akkraizen.berill.plugins.workouts.data.programs
import dev.akkraizen.berill.plugins.workouts.data.roundTo
import dev.akkraizen.berill.plugins.workouts.i18n.WorkoutsText
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus

/** Working weights shown under each 1RM: the share of it most programs ask for. */
private val WORKING_PERCENTS = listOf(70, 80, 90)

/**
 * Saved one-rep maxes as tiles: the number first, with the working weights it gives, so the list
 * reads at a glance. A tap edits or deletes; exercises that programs weigh in % of a 1RM
 * nobody has set yet are offered right below, one tap from being filled in.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MaxesCard(ctx: PluginContext, prefs: WorkoutPrefs) {
  val programData = remember(ctx) { programs(ctx) }
  val allPrograms by remember(programData) { programData.observe() }.collectAsState(emptyList())
  val cycleData = remember(ctx) { cycles(ctx) }
  val allCycles by remember(cycleData) { cycleData.observe() }.collectAsState(emptyList())
  val missing = remember(allPrograms, allCycles, prefs.maxes) {
    missingMaxes(allPrograms.map { it.value }, allCycles.map { it.value }, prefs.maxes)
  }
  var editing by remember { mutableStateOf<String?>(null) }
  val journal = remember(ctx) { logs(ctx) }
  val history by remember(journal) { journal.observe() }.collectAsState(emptyList())
  val suggestions = rememberMaxSuggestions(ctx, history.map { it.value }, prefs.maxes)

  SectionCard(WorkoutsText.maxes(), Icons.AutoMirrored.Outlined.TrendingUp) {
    Text(
      WorkoutsText.maxesHint(),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (suggestions.isNotEmpty()) {
      Text(
        WorkoutsText.maxUpdates(),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      MaxSuggestionsList(ctx, suggestions)
    }
    val sorted = prefs.maxes.entries.sortedBy { it.key.lowercase() }
    // While the last missing 1RM is being filled in, its section fades out still showing it.
    var lastMissing by remember { mutableStateOf(missing) }
    if (missing.isNotEmpty())
      lastMissing = missing
    // A saved 1RM moves from the chips into the tiles: the card follows in height instead of jumping.
    Column(Modifier.animateContentSize(BerillMotion.spatial()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      if (sorted.isEmpty())
        EmptyHint(WorkoutsText.noMaxes())
      else
        MaxTiles(sorted.map { it.key to it.value }, prefs.rounding) { editing = it }
      AnimatedVisibility(
        missing.isNotEmpty(),
        enter =
        expandVertically(BerillMotion.spatial(), expandFrom = Alignment.Top) + fadeIn(BerillMotion.slowEffects()),
        exit = shrinkVertically(
          BerillMotion.spatial(),
          shrinkTowards = Alignment.Top,
        ) + fadeOut(BerillMotion.effects()),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            WorkoutsText.maxesMissing(),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            lastMissing.forEach { name ->
              AssistChip(
                onClick = { editing = name },
                label = { Text(name) },
                leadingIcon = { Icon(BerillIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
              )
            }
          }
        }
      }
    }
  }

  editing?.let { name ->
    MaxDialog(
      name = name,
      current = prefs.maxes.maxFor(name),
      onDismiss = { editing = null },
      onSave = { value ->
        setMax(ctx, name, value)
        editing = null
      },
    )
  }
}

@Composable
private fun MaxTiles(maxes: List<Pair<String, Double>>, rounding: Double, onOpen: (String) -> Unit) {
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    val columns = (maxWidth / 200.dp).toInt().coerceIn(1, 3)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      maxes.chunked(columns).forEach { row ->
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          row.forEach { (name, value) ->
            MaxTile(name, value, rounding, Modifier.weight(1f).fillMaxHeight()) { onOpen(name) }
          }
          repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
      }
    }
  }
}

@Composable
private fun MaxTile(name: String, value: Double, rounding: Double, modifier: Modifier, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val numbers = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
  Surface(
    modifier = modifier.interactive(shape = RoundedCornerShape(12.dp), onClick = onClick),
    shape = RoundedCornerShape(12.dp),
    color = colors.surfaceContainer,
  ) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(
        name,
        style = MaterialTheme.typography.labelLarge,
        color = colors.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        WorkoutsText.kgValue(formatKg(value))(),
        style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
        fontWeight = FontWeight.SemiBold,
        color = colors.primary,
      )
      Spacer(Modifier.weight(1f))
      Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        WORKING_PERCENTS.forEach { percent ->
          Column {
            Text("$percent%", style = numbers, color = colors.onSurfaceVariant)
            Text(formatKg(roundTo(value * percent / 100.0, rounding)), style = numbers, fontWeight = FontWeight.Medium)
          }
        }
      }
    }
  }
}

@Composable
internal fun MaxDialog(name: String, current: Double?, onDismiss: () -> Unit, onSave: (Double?) -> Unit) {
  var text by remember { mutableStateOf(current?.let { formatKgInput(it) } ?: "") }
  val value = parseAmount(text)?.takeIf { it > 0 }
  val confirm: () -> Unit = { value?.let { onSave(roundTo(it, 0.5)) } }
  DialogKeys(onConfirm = confirm, confirmEnabled = value != null, onDismiss = onDismiss)
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(name) },
    text = {
      BerillTextField(
        text,
        { text = it },
        label = { Text(WorkoutsText.maxValue()) },
        singleLine = true,
        isError = text.isNotBlank() && value == null,
        modifier = Modifier.fillMaxWidth(),
      )
    },
    confirmButton = {
      TextButton(enabled = value != null, onClick = confirm) { Text(WorkoutsText.save()) }
    },
    dismissButton = {
      Row {
        if (current != null)
          TextButton(onClick = { onSave(null) }) {
            Text(WorkoutsText.delete(), color = MaterialTheme.colorScheme.error)
          }
        TextButton(onClick = onDismiss) { Text(WorkoutsText.cancel()) }
      }
    },
  )
}

/** Exercises that programs or cycles weigh in % of a 1RM that is not saved, each named once. */
internal fun missingMaxes(programs: List<Program>, cycles: List<Cycle>, maxes: Map<String, Double>): List<String> {
  val days: List<WorkoutDay> = programs.flatMap { it.days } +
    cycles.flatMap { cycle -> cycle.days + cycle.weekPrograms.values.flatMap { it.days } }
  return days.flatMap { it.exercises }
    .filter {
      it.percent != null && it.durationSeconds == null && it.name.isNotBlank() && maxes.maxFor(it.name) == null
    }
    .map { it.name.trim() }
    .distinctBy { it.lowercase() }
    .sortedBy { it.lowercase() }
}

/**
 * Exercises whose weight is set in % of a 1RM nobody has saved, as a banner that cannot be
 * overlooked, each name one tap from being filled in.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MissingMaxesBanner(ctx: PluginContext, names: List<String>) {
  if (names.isEmpty())
    return
  var editing by remember { mutableStateOf<String?>(null) }
  val colors = MaterialTheme.colorScheme
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(12.dp),
    color = colors.tertiaryContainer,
    contentColor = colors.onTertiaryContainer,
  ) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(WorkoutsText.missingMaxesBanner(), style = MaterialTheme.typography.bodyMedium)
      }
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        names.forEach { name ->
          AssistChip(
            onClick = { editing = name },
            label = { Text(name) },
            leadingIcon = { Icon(BerillIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
            colors = AssistChipDefaults.assistChipColors(containerColor = colors.surface),
          )
        }
      }
    }
  }
  editing?.let { name ->
    MaxDialog(
      name = name,
      current = null,
      onDismiss = { editing = null },
      onSave = { value ->
        setMax(ctx, name, value)
        editing = null
      },
    )
  }
}

/**
 * Saved 1RMs the journal shows were beaten, each with the set that beat it and one tap to take the
 * new value or to let it be.
 */
@Composable
internal fun MaxSuggestionsList(ctx: PluginContext, suggestions: List<MaxSuggestion>) {
  val colors = MaterialTheme.colorScheme
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    suggestions.forEach { s ->
      Surface(shape = RoundedCornerShape(12.dp), color = colors.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 12.dp, top = 10.dp, end = 4.dp, bottom = 4.dp)) {
          Text(s.exercise, style = MaterialTheme.typography.titleSmall)
          Text(
            WorkoutsText.maxUpdate(formatKg(s.current), formatKg(s.suggested))(),
            style = MaterialTheme.typography.titleMedium,
            color = colors.primary,
          )
          Text(
            WorkoutsText.maxUpdateBy(formatKg(s.set.weight), s.set.reps, s.date.toDateOrNull()?.dayMonth() ?: s.date)(),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
          )
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { dismissMax(ctx, s.exercise, s.suggested) }) { Text(WorkoutsText.notNow()) }
            TextButton(onClick = { setMax(ctx, s.exercise, s.suggested) }) { Text(WorkoutsText.update()) }
          }
        }
      }
    }
  }
}

/** Suggestions from the journal of the last [MAX_SUGGESTION_DAYS] days, kept current as logs and 1RMs change. */
@Composable
internal fun rememberMaxSuggestions(
  ctx: PluginContext,
  history: List<WorkoutLog>,
  maxes: Map<String, Double>,
): List<MaxSuggestion> {
  val dismissed = rememberDismissedMaxes(ctx)
  val since = today().minus(MAX_SUGGESTION_DAYS, DateTimeUnit.DAY)
  return remember(history, maxes, dismissed, since) { maxSuggestions(history, maxes, dismissed, since) }
}

private const val MAX_SUGGESTION_DAYS = 42
