package dev.akkraizen.berill.plugins.workouts.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.Item
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.ui.BerillIcons
import dev.akkraizen.berill.api.ui.animation.BerillMotion
import dev.akkraizen.berill.api.ui.cards.SectionCard
import dev.akkraizen.berill.api.ui.dayMonthShort
import dev.akkraizen.berill.api.ui.daysFromToday
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.feedback.EmptyHint
import dev.akkraizen.berill.api.ui.feedback.EmptyState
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
import dev.akkraizen.berill.plugins.workouts.data.WeekSpan
import dev.akkraizen.berill.plugins.workouts.data.WeekState
import dev.akkraizen.berill.plugins.workouts.data.WorkoutDay
import dev.akkraizen.berill.plugins.workouts.data.WorkoutLog
import dev.akkraizen.berill.plugins.workouts.data.currentWeek
import dev.akkraizen.berill.plugins.workouts.data.cycleSource
import dev.akkraizen.berill.plugins.workouts.data.cycles
import dev.akkraizen.berill.plugins.workouts.data.daysForWeek
import dev.akkraizen.berill.plugins.workouts.data.formatKg
import dev.akkraizen.berill.plugins.workouts.data.logFromPlan
import dev.akkraizen.berill.plugins.workouts.data.logs
import dev.akkraizen.berill.plugins.workouts.data.namedSpans
import dev.akkraizen.berill.plugins.workouts.data.planned
import dev.akkraizen.berill.plugins.workouts.data.programKey
import dev.akkraizen.berill.plugins.workouts.data.progress
import dev.akkraizen.berill.plugins.workouts.data.startWorkout
import dev.akkraizen.berill.plugins.workouts.data.weekSpans
import dev.akkraizen.berill.plugins.workouts.i18n.WorkoutsText

internal fun Cycle.weekNow(): Int? = currentWeek(start.toDateOrNull()?.let { -it.daysFromToday() })

@Composable
internal fun CycleList(ctx: PluginContext) {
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
      item {
        SectionCard {
          EmptyState(Icons.Outlined.CalendarMonth, WorkoutsText.noCycles(), actionLabel = WorkoutsText.newCycle()) {
            creating =
              true
          }
        }
      }
    items(sorted, key = { it.id }) { item -> Box(Modifier.animateItem()) { CycleCard(ctx, item, history) } }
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
        WorkoutsText.cycleDone(progress.sumOf { it.doneDays }, plannedDays)().takeIf { plannedDays > 0 },
      )
        .joinToString(" · "),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    if (total > 1)
      WeekStrip(c, progress, week, now) { shown = it }

    WeekSwitcher(c, week, now, onPrevious = { shown = week - 1 }, onNext = { shown = week + 1 })

    // The week's days slide in from the side it lies on, as when paging between tabs.
    AnimatedContent(
      targetState = week,
      transitionSpec = { BerillMotion.slide(forward = targetState > initialState) },
      label = "cycle-week",
    ) { shownWeek ->
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val weekProgress = progress[shownWeek - 1]
        if (weekProgress.days.isNotEmpty())
          WeekPlanFact(weekProgress)

        val days = c.daysForWeek(shownWeek)
        if (days.isEmpty())
          EmptyHint(WorkoutsText.programSummaryEmpty())
        val plans = days.mapIndexed { d, day ->
          day.exercises.indices.map { e -> c.planned(shownWeek, d, e, prefs.maxes, prefs.rounding) }
        }
        MissingMaxesBanner(
          ctx,
          plans.flatten().filter {
            it.missingMax
          }.map { it.name.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() },
        )
        SharedExerciseColumns(plans.flatten().map { plannedSummary(it) }) {
          days.forEachIndexed { d, day ->
            val planned = plans[d]
            val fact = weekProgress.days.getOrNull(d)
            val logId = fact?.logId
            DayStartRow(
              day.title,
              planned.map { plannedSummary(it) },
              collapseKey = "workouts/cycle/${item.id}/$shownWeek/$d",
              quiet = true,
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
                  WorkoutsText.fromCycle(c.title, shownWeek, day.title)(),
                  cycleSource(item.id, shownWeek, d),
                  logFromPlan(planned),
                )
            }
          }
        }
      }
    }
  }
}

private fun Cycle.isDeload(week: Int) = deloadLast && weeks > 1 && week == weeks

private fun weekPlanTitle(plan: ProgramWeek?): String =
  plan?.title?.ifBlank { WorkoutsText.pageProgram() } ?: WorkoutsText.template()

private val WEEK_CELL_MIN = 32.dp
private val WEEK_CELL_GAP = 4.dp

/** Narrower than this a program name is cut to a few letters, which reads as noise: the legend names it then. */
private val PROGRAM_BAND_MIN = 88.dp

/**
 * Weeks missed before the first one with any workout: the cycle was set to start before training with it did.
 * Nothing can be done about them, so they are drawn quietly rather than as missed.
 */
private fun untrackedWeeks(progress: List<WeekProgress>): Set<Int> {
  val first = progress.indexOfFirst { it.state == WeekState.DONE || it.state == WeekState.PARTIAL }
  val before = if (first < 0) progress else progress.take(first)
  return before.filter { it.state == WeekState.MISSED }.map { it.week }.toSet()
}

/**
 * Every week of the cycle as one cell, filled by how it went, under bands showing the program each run of weeks
 * follows. A program whose bands are all too narrow for its name is named in the legend instead. Tapping a cell
 * shows that week; a dot marks the current one.
 * When the cells would get narrower than a tap target the strip scrolls sideways and keeps the shown week in view.
 */
@Composable
private fun WeekStrip(c: Cycle, progress: List<WeekProgress>, shown: Int, now: Int?, onSelect: (Int) -> Unit) {
  val total = progress.size
  val spans = remember(c) { c.weekSpans() }
  val banded = spans.size > 1 || spans.first().plan != null
  val programs = spans.mapNotNull { it.programKey }.distinct()
  fun tone(span: WeekSpan) = span.programKey?.let { programs.indexOf(it) }
  val untracked = remember(progress) { untrackedWeeks(progress) }
  val scroll = rememberScrollState()
  val density = LocalDensity.current
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    // Whole pixels: fractional widths round differently for a cell and for a band over several, and drift apart.
    val viewport = constraints.maxWidth
    val gap = with(density) { WEEK_CELL_GAP.roundToPx() }
    val minCell = with(density) { WEEK_CELL_MIN.roundToPx() }
    val free = viewport - gap * (total - 1)
    val cell = maxOf(free / total, minCell)
    // Pixels left over from the division go to the first cells, one each, so the strip fills the card.
    val wider = (free - cell * total).coerceAtLeast(0)
    fun start(week: Int) = (cell + gap) * (week - 1) + minOf(week - 1, wider)
    fun width(from: Int, to: Int) = with(density) { (start(to + 1) - gap - start(from)).toDp() }
    val spacing = with(density) { gap.toDp() }
    val named = spans.namedSpans { width(it.from, it.to) >= PROGRAM_BAND_MIN }
    val namedKeys = named.map { it.programKey }.toSet()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      LaunchedEffect(shown, cell, viewport) {
        val centered = start(shown) - (viewport - cell) / 2
        scroll.animateScrollTo(centered.coerceAtLeast(0))
      }
      Column(Modifier.horizontalScroll(scroll), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (banded)
          Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
            spans.forEach { span ->
              val weeks = if (span.from == span.to)
                WorkoutsText.week(span.from)()
              else
                WorkoutsText.weekRange(span.from, span.to)()
              ProgramBand(
                weekPlanTitle(span.plan),
                weeks,
                tone = tone(span),
                labelled = span in named,
                modifier = Modifier.width(width(span.from, span.to)),
              )
            }
          }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
          progress.forEach { p ->
            WeekCell(
              p,
              selected = p.week == shown,
              current = p.week == now,
              untracked = p.week in untracked,
              Modifier.width(width(p.week, p.week)),
            ) { onSelect(p.week) }
          }
        }
      }
      if (banded)
        ProgramLegend(spans.filter { it.programKey !in namedKeys }, ::tone)
      WeekLegend(
        progress.filter { it.week !in untracked }.map { it.state }.toSet(),
        untracked = untracked.isNotEmpty(),
        current = now != null,
      )
    }
  }
}

/** Names the programs whose bands have no room for it, with their weeks: tones repeat after a few programs. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProgramLegend(spans: List<WeekSpan>, tone: (WeekSpan) -> Int?) {
  if (spans.isEmpty())
    return
  FlowRow(
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    spans.groupBy { it.programKey }.values.forEach { runs ->
      val weeks = runs.joinToString(", ") { if (it.from == it.to) "${it.from}" else "${it.from}–${it.to}" }
      LegendEntry("${weekPlanTitle(runs.first().plan)} ($weeks)") {
        Box(
          Modifier.size(10.dp).clip(MaterialTheme.shapes.extraSmall).background(programTone(tone(runs.first())).first),
        )
      }
    }
  }
}

/** Background and text colour of a program; the cycle's own template has no tone and stays neutral. */
@Composable
private fun programTone(tone: Int?): Pair<Color, Color> {
  val colors = MaterialTheme.colorScheme
  return when (tone?.rem(3)) {
    null -> colors.surfaceContainerHighest to colors.onSurfaceVariant
    0 -> colors.secondaryContainer to colors.onSecondaryContainer
    1 -> colors.tertiaryContainer to colors.onTertiaryContainer
    else -> colors.primaryContainer to colors.onPrimaryContainer
  }
}

/**
 * A program over the weeks it runs. Each program keeps one tone wherever it recurs and the cycle's template is
 * neutral, so a repeated band needs no name of its own: only one band of a program is labelled, and none when they
 * are all too narrow.
 */
@Composable
private fun ProgramBand(title: String, weeks: String, tone: Int?, labelled: Boolean, modifier: Modifier) {
  val (background, content) = programTone(tone)
  Text(
    if (labelled) title else "",
    modifier
      .clip(MaterialTheme.shapes.extraSmall)
      .background(background)
      .semantics { contentDescription = "$weeks: $title" }
      .padding(horizontal = 6.dp, vertical = 2.dp),
    style = MaterialTheme.typography.labelSmall,
    color = content,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
  )
}

/** How much of a partly done week is filled, so one workout of three reads differently from two. */
private fun WeekProgress.filled(): Float =
  if (days.isEmpty()) 0f else (doneDays.toFloat() / days.size).coerceAtLeast(0.2f)

@Composable
private fun WeekCell(
  p: WeekProgress,
  selected: Boolean,
  current: Boolean,
  untracked: Boolean,
  modifier: Modifier,
  onClick: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val shape = MaterialTheme.shapes.small
  val state = p.state
  val base = when {
    untracked -> Color.Transparent
    state == WeekState.DONE -> colors.primary
    state == WeekState.MISSED -> colors.errorContainer
    state == WeekState.EMPTY -> Color.Transparent
    else -> colors.surfaceContainerHighest
  }
  val content = when {
    untracked -> colors.onSurfaceVariant.copy(alpha = 0.6f)
    state == WeekState.DONE -> colors.onPrimary
    state == WeekState.MISSED -> colors.onErrorContainer
    else -> colors.onSurface
  }
  val label = if (untracked) WorkoutsText.weekStateUntracked() else weekStateLabel(state)
  Column(
    modifier,
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(3.dp),
  ) {
    Box(
      Modifier
        .fillMaxWidth()
        .height(36.dp)
        .clip(shape)
        .background(base)
        .then(
          when {
            selected -> Modifier.border(2.dp, colors.onSurface, shape)
            untracked || state == WeekState.EMPTY -> Modifier.border(1.dp, colors.outlineVariant, shape)
            else -> Modifier
          },
        )
        .semantics(mergeDescendants = true) {
          contentDescription = WorkoutsText.weekCell(p.week, label)()
          this.selected = selected
        }
        .interactive(onClick = onClick),
      contentAlignment = Alignment.Center,
    ) {
      if (state == WeekState.PARTIAL && !untracked)
        Box(
          Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .fillMaxHeight(p.filled())
            .background(colors.primary.copy(alpha = 0.45f)),
        )
      Text(
        p.week.toString(),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        color = content,
      )
    }
    Box(Modifier.size(5.dp).clip(CircleShape).background(if (current) colors.primary else Color.Transparent))
  }
}

private fun weekStateLabel(state: WeekState): String = when (state) {
  WeekState.DONE -> WorkoutsText.weekStateDone()
  WeekState.PARTIAL -> WorkoutsText.weekStatePartial()
  WeekState.MISSED -> WorkoutsText.weekStateMissed()
  WeekState.UPCOMING, WeekState.EMPTY -> WorkoutsText.weekStateUpcoming()
}

/**
 * Names the fills that appear in the strip and the dot under the current week, so nothing needs guessing, and says
 * what a tap on a week does.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeekLegend(states: Set<WeekState>, untracked: Boolean, current: Boolean) {
  val colors = MaterialTheme.colorScheme
  val fills = listOf(
    WeekState.DONE to colors.primary,
    WeekState.PARTIAL to colors.primary.copy(alpha = 0.45f),
    WeekState.MISSED to colors.errorContainer,
  ).filter { it.first in states }
  FlowRow(
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
    itemVerticalAlignment = Alignment.CenterVertically,
  ) {
    fills.forEach { (state, color) ->
      LegendEntry(weekStateLabel(state)) {
        Box(Modifier.size(10.dp).clip(MaterialTheme.shapes.extraSmall).background(color))
      }
    }
    if (untracked)
      LegendEntry(WorkoutsText.weekStateUntracked()) {
        Box(
          Modifier
            .size(10.dp)
            .border(1.dp, colors.outlineVariant, MaterialTheme.shapes.extraSmall),
        )
      }
    if (current)
      LegendEntry(WorkoutsText.weekLegendCurrent()) {
        Box(Modifier.size(5.dp).clip(CircleShape).background(colors.primary))
      }
    Text(WorkoutsText.weekStripHint(), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
  }
}

@Composable
private fun LegendEntry(label: String, mark: @Composable () -> Unit) {
  Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
    mark()
    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

/** What the journal holds for the shown week against what the plan asked for. */
@Composable
internal fun WeekPlanFact(p: WeekProgress) {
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

private fun plannedSummary(p: PlannedExercise): ExerciseLine {
  val weight = when {
    p.weight != null -> WorkoutsText.kgValue(formatKg(p.weight))()
    p.missingMax -> WorkoutsText.noMax()
    else -> null
  }
  return ExerciseLine(
    p.name.ifBlank { WorkoutsText.exercise() },
    p.durationSeconds?.let { WorkoutsText.timingSummary(p.sets, it, p.durationPerSet) }
      ?: WorkoutsText.setsReps(p.sets, p.reps)(),
    weight,
  )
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
