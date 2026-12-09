package dev.akkraizen.berill.plugins.workouts.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.MaterialTheme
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
import dev.akkraizen.berill.api.ui.dayMonthShort
import dev.akkraizen.berill.api.ui.interaction.interactive
import dev.akkraizen.berill.api.ui.plusDays
import dev.akkraizen.berill.plugins.workouts.data.ProgramWeek
import dev.akkraizen.berill.plugins.workouts.data.weekSpans
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.Item
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.ui.BerillIcons
import dev.akkraizen.berill.api.ui.animation.AnimatedRoute
import dev.akkraizen.berill.api.ui.cards.SectionCard
import dev.akkraizen.berill.api.ui.daysFromToday
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.feedback.EmptyHint
import dev.akkraizen.berill.api.ui.interaction.BerillTextField
import dev.akkraizen.berill.api.ui.interaction.DialogKeys
import dev.akkraizen.berill.api.ui.layout.PageActions
import dev.akkraizen.berill.api.ui.layout.PluginList
import dev.akkraizen.berill.api.ui.mondayOfWeek
import dev.akkraizen.berill.api.ui.nowMillis
import dev.akkraizen.berill.api.ui.toDateOrNull
import dev.akkraizen.berill.api.ui.today
import dev.akkraizen.berill.plugins.workouts.WorkoutsPlugin
import dev.akkraizen.berill.plugins.workouts.data.Cycle
import dev.akkraizen.berill.plugins.workouts.data.PlannedExercise
import dev.akkraizen.berill.plugins.workouts.data.WorkoutDay
import dev.akkraizen.berill.plugins.workouts.data.currentWeek
import dev.akkraizen.berill.plugins.workouts.data.cycles
import dev.akkraizen.berill.plugins.workouts.data.daysForWeek
import dev.akkraizen.berill.plugins.workouts.data.formatKg
import dev.akkraizen.berill.plugins.workouts.data.logFromPlan
import dev.akkraizen.berill.plugins.workouts.data.planned
import dev.akkraizen.berill.plugins.workouts.data.startWorkout
import dev.akkraizen.berill.plugins.workouts.i18n.WorkoutsText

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
    if (sorted.isEmpty()) item { SectionCard { EmptyHint(WorkoutsText.noCycles()) } }
    items(sorted, key = { it.id }) { item -> CycleCard(ctx, item) }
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
            createdAt = nowMillis()
          )
        )
        creating = false
        ctx.nav.open(WorkoutsPlugin.CYCLE_ROUTE + id)
      }
    )
}

@Composable
private fun CycleCard(ctx: PluginContext, item: Item<Cycle>) {
  val c = item.value
  val prefs = rememberWorkoutPrefs(ctx)
  val now = c.weekNow()
  val total = c.weeks.coerceAtLeast(1)
  var shown by rememberSaveable(item.id) { mutableIntStateOf(now ?: 1) }
  val week = shown.coerceIn(1, total)
  val open = { ctx.nav.open(WorkoutsPlugin.CYCLE_ROUTE + item.id) }
  SectionCard(
    c.title.ifBlank { WorkoutsText.pageCycle() },
    Icons.Outlined.CalendarMonth,
    trailing = { TextButton(onClick = open) { Text(WorkoutsText.edit()) } },
    collapseKey = "workouts/cycle/${item.id}"
  ) {
    Text(
      listOfNotNull(
        WorkoutsText.weeks(c.weeks),
        now?.let { WorkoutsText.week(it)() + " — " + WorkoutsText.currentWeek() }
      )
        .joinToString(" · "),
      color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    if (total > 1) WeeksOverview(c, week, now) { shown = it }

    WeekSwitcher(c, week, now, onPrevious = { shown = week - 1 }, onNext = { shown = week + 1 })
    if (now != null && week != now)
      TextButton(onClick = { shown = now }) { Text(WorkoutsText.toCurrentWeek()) }

    val days = c.daysForWeek(week)
    if (days.isEmpty()) EmptyHint(WorkoutsText.programSummaryEmpty())
    days.forEachIndexed { d, day ->
      val planned = day.exercises.indices.map { e -> c.planned(week, d, e, prefs.maxes, prefs.rounding) }
      DayStartRow(day.title, planned.map { plannedSummary(it) }, collapseKey = "workouts/cycle/${item.id}/$week/$d") {
        startWorkout(
          ctx,
          WorkoutsText.fromCycle(c.title, week, day.title)(),
          "cycle:${item.id}:$week:$d",
          logFromPlan(planned)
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
private fun WeeksOverview(c: Cycle, shown: Int, now: Int?, onSelect: (Int) -> Unit) {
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
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        Text(
          if (span.from == span.to) WorkoutsText.week(span.from)() else WorkoutsText.weekRange(span.from, span.to)(),
          style = MaterialTheme.typography.bodyMedium,
          color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
          modifier = Modifier.width(112.dp)
        )
        Text(
          weekPlanTitle(span.plan),
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
          color = if (selected) colors.onSecondaryContainer else colors.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f)
        )
        if (now != null && now in span.from..span.to)
          Text(WorkoutsText.currentWeek(), style = MaterialTheme.typography.labelMedium, color = colors.primary)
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
        WorkoutsText.deloadWeek().takeIf { c.isDeload(week) }
      )
      Text(
        WorkoutsText.week(week)() + if (marks.isEmpty()) "" else " · " + marks.joinToString(", "),
        style = MaterialTheme.typography.titleSmall,
        textAlign = TextAlign.Center
      )
      Text(
        listOfNotNull(
          weekPlanTitle(c.weekPrograms[week]),
          start?.let { "${it.dayMonthShort()} — ${it.plusDays(6).dayMonthShort()}" }
        ).joinToString(" · "),
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
      )
    }
    IconButton(onClick = onNext, enabled = week < c.weeks) {
      Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, WorkoutsText.weekNext())
    }
  }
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
      (p.durationSeconds?.let { WorkoutsText.timingSummary(p.sets, it, p.durationPerSet) } ?: WorkoutsText.setsReps(p.sets, p.reps)()),
    weight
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
        BerillTextField(name, { name = it }, label = { Text(WorkoutsText.name(), maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true)
        BerillTextField(
          weeks,
          { weeks = it.filter(Char::isDigit).take(2) },
          label = { Text(WorkoutsText.weeksCount(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          singleLine = true,
          isError = weeksValue == null
        )
      }
    },
    confirmButton = {
      TextButton(enabled = name.isNotBlank() && weeksValue != null, onClick = confirm) {
        Text(WorkoutsText.create())
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(WorkoutsText.cancel()) } }
  )
}
