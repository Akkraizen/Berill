package dev.akkraizen.berill.plugins.workouts.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.Item
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.ui.BerillIcons
import dev.akkraizen.berill.api.ui.animation.BerillMotion
import dev.akkraizen.berill.api.ui.cards.CollapseToggle
import dev.akkraizen.berill.api.ui.cards.SectionCard
import dev.akkraizen.berill.api.ui.cards.rememberExpanded
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.feedback.EmptyHint
import dev.akkraizen.berill.api.ui.feedback.EmptyState
import dev.akkraizen.berill.api.ui.interaction.interactive
import dev.akkraizen.berill.api.ui.layout.PageActions
import dev.akkraizen.berill.api.ui.layout.PluginList
import dev.akkraizen.berill.api.ui.nowMillis
import dev.akkraizen.berill.plugins.workouts.WorkoutsPlugin
import dev.akkraizen.berill.plugins.workouts.data.DEFAULT_ROUNDING
import dev.akkraizen.berill.plugins.workouts.data.Exercise
import dev.akkraizen.berill.plugins.workouts.data.Program
import dev.akkraizen.berill.plugins.workouts.data.WorkoutDay
import dev.akkraizen.berill.plugins.workouts.data.formatKg
import dev.akkraizen.berill.plugins.workouts.data.logFromDay
import dev.akkraizen.berill.plugins.workouts.data.programs
import dev.akkraizen.berill.plugins.workouts.data.resolvedWeight
import dev.akkraizen.berill.plugins.workouts.data.startWorkout
import dev.akkraizen.berill.plugins.workouts.i18n.WorkoutsText

@Composable
internal fun ProgramList(ctx: PluginContext) {
  val collection = remember(ctx) { programs(ctx) }
  val all by remember(collection) { collection.observe() }.collectAsState(emptyList())
  var creating by remember { mutableStateOf(false) }
  val sorted = all.sortedBy { it.value.createdAt }

  PluginList {
    item {
      PageActions {
        FilledTonalButton(onClick = { creating = true }) {
          Ic(BerillIcons.Add, size = 18.dp)
          Spacer(Modifier.width(8.dp))
          Text(WorkoutsText.newProgram())
        }
      }
    }
    if (sorted.isEmpty())
      item {
        SectionCard {
          EmptyState(
            Icons.AutoMirrored.Outlined.ListAlt,
            WorkoutsText.noPrograms(),
            actionLabel = WorkoutsText.newProgram(),
          ) {
            creating = true
          }
        }
      }
    items(sorted, key = { it.id }) { item -> Box(Modifier.animateItem()) { ProgramCard(ctx, item) } }
  }

  if (creating)
    NameDialog(
      title = WorkoutsText.newProgram(),
      onDismiss = { creating = false },
      onCreate = { name ->
        val id = ctx.data.newId()
        collection.save(
          id,
          Program(name, days = listOf(WorkoutDay(WorkoutsText.dayTitle(1)())), createdAt = nowMillis()),
        )
        creating = false
        ctx.nav.open(WorkoutsPlugin.PROGRAM_ROUTE + id)
      },
    )
}

@Composable
private fun ProgramCard(ctx: PluginContext, item: Item<Program>) {
  val prefs = rememberWorkoutPrefs(ctx)
  val p = item.value
  val open = { ctx.nav.open(WorkoutsPlugin.PROGRAM_ROUTE + item.id) }
  SectionCard(
    p.title.ifBlank { WorkoutsText.pageProgram() },
    Icons.AutoMirrored.Outlined.ListAlt,
    trailing = { TextButton(onClick = open) { Text(WorkoutsText.edit()) } },
    collapseKey = "workouts/program/${item.id}",
  ) {
    if (p.days.isEmpty())
      EmptyHint(WorkoutsText.programSummaryEmpty())
    // A missing 1RM is said once for the program, not on every exercise that needs it.
    val missing = p.days.flatMap { it.exercises }.filter { it.needsMax(prefs.maxes, prefs.rounding) }
      .map { it.name.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
    MissingMaxesBanner(ctx, missing)
    val lines = p.days.map { day -> day.exercises.map { exerciseSummary(it, prefs.maxes, prefs.rounding) } }
    SharedExerciseColumns(lines.flatten()) {
      p.days.forEachIndexed { d, day ->
        DayStartRow(
          day.title,
          lines[d],
          collapseKey = "workouts/program/${item.id}/$d",
          quiet = true,
        ) {
          startWorkout(
            ctx,
            WorkoutsText.fromProgram(p.title, day.title)(),
            "program:${item.id}:$d",
            logFromDay(day, prefs.maxes, prefs.rounding),
          )
        }
      }
    }
  }
}

/** Whether the weight is set in % of a 1RM that is not known, so it cannot be shown in kilograms. */
private fun Exercise.needsMax(maxes: Map<String, Double>, rounding: Double) =
  durationSeconds == null && percent != null && resolvedWeight(maxes, rounding) == null

/** One exercise of a day, split so its sets and weight can stand in columns of their own. */
internal data class ExerciseLine(val name: String, val volume: String, val weight: String? = null) {
  /** The same line as plain text, for places that have no columns, such as widgets. */
  fun text(): String = listOfNotNull("$name $volume", weight).joinToString(" · ")
}

internal fun exerciseSummary(
  e: Exercise,
  maxes: Map<String, Double> = emptyMap(),
  rounding: Double = DEFAULT_ROUNDING,
): ExerciseLine {
  val weight = if (e.durationSeconds !=
    null
  ) null else e.resolvedWeight(maxes, rounding)?.let { WorkoutsText.kgValue(formatKg(it))() }
    ?: e.percent?.let { WorkoutsText.percentOfMaxShort(formatKg(it))() }
  return ExerciseLine(
    e.name.ifBlank { WorkoutsText.exercise() },
    e.durationSeconds?.let { WorkoutsText.timingSummary(e.sets, it, e.durationPerSet) }
      ?: WorkoutsText.setsReps(e.sets, e.reps)(),
    weight,
  )
}

@Composable
internal fun DayStartRow(
  title: String,
  exercises: List<ExerciseLine>,
  collapseKey: String? = null,
  status: (@Composable () -> Unit)? = null,
  actionLabel: String? = null,
  quiet: Boolean = false,
  onStart: () -> Unit,
) {
  var expanded by rememberExpanded(collapseKey)
  val collapsible = collapseKey != null && exercises.isNotEmpty()
  // No spacing between header and list: the gap is part of the list, so it opens and closes with it.
  Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
    Row(
      Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        Modifier.weight(1f).let { if (collapsible) it.interactive(bleed = 6.dp) { expanded = !expanded } else it },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        if (collapsible)
          CollapseToggle(expanded) { expanded = !expanded }
        Column {
          Text(title, style = MaterialTheme.typography.titleSmall)
          AnimatedVisibility(
            collapsible && !expanded,
            enter =
            expandVertically(BerillMotion.spatial(), expandFrom = Alignment.Top) + fadeIn(BerillMotion.slowEffects()),
            exit =
            shrinkVertically(BerillMotion.spatial(), shrinkTowards = Alignment.Top) + fadeOut(BerillMotion.effects()),
          ) {
            Text(
              WorkoutsText.exercises(exercises.size),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          status?.invoke()
        }
      }
      // Quiet where the day is browsed rather than picked: the Today page is where a workout starts.
      when {
        actionLabel != null && quiet -> TextButton(onClick = onStart) { Text(actionLabel) }

        actionLabel != null -> OutlinedButton(onClick = onStart) { Text(actionLabel) }

        quiet -> TextButton(onClick = onStart) {
          Ic(Icons.Outlined.PlayArrow, size = 18.dp)
          Spacer(Modifier.width(6.dp))
          Text(WorkoutsText.start())
        }

        else -> FilledTonalButton(onClick = onStart) {
          Ic(Icons.Outlined.PlayArrow, size = 18.dp)
          Spacer(Modifier.width(6.dp))
          Text(WorkoutsText.start())
        }
      }
    }
    AnimatedVisibility(
      !collapsible || expanded,
      enter = expandVertically(BerillMotion.spatial(), expandFrom = Alignment.Top) +
        fadeIn(BerillMotion.slowEffects()) +
        slideInVertically(BerillMotion.spatial()) { -it / 8 },
      exit = shrinkVertically(BerillMotion.spatial(), shrinkTowards = Alignment.Top) +
        fadeOut(BerillMotion.effects()) +
        slideOutVertically(BerillMotion.spatial()) { -it / 8 },
    ) {
      Box(Modifier.padding(top = 8.dp)) { ExerciseTable(exercises) }
    }
  }
}

/** Where the sets and weight columns start: measured once for every day of a card, so all its days share them. */
internal class ExerciseColumns(val name: Dp, val volume: Dp, val weight: Dp)

private val LocalExerciseColumns = staticCompositionLocalOf<ExerciseColumns?> { null }

/** Lines up the exercise tables of every day inside [content] on the same columns, measured from all of [lines]. */
@Composable
internal fun SharedExerciseColumns(lines: List<ExerciseLine>, content: @Composable () -> Unit) {
  CompositionLocalProvider(LocalExerciseColumns provides rememberExerciseColumns(lines), content = content)
}

@Composable
private fun rememberExerciseColumns(lines: List<ExerciseLine>): ExerciseColumns {
  val body = MaterialTheme.typography.bodyMedium
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  return remember(lines, body, density) {
    fun widest(texts: List<String>, style: TextStyle) =
      with(density) { (texts.maxOfOrNull { measurer.measure(it, style).size.width } ?: 0).toDp() }
    ExerciseColumns(
      name = widest(lines.map { it.name }, body),
      volume = widest(lines.map { it.volume }, body.copy(fontFeatureSettings = "tnum")),
      weight = widest(
        lines.mapNotNull {
          it.weight
        },
        body.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Medium),
      ),
    )
  }
}

/**
 * The exercises as a table whose columns sit right after the longest name, like tab stops,
 * so the eye does not travel across the whole card from a name to its sets and weight.
 * Inside [SharedExerciseColumns] the stops are the card's, so every day lines up with the others.
 * A very long name does not push the columns past [NAME_SHARE] of the width: it wraps instead.
 * On a narrow screen the names give way first, so a weight such as "80% 1ПМ" stays on one line.
 * Columns are left-aligned: digits of equal width then keep "×" and the weights' first digits in one line.
 */
@Composable
private fun ExerciseTable(lines: List<ExerciseLine>) {
  val body = MaterialTheme.typography.bodyMedium
  val numbers = body.copy(fontFeatureSettings = "tnum")
  val columns = LocalExerciseColumns.current ?: rememberExerciseColumns(lines)
  val weighted = lines.any { it.weight != null }
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    val others = NUMBER_WIDTH + COLUMN_GAP + columns.volume + if (weighted) COLUMN_GAP + columns.weight else 0.dp
    val nameWidth = minOf(
      columns.name,
      maxWidth * NAME_SHARE,
      maxWidth - others,
    ).coerceAtLeast(maxWidth * NAME_MIN_SHARE)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      lines.forEachIndexed { index, line ->
        Row(verticalAlignment = Alignment.Top) {
          Text(
            "${index + 1}.",
            modifier = Modifier.width(NUMBER_WIDTH),
            style = numbers,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(line.name, modifier = Modifier.width(nameWidth), style = body)
          Spacer(Modifier.width(COLUMN_GAP))
          Text(
            line.volume,
            modifier = Modifier.width(columns.volume),
            style = numbers,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (weighted) {
            Spacer(Modifier.width(COLUMN_GAP))
            Text(
              line.weight.orEmpty(),
              modifier = Modifier.weight(1f),
              style = numbers.copy(fontWeight = FontWeight.Medium),
            )
          }
        }
      }
    }
  }
}

private const val NAME_SHARE = 0.5f
private const val NAME_MIN_SHARE = 0.3f
private val NUMBER_WIDTH = 24.dp
private val COLUMN_GAP = 16.dp
