package dev.akkraizen.berill.plugins.workouts.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.EventNote
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Timelapse
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.Item
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.ui.animation.AnimatedRoute
import dev.akkraizen.berill.api.ui.animation.BerillMotion
import dev.akkraizen.berill.api.ui.cards.SectionCard
import dev.akkraizen.berill.api.ui.cards.Stat
import dev.akkraizen.berill.api.ui.cards.StatTiles
import dev.akkraizen.berill.api.ui.dayMonth
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.feedback.EmptyHint
import dev.akkraizen.berill.api.ui.interaction.interactive
import dev.akkraizen.berill.api.ui.layout.PluginList
import dev.akkraizen.berill.api.ui.mondayOfWeek
import dev.akkraizen.berill.api.ui.toDateOrNull
import dev.akkraizen.berill.api.ui.today
import dev.akkraizen.berill.plugins.workouts.WorkoutsPlugin
import dev.akkraizen.berill.plugins.workouts.data.Cycle
import dev.akkraizen.berill.plugins.workouts.data.DayStatus
import dev.akkraizen.berill.plugins.workouts.data.WorkoutLog
import dev.akkraizen.berill.plugins.workouts.data.cycles
import dev.akkraizen.berill.plugins.workouts.data.daysForWeek
import dev.akkraizen.berill.plugins.workouts.data.doneSets
import dev.akkraizen.berill.plugins.workouts.data.formatKg
import dev.akkraizen.berill.plugins.workouts.data.logs
import dev.akkraizen.berill.plugins.workouts.data.nextDay
import dev.akkraizen.berill.plugins.workouts.data.programs
import dev.akkraizen.berill.plugins.workouts.data.startWorkout
import dev.akkraizen.berill.plugins.workouts.data.tonnage
import dev.akkraizen.berill.plugins.workouts.data.totalSets
import dev.akkraizen.berill.plugins.workouts.data.weekProgress
import dev.akkraizen.berill.plugins.workouts.i18n.WorkoutsText
import dev.akkraizen.berill.plugins.workouts.widgets.NextWorkout
import dev.akkraizen.berill.plugins.workouts.widgets.activeCycle
import dev.akkraizen.berill.plugins.workouts.widgets.cycleWorkout
import dev.akkraizen.berill.plugins.workouts.widgets.nextCycleWorkout
import dev.akkraizen.berill.plugins.workouts.widgets.nextProgramWorkout
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

/**
 * The first page of the plugin, so links and search results that name only a route land here:
 * those routes open the same screens their own pages would.
 */
@Composable
internal fun TodayPage(ctx: PluginContext) {
  val route by ctx.nav.route.collectAsState()
  AnimatedRoute(route) { r ->
    when {
      r == null -> TodayOverview(ctx)
      r.startsWith(WorkoutsPlugin.LOG_ROUTE) -> WorkoutScreen(ctx, r.removePrefix(WorkoutsPlugin.LOG_ROUTE))
      r.startsWith(WorkoutsPlugin.PROGRAM_ROUTE) -> ProgramEditor(ctx, r.removePrefix(WorkoutsPlugin.PROGRAM_ROUTE))
      r.startsWith(WorkoutsPlugin.CYCLE_ROUTE) -> CycleEditor(ctx, r.removePrefix(WorkoutsPlugin.CYCLE_ROUTE))
      r.startsWith(WorkoutsPlugin.EXERCISE_ROUTE) -> ExerciseScreen(ctx, r.removePrefix(WorkoutsPlugin.EXERCISE_ROUTE))
      else -> TodayOverview(ctx)
    }
  }
}

@Composable
private fun TodayOverview(ctx: PluginContext) {
  val journal = remember(ctx) { logs(ctx) }
  val history by remember(journal) { journal.observe() }.collectAsState(emptyList())
  val cycleData = remember(ctx) { cycles(ctx) }
  val allCycles by remember(cycleData) { cycleData.observe() }.collectAsState(emptyList())
  val programData = remember(ctx) { programs(ctx) }
  val allPrograms by remember(programData) { programData.observe() }.collectAsState(emptyList())
  val prefs = rememberWorkoutPrefs(ctx)
  val date = today()
  val todayLogs = history.filter { it.value.date == date.toString() }.sortedBy { it.value.createdAt }
  val active = allCycles.activeCycle()
  // With a weekly program running, its week is the plan: once it is done, nothing else is pushed.
  val next = remember(active, allPrograms, history, prefs) {
    if (active != null)
      nextCycleWorkout(active, history, prefs.maxes, prefs.rounding)
    else
      nextProgramWorkout(allPrograms, history, prefs.maxes, prefs.rounding)
  }

  val suggestions = rememberMaxSuggestions(ctx, history.map { it.value }, prefs.maxes)

  PluginList {
    item(key = "today") { TodayCard(ctx, todayLogs, next, hasCycle = active != null) }
    if (suggestions.isNotEmpty())
      item(key = "maxes") {
        SectionCard(
          WorkoutsText.maxUpdates(),
          Icons.AutoMirrored.Outlined.TrendingUp,
          modifier = Modifier.animateItem(),
        ) {
          MaxSuggestionsList(ctx, suggestions)
        }
      }
    if (active != null)
      item(key = "week") { CycleWeekCard(ctx, active, history, prefs, highlightNext = todayLogs.isEmpty()) }
    if (history.isNotEmpty())
      item(key = "recent") { RecentCard(history, date) }
  }
}

@Composable
private fun TodayCard(ctx: PluginContext, todayLogs: List<Item<WorkoutLog>>, next: NextWorkout?, hasCycle: Boolean) {
  val colors = MaterialTheme.colorScheme
  val current = todayLogs.lastOrNull { !it.value.finished }
  val finished = todayLogs.lastOrNull { it.value.finished }
  SectionCard(
    WorkoutsText.pageToday(),
    Icons.Outlined.Today,
    trailing = {
      TextButton(onClick = { startWorkout(ctx, WorkoutsText.workoutTitle(), null, emptyList()) }) {
        Text(WorkoutsText.emptyWorkout())
      }
    },
  ) {
    val state = when {
      current != null -> TodayState.IN_PROGRESS
      finished != null -> TodayState.DONE
      next != null -> TodayState.PLAN
      hasCycle -> TodayState.WEEK_DONE
      else -> TodayState.NOTHING
    }
    // Keyed by the state alone: ticking off a set changes the numbers in place, only a change
    // such as starting or finishing the workout fades one view into the next.
    AnimatedContent(targetState = state, transitionSpec = { BerillMotion.fadeThrough() }, label = "today") { shown ->
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (shown) {
          TodayState.IN_PROGRESS -> current?.let { log ->
            LogSummary(log.value, WorkoutsText.todayInProgress(), colors.tertiary, WorkoutsText.resume(), main = true) {
              openLog(ctx, log.id)
            }
          }

          TodayState.DONE -> finished?.let { log ->
            LogSummary(log.value, WorkoutsText.todayDone(), colors.primary, WorkoutsText.open(), main = false) {
              openLog(ctx, log.id)
            }
          }

          TodayState.PLAN -> next?.let { plan ->
            DayStartRow(
              plan.title,
              plan.lines,
              status = plan.subtitle?.let { subtitle ->
                {
                  Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
              },
            ) {
              startWorkout(ctx, plan.logTitle, plan.source, plan.exercises)
            }
          }

          TodayState.WEEK_DONE -> EmptyHint(WorkoutsText.weekAllDone())

          TodayState.NOTHING -> EmptyHint(WorkoutsText.nothingPlanned())
        }
        if (!hasCycle && (shown == TodayState.PLAN || shown == TodayState.NOTHING))
          Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
              WorkoutsText.cycleHint(),
              modifier = Modifier.weight(1f),
              style = MaterialTheme.typography.bodySmall,
              color = colors.onSurfaceVariant,
            )
            TextButton(onClick = { openProgramsTab(ctx, ProgramsTab.CYCLE) }) {
              Text(WorkoutsText.openCycles())
            }
          }
      }
    }
  }
}

private enum class TodayState { IN_PROGRESS, DONE, PLAN, WEEK_DONE, NOTHING }

/** Today's workout as the journal has it: how far it got, and a way back into it. */
@Composable
private fun LogSummary(log: WorkoutLog, label: String, tone: Color, action: String, main: Boolean, onOpen: () -> Unit) {
  val total = log.totalSets()
  val done = log.doneSets()
  val tonnage = log.tonnage()
  Row(
    Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(label, style = MaterialTheme.typography.labelLarge, color = tone)
      Text(log.title.ifBlank { WorkoutsText.workoutTitle() }, style = MaterialTheme.typography.titleSmall)
      val facts = listOfNotNull(
        WorkoutsText.weekSets(done, total)().takeIf { total > 0 },
        WorkoutsText.kgValue(formatKg(tonnage))().takeIf { tonnage > 0 },
      ).joinToString(" · ")
      if (facts.isNotEmpty())
        Text(
          facts.replaceFirstChar { it.uppercase() },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (main)
      FilledTonalButton(onClick = onOpen) {
        Ic(Icons.Outlined.PlayArrow, size = 18.dp)
        Spacer(Modifier.width(6.dp))
        Text(action)
      }
    else
      OutlinedButton(onClick = onOpen) { Text(action) }
  }
  if (total > 0)
    LinearProgressIndicator(
      progress = { done.toFloat() / total },
      modifier = Modifier.fillMaxWidth(),
    )
}

/** The running week of the weekly program: every day at a glance, any of them one tap away. */
@Composable
private fun CycleWeekCard(
  ctx: PluginContext,
  cycle: Item<Cycle>,
  history: List<Item<WorkoutLog>>,
  prefs: WorkoutPrefs,
  highlightNext: Boolean,
) {
  val c = cycle.value
  val week = c.weekNow() ?: return
  val progress = remember(c, history, prefs) {
    c.weekProgress(cycle.id, week, history, prefs.maxes, prefs.rounding, today())
  }
  // While a workout is under way today, the next day is not the one to start.
  val next = progress.nextDay().takeIf { highlightNext }
  val days = c.daysForWeek(week)
  SectionCard(
    WorkoutsText.cycleWeekNow(),
    Icons.Outlined.CalendarMonth,
    trailing = {
      TextButton(onClick = { openProgramsTab(ctx, ProgramsTab.CYCLE) }) {
        Text(WorkoutsText.open())
      }
    },
  ) {
    Text(
      listOf(c.title.ifBlank { WorkoutsText.pageCycle() }, WorkoutsText.weekOf(week, c.weeks)()).joinToString(" · "),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (progress.days.isEmpty())
      EmptyHint(WorkoutsText.programSummaryEmpty())
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      progress.days.forEach { d ->
        val title = days.getOrNull(d.day)?.title?.ifBlank { null } ?: WorkoutsText.dayTitle(d.day + 1)()
        DayRow(title, d.status, isNext = d.day == next) {
          val logId = d.logId
          if (logId != null) {
            openLog(ctx, logId)
          } else {
            val w = cycleWorkout(cycle, week, d.day, prefs.maxes, prefs.rounding)
            startWorkout(ctx, w.logTitle, w.source, w.exercises)
          }
        }
      }
    }
    if (progress.days.isNotEmpty())
      WeekPlanFact(progress)
  }
}

/**
 * One day of the week as a row of an aligned list: status, the weekday kept apart from the workout when the
 * title names both ("Monday · Lower / strength"), and on the right what a tap does or how the day went.
 */
@Composable
private fun DayRow(title: String, status: DayStatus, isNext: Boolean, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val shape = MaterialTheme.shapes.small
  val (icon, tint) = when (status) {
    DayStatus.DONE -> Icons.Outlined.CheckCircle to colors.primary

    DayStatus.STARTED -> Icons.Outlined.Timelapse to colors.tertiary

    DayStatus.MISSED -> Icons.Outlined.Cancel to colors.error

    DayStatus.PLANNED ->
      if (isNext) Icons.Outlined.PlayArrow to colors.onPrimaryContainer else Icons.Outlined.RadioButtonUnchecked to
        colors.outline
  }
  val state = when (status) {
    DayStatus.DONE -> WorkoutsText.dayDone()
    DayStatus.STARTED -> WorkoutsText.dayStarted()
    DayStatus.MISSED -> WorkoutsText.dayMissed()
    DayStatus.PLANNED -> null
  }
  val lead = title.substringBefore(DAY_TITLE_SEPARATOR, "").trim()
  val name = if (lead.isEmpty()) title else title.substringAfter(DAY_TITLE_SEPARATOR).trim()
  val content = if (isNext) colors.onPrimaryContainer else colors.onSurface
  Row(
    Modifier
      .fillMaxWidth()
      .clip(shape)
      .background(if (isNext) colors.primaryContainer else Color.Transparent)
      .interactive(shape = shape, onClick = onClick)
      .padding(horizontal = 10.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Icon(icon, contentDescription = state, tint = tint, modifier = Modifier.size(18.dp))
    if (lead.isNotEmpty())
      Text(
        lead,
        Modifier.width(DAY_LEAD_WIDTH),
        style = MaterialTheme.typography.bodyMedium,
        color = if (isNext) content else colors.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    Text(
      name,
      Modifier.weight(1f),
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = if (isNext) FontWeight.SemiBold else FontWeight.Normal,
      color = content,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    when {
      isNext ->
        Text(WorkoutsText.start(), style = MaterialTheme.typography.labelLarge, color = content)

      state != null ->
        Text(state, style = MaterialTheme.typography.labelMedium, color = tint)
    }
  }
}

/** How a day title names its weekday before the workout, as programs written for a calendar week do. */
private const val DAY_TITLE_SEPARATOR = " · "

/** Wide enough for the longest weekday name, so the workouts line up in one column. */
private val DAY_LEAD_WIDTH = 104.dp

/** How long ago the last workout was and how many this calendar week: the rhythm, not the details. */
@Composable
private fun RecentCard(history: List<Item<WorkoutLog>>, date: LocalDate) {
  val monday = date.mondayOfWeek()
  val dated = history.mapNotNull { item ->
    item.value.date.toDateOrNull()?.takeIf { it <= date }?.let { it to item.value }
  }
  val thisWeek = dated.count { it.first >= monday }
  val last = dated.maxWithOrNull(compareBy<Pair<LocalDate, WorkoutLog>> { it.first }.thenBy { it.second.createdAt })
  val ago = last?.first?.daysUntil(date)?.let { n ->
    when (n) {
      0 -> WorkoutsText.agoToday()
      1 -> WorkoutsText.agoYesterday()
      in 2..RELATIVE_DAYS -> WorkoutsText.daysAgo(n)
      else -> last.first.dayMonth()
    }
  } ?: "—"
  SectionCard {
    StatTiles(
      listOf(
        Stat(WorkoutsText.lastWorkout(), ago, sub = last?.second?.title, icon = Icons.Outlined.EventNote),
        Stat(WorkoutsText.thisWeek(), "$thisWeek", icon = Icons.Outlined.DateRange),
      ),
      minTileWidth = 140.dp,
    )
  }
}

private fun openLog(ctx: PluginContext, id: String) =
  ctx.nav.openPlugin(WorkoutsPlugin.id, WorkoutsPlugin.LOG_ROUTE + id, WorkoutsPlugin.PAGE_JOURNAL)

/** Further back than this, a date says more than a count of days. */
private const val RELATIVE_DAYS = 13
