package dev.akkraizen.berill.plugins.planner.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HourglassBottom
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
import dev.akkraizen.berill.api.ui.today
import dev.akkraizen.berill.api.ui.weekdayIndex
import dev.akkraizen.berill.plugins.planner.data.PlannerData
import dev.akkraizen.berill.plugins.planner.data.PlannerTask
import dev.akkraizen.berill.plugins.planner.data.parse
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

  val monday = now.mondayOfWeek().plusDays(weekOffset * 7)
  val days = (0..6).map { monday.plusDays(it) }
  val isCurrentWeek = weekOffset == 0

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
        onShiftWeek = { weekOffset += it },
        onBackToToday = { weekOffset = 0 },
        onSwipe = stepWeek,
      )
    }
    item {
      // The week slides in from the side it lies on, so a change of week reads as moving, not as a reload.
      AnimatedContent(
        targetState = weekOffset,
        transitionSpec = { BerillMotion.slide(forward = targetState > initialState) },
        label = "week",
      ) { offset ->
        val shownMonday = now.mondayOfWeek().plusDays(offset * 7)
        val shownDays = (0..6).map { shownMonday.plusDays(it) }
        val shownWeek = shownMonday.isoWeekId()
        val byDate = all.filter { it.value.date != null }.groupBy { it.value.date!! }
        val goals = all.filter { it.value.week == shownWeek }.sortedWith(taskOrder)
        val tails =
          shownDays
            .filter { it < now }
            .flatMap { d -> byDate[d.toString()].orEmpty().filter { !it.value.done }.map { d to it } }
        TwoPane(
          left = { WeekAgenda(data, shownWeek, shownDays, all, deadlines, stepWeek) },
          right = {
            GoalsCard(data, shownWeek, goals)
            if (tails.isNotEmpty())
              OverdueTasksCard(data, tails, canReschedule = offset == 0)
            WeekSummary(data, shownWeek)
          },
        )
      }
    }
  }
}

@Composable
private fun WeekHeader(
  days: List<LocalDate>,
  isCurrentWeek: Boolean,
  onShiftWeek: (weeks: Int) -> Unit,
  onBackToToday: () -> Unit,
  onSwipe: (SwipeDirection) -> Unit,
) {
  val monday = days.first()
  Row(
    Modifier.fillMaxWidth().swipeArea(onSwipe = onSwipe),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconButton(onClick = { onShiftWeek(-1) }) {
      Icon(BerillIcons.Prev, contentDescription = PlannerText.previousWeek())
    }
    Column(Modifier.interactive(bleed = 6.dp, onClick = onBackToToday)) {
      Text(
        if (isCurrentWeek)
          PlannerText.thisWeek()
        else
          PlannerText.weekNumber(monday.isoWeek().second)(),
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
