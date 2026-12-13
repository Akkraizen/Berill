package dev.akkraizen.berill.plugins.planner.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.ViewDay
import androidx.compose.material.icons.outlined.ViewWeek
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.Deadline
import dev.akkraizen.berill.api.Item
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.ui.BerillIcons
import dev.akkraizen.berill.api.ui.DAYS_SHORT
import dev.akkraizen.berill.api.ui.animation.BerillMotion
import dev.akkraizen.berill.api.ui.cards.SectionCard
import dev.akkraizen.berill.api.ui.dayMonthShort
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.interaction.SwipeDirection
import dev.akkraizen.berill.api.ui.interaction.interactive
import dev.akkraizen.berill.api.ui.interaction.swipeArea
import dev.akkraizen.berill.api.ui.isoWeek
import dev.akkraizen.berill.api.ui.isoWeekId
import dev.akkraizen.berill.api.ui.layout.BoundedList
import dev.akkraizen.berill.api.ui.layout.PluginList
import dev.akkraizen.berill.api.ui.layout.TAB_STATISTICS
import dev.akkraizen.berill.api.ui.layout.TabbedPluginList
import dev.akkraizen.berill.api.ui.layout.TwoPane
import dev.akkraizen.berill.api.ui.mondayOfWeek
import dev.akkraizen.berill.api.ui.plusDays
import dev.akkraizen.berill.api.ui.selection.ChoiceButtons
import dev.akkraizen.berill.api.ui.selection.ChoiceChips
import dev.akkraizen.berill.api.ui.today
import dev.akkraizen.berill.api.ui.weekdayIndex
import dev.akkraizen.berill.plugins.planner.data.PlannerData
import dev.akkraizen.berill.plugins.planner.data.PlannerTask
import dev.akkraizen.berill.plugins.planner.data.parse
import dev.akkraizen.berill.plugins.planner.data.plannerDayTotals
import dev.akkraizen.berill.plugins.planner.data.taskOrder
import dev.akkraizen.berill.plugins.planner.i18n.PlannerText
import kotlinx.datetime.LocalDate

@Composable
internal fun PlannerScreen(ctx: PluginContext) {
  val data = remember(ctx) { PlannerData(ctx) }
  val all by remember(data) { data.tasks.observe() }.collectAsState(emptyList())
  val deadlines by remember(data) { data.deadlines() }.collectAsState(emptyList())
  val now = today()
  var weekOffset by rememberSaveable { mutableStateOf(0) }
  var weekView by rememberSaveable { mutableStateOf(false) }
  var selectedIndex by rememberSaveable { mutableStateOf(now.weekdayIndex) }

  val monday = now.mondayOfWeek().plusDays(weekOffset * 7)
  val days = (0..6).map { monday.plusDays(it) }
  val weekId = monday.isoWeekId()
  val isCurrentWeek = weekOffset == 0
  val selected = days[selectedIndex.coerceIn(0, 6)]
  val byDate = all.filter { it.value.date != null }.groupBy { it.value.date!! }
  val goals = all.filter { it.value.week == weekId }.sortedWith(taskOrder)
  val tails =
    days
      .filter { it < now }
      .flatMap { d -> byDate[d.toString()].orEmpty().filter { !it.value.done }.map { d to it } }

  val stepDay: (SwipeDirection) -> Unit = { direction ->
    val next = selectedIndex.coerceIn(0, 6) + if (direction == SwipeDirection.NEXT) 1 else -1
    when {
      next > 6 -> {
        weekOffset++
        selectedIndex = 0
      }

      next < 0 -> {
        weekOffset--
        selectedIndex = 6
      }

      else -> selectedIndex = next
    }
  }
  val stepWeek: (SwipeDirection) -> Unit = { direction ->
    weekOffset += if (direction == SwipeDirection.NEXT) 1 else -1
  }

  TabbedPluginList { tab ->
    if (tab == TAB_STATISTICS) {
      item { PlannerStatistics(all.map { it.value }, days) }
      return@TabbedPluginList
    }
    item {
      WeekHeader(
        days = days,
        isCurrentWeek = isCurrentWeek,
        weekView = weekView,
        onWeekViewChange = { weekView = it },
        onShiftWeek = { weekOffset += it },
        onBackToToday = {
          weekOffset = 0
          selectedIndex = now.weekdayIndex
        },
        onSwipe = stepWeek,
      )
    }
    if (!weekView) {
      item { DaySelector(days, all, selectedIndex, { selectedIndex = it }, stepDay) }
      item {
        TwoPane(
          left = {
            AnimatedContent(
              targetState = selected,
              modifier = Modifier.swipeArea(feedback = false, onSwipe = stepDay),
              transitionSpec = { BerillMotion.slide(forward = targetState > initialState) },
              label = "day",
            ) { day ->
              DayCard(data, day, all, deadlines, compact = false)
            }
          },
          right = {
            GoalsCard(data, weekId, goals)
            if (tails.isNotEmpty())
              OverdueTasksCard(data, tails, canReschedule = isCurrentWeek)
            WeekSummary(data, weekId)
          },
        )
      }
    } else {
      item { WeekGrid(data, days, all, deadlines, stepWeek) }
      item { GoalsCard(data, weekId, goals) }
      item { WeekSummary(data, weekId) }
    }
  }
}

@Composable
private fun WeekHeader(
  days: List<LocalDate>,
  isCurrentWeek: Boolean,
  weekView: Boolean,
  onWeekViewChange: (Boolean) -> Unit,
  onShiftWeek: (weeks: Int) -> Unit,
  onBackToToday: () -> Unit,
  onSwipe: (SwipeDirection) -> Unit,
) {
  val monday = days.first()
  FlowRow(
    Modifier.fillMaxWidth().swipeArea(onSwipe = onSwipe),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalArrangement = Arrangement.spacedBy(8.dp),
    itemVerticalAlignment = Alignment.CenterVertically,
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      IconButton(onClick = { onShiftWeek(-1) }) {
        Icon(BerillIcons.Prev, contentDescription = PlannerText.previousWeek())
      }
      Column(Modifier.interactive(bleed = 6.dp, onClick = onBackToToday)) {
        Text(
          if (isCurrentWeek) PlannerText.thisWeek()
          else PlannerText.weekNumber(monday.isoWeek().second)(),
          style = MaterialTheme.typography.titleLarge,
        )
        Text(
          "${monday.dayMonthShort()} – ${days.last().dayMonthShort()}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      IconButton(onClick = { onShiftWeek(1) }) {
        Icon(BerillIcons.Next, contentDescription = PlannerText.nextWeek())
      }
    }
    ChoiceChips(
      listOf(false, true),
      weekView,
      { if (it) PlannerText.week() else PlannerText.day() },
      onWeekViewChange,
      icon = { if (it) Icons.Outlined.ViewWeek else Icons.Outlined.ViewDay },
    )
  }
}

/** One button per weekday, labelled with the number of unfinished tasks. */
@Composable
private fun DaySelector(
  days: List<LocalDate>,
  all: List<Item<PlannerTask>>,
  selectedIndex: Int,
  onSelect: (Int) -> Unit,
  onSwipe: (SwipeDirection) -> Unit,
) {
  val now = today()
  val todayBorder = BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
  val tasks = all.map { it.value }
  ChoiceButtons(
    days.indices.toList(),
    selectedIndex,
    { i ->
      val unfinished = plannerDayTotals(tasks, days[i]).unfinished
      "${DAYS_SHORT[i]} ${days[i].day}" + if (unfinished > 0) " · $unfinished" else ""
    },
    onSelect,
    Modifier.fillMaxWidth().swipeArea(onSwipe = onSwipe),
    border = { i -> if (days[i] == now) todayBorder else null },
  )
}

/** Unfinished tasks from past days of the week; in the current week they can move to today. */
@Composable
private fun OverdueTasksCard(
  data: PlannerData,
  tails: List<Pair<LocalDate, Item<PlannerTask>>>,
  canReschedule: Boolean,
) {
  val now = today()
  fun moveToToday(task: Item<PlannerTask>) = data.edit(task.id) { it.rescheduled(now) }
  val moveAllButton: (@Composable () -> Unit)? =
    if (canReschedule) {
      {
        TextButton(onClick = { tails.forEach { (_, task) -> moveToToday(task) } }) {
          Text(PlannerText.allToToday())
        }
      }
    } else {
      null
    }
  SectionCard(
    PlannerText.notDoneEarlier(),
    Icons.Outlined.HourglassBottom,
    trailing = moveAllButton,
  ) {
    BoundedList {
      tails.forEach { (date, task) ->
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            "${DAYS_SHORT[date.weekdayIndex]}, ${parse(task.value.text).title}",
            modifier = Modifier.weight(1f),
          )
          if (canReschedule) {
            TextButton(onClick = { moveToToday(task) }) {
              Ic(BerillIcons.Forward, size = 16.dp)
              Spacer(Modifier.width(4.dp))
              Text(PlannerText.toToday())
            }
          }
        }
      }
    }
  }
}

private val WEEK_GRID_CELL_MIN_WIDTH = 230.dp

@Composable
private fun WeekGrid(
  data: PlannerData,
  days: List<LocalDate>,
  all: List<Item<PlannerTask>>,
  deadlines: List<Deadline>,
  onSwipe: (SwipeDirection) -> Unit,
) {
  BoxWithConstraints(Modifier.fillMaxWidth().swipeArea(onSwipe = onSwipe)) {
    val columns = (maxWidth / WEEK_GRID_CELL_MIN_WIDTH).toInt().coerceIn(1, days.size)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      days.chunked(columns).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          row.forEach { day ->
            Box(Modifier.weight(1f)) { DayCard(data, day, all, deadlines, compact = true) }
          }
          repeat(columns - row.size) { Box(Modifier.weight(1f)) }
        }
      }
    }
  }
}
