package dev.akkraizen.berill.plugins.workouts.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.ui.BerillIcons
import dev.akkraizen.berill.api.ui.cards.SectionCard
import dev.akkraizen.berill.api.ui.cards.Stat
import dev.akkraizen.berill.api.ui.cards.StatTiles
import dev.akkraizen.berill.api.ui.dayMonth
import dev.akkraizen.berill.api.ui.dialogs.DeleteButton
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.feedback.EmptyHint
import dev.akkraizen.berill.api.ui.feedback.Tone
import dev.akkraizen.berill.api.ui.fields.BodyEditor
import dev.akkraizen.berill.api.ui.interaction.BerillChip
import dev.akkraizen.berill.api.ui.layout.DetailHeader
import dev.akkraizen.berill.api.ui.layout.PluginList
import dev.akkraizen.berill.api.ui.layout.TwoPane
import dev.akkraizen.berill.api.ui.toDateOrNull
import dev.akkraizen.berill.plugins.workouts.data.CUSTOM_PREFIX
import dev.akkraizen.berill.plugins.workouts.data.CatalogExercise
import dev.akkraizen.berill.plugins.workouts.data.CustomExercise
import dev.akkraizen.berill.plugins.workouts.data.ExerciseMode
import dev.akkraizen.berill.plugins.workouts.data.ExerciseSession
import dev.akkraizen.berill.plugins.workouts.data.LoggedSet
import dev.akkraizen.berill.plugins.workouts.data.customExercises
import dev.akkraizen.berill.plugins.workouts.data.doneSets
import dev.akkraizen.berill.plugins.workouts.data.formatDuration
import dev.akkraizen.berill.plugins.workouts.data.formatKg
import dev.akkraizen.berill.plugins.workouts.data.logs
import dev.akkraizen.berill.plugins.workouts.data.maxFor
import dev.akkraizen.berill.plugins.workouts.data.mode
import dev.akkraizen.berill.plugins.workouts.data.roundTo
import dev.akkraizen.berill.plugins.workouts.data.sessions
import dev.akkraizen.berill.plugins.workouts.i18n.CatalogText
import dev.akkraizen.berill.plugins.workouts.i18n.WorkoutsText

@Composable
internal fun ExerciseScreen(ctx: PluginContext, id: String) {
  val catalog = rememberCatalog(ctx)
  val ex = catalog.find(id)
  val logCollection = remember(ctx) { logs(ctx) }
  val allLogs by remember(logCollection) { logCollection.observe() }.collectAsState(emptyList())
  val prefs = rememberWorkoutPrefs(ctx)
  var editing by remember { mutableStateOf(false) }

  if (ex == null) {
    PluginList { item { EmptyHint(CatalogText.nothing()) } }
    return
  }
  val sessions = remember(ex, allLogs) { ex.sessions(allLogs.map { it.value }) }
  val savedMax = ex.aliases.firstNotNullOfOrNull { prefs.maxes.maxFor(it) }
  val customId = if (ex.custom) id.removePrefix(CUSTOM_PREFIX) else null
  val images = rememberExerciseImages(ctx)

  PluginList {
    item {
      DetailHeader(ex.name, Icons.Outlined.FitnessCenter) {
        if (customId != null)
          IconButton(onClick = { editing = true }) { Ic(BerillIcons.Edit) }
      }
    }
    item { ExerciseTags(ex) }
    item {
      TwoPane(
        left = {
          ExerciseImageCard(ctx, ex, images)
          TechniqueCard(ctx, ex, customId)
          ProgressCard(ctx, ex, sessions, savedMax)
        },
        right = { HistoryCard(sessions) },
        leftWeight = 1f,
      )
    }
    item {
      if (customId != null)
        DeleteCustomExerciseButton(ctx, customId)
      else
        HideExerciseButton(ctx, ex.id)
    }
  }

  if (editing && customId != null) {
    EditCustomExerciseDialog(
      ctx,
      customId,
      existing = catalog.visible.filter { it.id != id },
      onDismiss = { editing = false },
    )
  }
}

private val STAT_TILE_MIN_WIDTH = 130.dp
private const val HISTORY_LIMIT = 30
private const val MAX_ROUNDING_KG = 0.5

@Composable
private fun ExerciseTags(ex: CatalogExercise) {
  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    TagChip(CatalogText.muscleLabel(ex.muscle))
    TagChip(CatalogText.equipmentLabel(ex.equipment))
    TagChip(WorkoutsText.modeLabel(ex.mode), leadingIcon = { Ic(ex.mode.icon(), size = 18.dp) })
    if (ex.custom)
      TagChip(CatalogText.custom())
  }
}

@Composable
private fun TagChip(text: String, leadingIcon: (@Composable () -> Unit)? = null) {
  BerillChip(
    onClick = null,
    label = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    leadingIcon = leadingIcon,
  )
}

/** Built-in exercises show their description; custom ones let the user edit it. */
@Composable
private fun TechniqueCard(ctx: PluginContext, ex: CatalogExercise, customId: String?) {
  SectionCard(CatalogText.technique(), Icons.Outlined.MenuBook) {
    if (customId == null) {
      Text(ex.description.orEmpty())
      return@SectionCard
    }
    BodyEditor(
      ex.description.orEmpty(),
      { notes -> updateCustomExercise(ctx, customId) { it.copy(notes = notes.ifBlank { null }) } },
      placeholder = CatalogText.notes(),
    )
  }
}

@Composable
private fun ProgressCard(ctx: PluginContext, ex: CatalogExercise, sessions: List<ExerciseSession>, savedMax: Double?) {
  val best = sessions.mapNotNull { it.best }.maxByOrNull { it.second }
  SectionCard(CatalogText.progress(), Icons.Outlined.TrendingUp) {
    TimedProgress(sessions.filter { it.longestSeconds != null })
    if (ex.mode == ExerciseMode.REPETITIONS)
      StrengthStats(sessions, best, savedMax)
    val points = sessions.reversed().mapNotNull { it.best?.second }
    if (points.size >= 2)
      Sparkline(points)
    if (best != null && savedMax == null) {
      TextButton(onClick = { setMax(ctx, ex.name, roundTo(best.second, MAX_ROUNDING_KG)) }) {
        Text(WorkoutsText.saveAsMax())
      }
    }
  }
}

@Composable
private fun TimedProgress(timedSessions: List<ExerciseSession>) {
  if (timedSessions.isEmpty())
    return
  StatTiles(
    listOf(
      Stat(
        WorkoutsText.longestDuration(),
        formatDuration(timedSessions.maxOf { it.longestSeconds!! }),
        tone = Tone.Good,
        icon = Icons.Outlined.Timer,
      ),
      Stat(
        WorkoutsText.totalDuration(),
        formatDuration(timedSessions.sumOf { it.durationSeconds }),
        icon = Icons.Outlined.HourglassEmpty,
      ),
      Stat(CatalogText.sessions(), timedSessions.size.toString(), icon = Icons.Outlined.History),
    ),
    minTileWidth = STAT_TILE_MIN_WIDTH,
  )
  val durations = timedSessions.reversed().map { it.durationSeconds.toDouble() }
  if (durations.size >= 2)
    Sparkline(durations)
}

@Composable
private fun StrengthStats(sessions: List<ExerciseSession>, best: Pair<LoggedSet, Double>?, savedMax: Double?) {
  StatTiles(
    listOf(
      Stat(
        CatalogText.savedMax(),
        savedMax?.let { WorkoutsText.kgValue(formatKg(it))() } ?: CatalogText.never(),
      ),
      Stat(
        CatalogText.bestEstimate(),
        best?.let { WorkoutsText.kgValue(formatKg(roundTo(it.second, MAX_ROUNDING_KG)))() }
          ?: CatalogText.never(),
        sub = best?.first?.let(::bestSetText),
      ),
      Stat(CatalogText.sessions(), sessions.size.toString()),
      Stat(
        CatalogText.lastTime(),
        sessions.firstOrNull()?.date?.toDateOrNull()?.dayMonth() ?: CatalogText.never(),
      ),
    ),
    minTileWidth = STAT_TILE_MIN_WIDTH,
  )
}

@Composable
private fun HistoryCard(sessions: List<ExerciseSession>) {
  SectionCard(CatalogText.history(), Icons.Outlined.History) {
    if (sessions.isEmpty())
      EmptyHint(CatalogText.noHistory())
    sessions.take(HISTORY_LIMIT).forEach { HistoryRow(it) }
  }
}

@Composable
private fun HistoryRow(session: ExerciseSession) {
  Row(
    Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(session.date.toDateOrNull()?.dayMonth() ?: session.date, modifier = Modifier.weight(1f))
    Column(horizontalAlignment = Alignment.End) {
      Text(sessionHeadline(session), style = MaterialTheme.typography.titleSmall)
      Text(
        sessionSummary(session),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

/** The most telling result of a session: its longest set, best set or number of sets. */
private fun sessionHeadline(session: ExerciseSession): String = session.longestSeconds?.let { formatDuration(it) }
  ?: session.best?.first?.let(::bestSetText)
  ?: CatalogText.setsCount(session.doneSets)

private fun sessionSummary(session: ExerciseSession): String = listOfNotNull(
  CatalogText.setsCount(session.doneSets),
  session.durationSeconds.takeIf { it > 0 }?.let { WorkoutsText.durationValue(it)() },
  session.volume.takeIf { it > 0 }?.let { CatalogText.volume(formatKg(it))() },
)
  .joinToString(" · ")

private fun bestSetText(set: LoggedSet): String = CatalogText.bestSet(formatKg(set.weight!!), set.reps!!)()

@Composable
private fun DeleteCustomExerciseButton(ctx: PluginContext, customId: String) {
  DeleteButton(CatalogText.exerciseWord()) {
    customExercises(ctx).delete(customId)
    ctx.nav.back()
  }
}

@Composable
private fun HideExerciseButton(ctx: PluginContext, exerciseId: String) {
  TextButton(
    onClick = {
      setHidden(ctx, exerciseId, true)
      ctx.nav.back()
    },
  ) {
    Ic(Icons.Outlined.VisibilityOff, size = 18.dp)
    Spacer(Modifier.width(6.dp))
    Text(CatalogText.hide())
  }
}

@Composable
private fun EditCustomExerciseDialog(
  ctx: PluginContext,
  customId: String,
  existing: List<CatalogExercise>,
  onDismiss: () -> Unit,
) {
  val current = customExercises(ctx).get(customId) ?: return
  ExerciseDialog(
    initial = current,
    muscle = current.muscle,
    existing = existing,
    onDismiss = onDismiss,
    onSave = { edited ->
      updateCustomExercise(ctx, customId) {
        it.copy(
          name = edited.name,
          muscle = edited.muscle,
          equipment = edited.equipment,
          mode = edited.mode,
        )
      }
      onDismiss()
    },
  )
}

/** Rewrites a custom exercise from its freshest stored version, so concurrent edits survive. */
private fun updateCustomExercise(ctx: PluginContext, customId: String, change: (CustomExercise) -> CustomExercise) {
  val exercises = customExercises(ctx)
  exercises.get(customId)?.let { fresh -> exercises.save(customId, change(fresh)) }
}

@Composable
private fun Sparkline(values: List<Double>) {
  val color = MaterialTheme.colorScheme.primary
  val lo = values.min()
  val hi = values.max()
  val span = (hi - lo).takeIf { it > 0 } ?: 1.0
  Canvas(Modifier.fillMaxWidth().height(64.dp)) {
    val path = Path()
    values.forEachIndexed { i, v ->
      val x = size.width * i / (values.size - 1)
      val y = (size.height * (1 - (v - lo) / span)).toFloat()
      if (i == 0)
        path.moveTo(x, y)
      else
        path.lineTo(x, y)
    }
    drawPath(
      path,
      color,
      style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
    val lastY = (size.height * (1 - (values.last() - lo) / span)).toFloat()
    drawCircle(color, 4.dp.toPx(), Offset(size.width, lastY))
  }
}
