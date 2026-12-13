package dev.akkraizen.berill.plugins.workouts.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.Item
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.ui.BerillIcons
import dev.akkraizen.berill.api.ui.animation.AnimatedRoute
import dev.akkraizen.berill.api.ui.cards.SectionCard
import dev.akkraizen.berill.api.ui.dayMonthShort
import dev.akkraizen.berill.api.ui.daysFromToday
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.feedback.EmptyHint
import dev.akkraizen.berill.api.ui.interaction.BerillTextField
import dev.akkraizen.berill.api.ui.interaction.DialogKeys
import dev.akkraizen.berill.api.ui.interaction.interactive
import dev.akkraizen.berill.api.ui.layout.PageActions
import dev.akkraizen.berill.api.ui.layout.PluginList
import dev.akkraizen.berill.api.ui.mondayOfWeek
import dev.akkraizen.berill.api.ui.nowMillis
import dev.akkraizen.berill.api.ui.plusDays
import dev.akkraizen.berill.api.ui.toDateOrNull
import dev.akkraizen.berill.api.ui.today
import dev.akkraizen.berill.plugins.workouts.WorkoutsPlugin
import dev.akkraizen.berill.plugins.workouts.data.Cycle
import dev.akkraizen.berill.plugins.workouts.data.DayProgress
import dev.akkraizen.berill.plugins.workouts.data.DayStatus
import dev.akkraizen.berill.plugins.workouts.data.PlannedExercise
import dev.akkraizen.berill.plugins.workouts.data.ProgramWeek
import dev.akkraizen.berill.plugins.workouts.data.WeekProgress
import dev.akkraizen.berill.plugins.workouts.data.WorkoutDay
import dev.akkraizen.berill.plugins.workouts.data.WorkoutLog
import dev.akkraizen.berill.plugins.workouts.data.cycleSource
import dev.akkraizen.berill.plugins.workouts.data.currentWeek
import dev.akkraizen.berill.plugins.workouts.data.cycles
import dev.akkraizen.berill.plugins.workouts.data.daysForWeek
import dev.akkraizen.berill.plugins.workouts.data.formatKg
import dev.akkraizen.berill.plugins.workouts.data.logFromPlan
import dev.akkraizen.berill.plugins.workouts.data.logs
import dev.akkraizen.berill.plugins.workouts.data.planned
import dev.akkraizen.berill.plugins.workouts.data.progress
import dev.akkraizen.berill.plugins.workouts.data.startWorkout
import dev.akkraizen.berill.plugins.workouts.data.weekSpans
import dev.akkraizen.berill.plugins.workouts.i18n.WorkoutsText
import kotlin.math.roundToInt

@Composable
internal fun CyclePage(ctx: PluginContext) {
  val route by ctx.nav.route.collectAsState()
  AnimatedRoute(route) { r ->
    if (r != null && r.startsWith(WorkoutsPlugin.CYCLE_ROUTE))
      CycleEditor(ctx, r.removePrefix(WorkoutsPlugin.CYCLE_ROUTE))
    else
      CycleList(ctx)
  }
}

internal fun Cycle.weekNow(): Int? = currentWeek(start.toDateOrNull()?.let { -it.daysFromToday() })

@Composable
private fun CycleList(ctx: PluginContext) {
  val collection = remember(ctx) { cycles(ctx) }
  val all by remember(collection) { collection.observe() }.collectAsState(emptyList())
  val journal = remember(ctx) { logs(ctx) }
  val history by remember(journal) { journal.observe() }.collectAsState(emptyList())
  var creating by remember { mutableStateOf(false) }
  val sorted = all.sortedByDescending { it.value.createdAt }

  PluginList {
    item {
      PageActions {
        FilledTonalButton(onClick = { creating = true }) {
          Ic(BerillIcons.Add, size = 18.dp)
          Spacer(Modifier.width(8.dp))
          Text(WorkoutsText.newCycle())
        }
      }
    }
    if (sorted.isEmpty())
      item { SectionCard { EmptyHint(WorkoutsText.noCycles()) } }
    items(sorted, key = { it.id }) { item -> CycleCard(ctx, item, history) }
  }

  if (creating)
    CreateCycleDialog(
      onDismiss = { creating = false },
      onCreate = { name, weeks ->
        val id = ctx.data.newId()
        collection.save(
          id,
          Cycle(
            title = name,
            weeks = weeks,
            start = today().mondayOfWeek().toString(),
            days = listOf(WorkoutDay(WorkoutsText.dayTitle(1)())),
            createdAt = nowMillis(),
          ),
        )
        creating = false
        ctx.nav.open(WorkoutsPlugin.CYCLE_ROUTE + id)
      },
    )
}

@Composable
private fun CycleCard(ctx: PluginContext, item: Item<Cycle>, history: List<Item<WorkoutLog>>) {
  val c = item.value
  val prefs = rememberWorkoutPrefs(ctx)
  val now = c.weekNow()
  val total = c.weeks.coerceAtLeast(1)
  var shown by rememberSaveable(item.id) { mutableIntStateOf(now ?: 1) }
  val week = shown.coerceIn(1, total)
  val progress = remember(c, history, prefs.maxes, prefs.rounding) {
    c.progress(item.id, history, prefs.maxes, prefs.rounding, today())
  }
  val plannedDays = progress.sumOf { it.days.size }
  val open = { ctx.nav.open(WorkoutsPlugin.CYCLE_ROUTE + item.id) }
  SectionCard(
    c.title.ifBlank { WorkoutsText.pageCycle() },
    Icons.Outlined.CalendarMonth,
    trailing = { TextButton(onClick = open) { Text(WorkoutsText.edit()) } },
    collapseKey = "workouts/cycle/${item.id}",
  ) {
    Text(
      listOfNotNull(
        WorkoutsText.weeks(c.weeks),
        now?.let { WorkoutsText.week(it)() + " — " + WorkoutsText.currentWeek() },
        WorkoutsText.cycleDone(progress.sumOf { it.doneDays }, plannedDays)().takeIf { plannedDays > 0 },
      )
        .joinToString(" · "),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    if (total > 1)
      WeeksOverview(c, progress, week, now) { shown = it }

    WeekSwitcher(c, week, now, onPrevious = { shown = week - 1 }, onNext = { shown = week + 1 })
    if (total > 1)
      WeekSlider(week, total) { shown = it }
    if (now != null && week != now)
      TextButton(onClick = { shown = now }) { Text(WorkoutsText.toCurrentWeek()) }

    val weekProgress = progress[week - 1]
    if (weekProgress.days.isNotEmpty())
      WeekPlanFact(weekProgress)

    val days = c.daysForWeek(week)
    if (days.isEmpty())
      EmptyHint(WorkoutsText.programSummaryEmpty())
    days.forEachIndexed { d, day ->
      val planned = day.exercises.indices.map { e -> c.planned(week, d, e, prefs.maxes, prefs.rounding) }
      val fact = weekProgress.days.getOrNull(d)
      val logId = fact?.logId
      DayStartRow(
        day.title,
        planned.map { plannedSummary(it) },
        collapseKey = "workouts/cycle/${item.id}/$week/$d",
        status = fact?.let { { DayFact(it) } },
        actionLabel = when (fact?.status) {
          DayStatus.DONE -> WorkoutsText.open()
          DayStatus.STARTED -> WorkoutsText.resume()
          else -> null
        },
      ) {
        if (logId != null)
          ctx.nav.openPlugin(WorkoutsPlugin.id, WorkoutsPlugin.LOG_ROUTE + logId, WorkoutsPlugin.PAGE_JOURNAL)
        else
          startWorkout(
            ctx,
            WorkoutsText.fromCycle(c.title, week, day.title)(),
            cycleSource(item.id, week, d),
            logFromPlan(planned),
          )
      }
    }
  }
}

private fun Cycle.isDeload(week: Int) = deloadLast && weeks > 1 && week == weeks

private fun weekPlanTitle(plan: ProgramWeek?): String =
  plan?.title?.ifBlank { WorkoutsText.pageProgram() } ?: WorkoutsText.template()

/** Which program runs in which weeks; tapping a row shows that week below. */
@Composable
private fun WeeksOverview(c: Cycle, progress: List<WeekProgress>, shown: Int, now: Int?, onSelect: (Int) -> Unit) {
  val colors = MaterialTheme.colorScheme
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(WorkoutsText.weeksOverview(), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
    c.weekSpans().forEach { span ->
      val selected = shown in span.from..span.to
      Row(
        Modifier
          .fillMaxWidth()
          .clip(MaterialTheme.shapes.small)
          .background(if (selected) colors.secondaryContainer else Color.Transparent)
          .interactive { onSelect(if (now != null && now in span.from..span.to) now else span.from) }
          .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          if (span.from == span.to) WorkoutsText.week(span.from)() else WorkoutsText.weekRange(span.from, span.to)(),
          style = MaterialTheme.typography.bodyMedium,
          color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
          modifier = Modifier.width(112.dp),
        )
        Text(
          weekPlanTitle(span.plan),
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
          color = if (selected) colors.onSecondaryContainer else colors.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        if (now != null && now in span.from..span.to)
          Text(WorkoutsText.currentWeek(), style = MaterialTheme.typography.labelMedium, color = colors.primary)
        val weeks = progress.filter { it.week in span.from..span.to }
        val planned = weeks.sumOf { it.days.size }
        if (planned > 0)
          Text(
            "${weeks.sumOf { it.doneDays }}/$planned",
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
          )
      }
    }
  }
}

@Composable
private fun WeekSwitcher(c: Cycle, week: Int, now: Int?, onPrevious: () -> Unit, onNext: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val start = c.start.toDateOrNull()?.plusDays((week - 1) * 7)
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    IconButton(onClick = onPrevious, enabled = week > 1) {
      Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, WorkoutsText.weekPrevious())
    }
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
      val marks = listOfNotNull(
        WorkoutsText.currentWeek().takeIf { week == now },
        WorkoutsText.deloadWeek().takeIf { c.isDeload(week) },
      )
      Text(
        WorkoutsText.week(week)() + if (marks.isEmpty()) "" else " · " + marks.joinToString(", "),
        style = MaterialTheme.typography.titleSmall,
        textAlign = TextAlign.Center,
      )
      Text(
        listOfNotNull(
          weekPlanTitle(c.weekPrograms[week]),
          start?.let { "${it.dayMonthShort()} — ${it.plusDays(6).dayMonthShort()}" },
        ).joinToString(" · "),
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
    IconButton(onClick = onNext, enabled = week < c.weeks) {
      Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, WorkoutsText.weekNext())
    }
  }
}

/** Drag across all weeks of the cycle; each step is one week. */
@Composable
private fun WeekSlider(week: Int, total: Int, onSelect: (Int) -> Unit) {
  val colors = MaterialTheme.colorScheme
  val interaction = remember { MutableInteractionSource() }
  Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
    Slider(
      value = week.toFloat(),
      onValueChange = { value ->
        val picked = value.roundToInt().coerceIn(1, total)
        if (picked != week)
          onSelect(picked)
      },
      modifier = Modifier.height(24.dp),
      valueRange = 1f..total.toFloat(),
      steps = (total - 2).coerceAtLeast(0),
      interactionSource = interaction,
      thumb = {
        SliderDefaults.Thumb(interaction, thumbSize = DpSize(4.dp, 20.dp))
      },
      track = { state ->
        SliderDefaults.Track(
          state,
          modifier = Modifier.height(6.dp),
          thumbTrackGapSize = 4.dp,
          trackInsideCornerSize = 2.dp,
        )
      },
    )
    Row(Modifier.fillMaxWidth()) {
      Text("1", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
      Spacer(Modifier.weight(1f))
      Text(total.toString(), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
    }
  }
}

/** What the journal holds for the shown week against what the plan asked for. */
@Composable
private fun WeekPlanFact(p: WeekProgress) {
  val colors = MaterialTheme.colorScheme
  Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(WorkoutsText.planFact(), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
    Text(
      listOfNotNull(
        WorkoutsText.weekWorkouts(p.doneDays, p.days.size)(),
        WorkoutsText.weekSets(p.doneSets, p.plannedSets)().takeIf { p.plannedSets > 0 },
        WorkoutsText.weekMissed(p.missedDays)().takeIf { p.missedDays > 0 },
      ).joinToString(" · "),
      style = MaterialTheme.typography.bodyMedium,
    )
    if (p.plannedSets > 0)
      LinearProgressIndicator(
        progress = { (p.doneSets.toFloat() / p.plannedSets).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth(),
      )
    if (p.plannedTonnage > 0 || p.tonnage > 0)
      Text(
        WorkoutsText.weekTonnage() + ": " +
          if (p.plannedTonnage > 0)
            WorkoutsText.tonnageOf(formatKg(p.tonnage), formatKg(p.plannedTonnage))()
          else
            WorkoutsText.kgValue(formatKg(p.tonnage))(),
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant,
      )
  }
}

@Composable
private fun DayFact(d: DayProgress) {
  val colors = MaterialTheme.colorScheme
  val (label, color) = when (d.status) {
    DayStatus.DONE -> WorkoutsText.dayDone() to colors.primary
    DayStatus.STARTED -> WorkoutsText.dayStarted() to colors.tertiary
    DayStatus.MISSED -> WorkoutsText.dayMissed() to colors.error
    DayStatus.PLANNED -> return
  }
  Text(
    listOfNotNull(
      label,
      WorkoutsText.weekSets(d.doneSets, d.plannedSets)().takeIf { d.plannedSets > 0 && d.status != DayStatus.MISSED },
      WorkoutsText.kgValue(formatKg(d.tonnage))().takeIf { d.tonnage > 0 },
    ).joinToString(" · "),
    style = MaterialTheme.typography.bodySmall,
    color = color,
  )
}

private fun plannedSummary(p: PlannedExercise): String {
  val weight = when {
    p.weight != null -> WorkoutsText.kgValue(formatKg(p.weight))()
    p.missingMax -> WorkoutsText.noMax()
    else -> null
  }
  return listOfNotNull(
    p.name.ifBlank { WorkoutsText.exercise() } +
      " " +
      (
        p.durationSeconds?.let { WorkoutsText.timingSummary(p.sets, it, p.durationPerSet) }
          ?: WorkoutsText.setsReps(p.sets, p.reps)()
        ),
    weight,
  )
    .joinToString(" · ")
}

@Composable
private fun CreateCycleDialog(onDismiss: () -> Unit, onCreate: (String, Int) -> Unit) {
  var name by remember { mutableStateOf("") }
  var weeks by remember { mutableStateOf("4") }
  val weeksValue = weeks.toIntOrNull()?.takeIf { it in 1..52 }
  val confirm: () -> Unit = { onCreate(name.trim(), weeksValue ?: 4) }
  DialogKeys(onConfirm = confirm, confirmEnabled = name.isNotBlank() && weeksValue != null, onDismiss = onDismiss)
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(WorkoutsText.newCycle()) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BerillTextField(name, {
          name = it
        }, label = { Text(WorkoutsText.name(), maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true)
        BerillTextField(
          weeks,
          { weeks = it.filter(Char::isDigit).take(2) },
          label = { Text(WorkoutsText.weeksCount(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          singleLine = true,
          isError = weeksValue == null,
        )
      }
    },
    confirmButton = {
      TextButton(enabled = name.isNotBlank() && weeksValue != null, onClick = confirm) {
        Text(WorkoutsText.create())
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(WorkoutsText.cancel()) } },
  )
}
