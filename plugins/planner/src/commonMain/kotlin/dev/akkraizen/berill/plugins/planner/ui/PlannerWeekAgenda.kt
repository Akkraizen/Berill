package dev.akkraizen.berill.plugins.planner.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.Deadline
import dev.akkraizen.berill.api.Item
import dev.akkraizen.berill.api.ui.BerillIcons
import dev.akkraizen.berill.api.ui.DAYS_FULL
import dev.akkraizen.berill.api.ui.DAYS_SHORT
import dev.akkraizen.berill.api.ui.UiText
import dev.akkraizen.berill.api.ui.animation.BerillMotion
import dev.akkraizen.berill.api.ui.dayMonthShort
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.feedback.ProgressLine
import dev.akkraizen.berill.api.ui.interaction.BerillTextField
import dev.akkraizen.berill.api.ui.interaction.SwipeDirection
import dev.akkraizen.berill.api.ui.interaction.interactive
import dev.akkraizen.berill.api.ui.interaction.swipeArea
import dev.akkraizen.berill.api.ui.state.rememberDraft
import dev.akkraizen.berill.api.ui.today
import dev.akkraizen.berill.api.ui.weekdayIndex
import dev.akkraizen.berill.plugins.planner.data.PlannerData
import dev.akkraizen.berill.plugins.planner.data.PlannerDayTotals
import dev.akkraizen.berill.plugins.planner.data.PlannerTask
import dev.akkraizen.berill.plugins.planner.data.agendaRuns
import dev.akkraizen.berill.plugins.planner.data.plannerDayTotals
import dev.akkraizen.berill.plugins.planner.data.splitWeekday
import dev.akkraizen.berill.plugins.planner.data.taskOrder
import dev.akkraizen.berill.plugins.planner.i18n.PlannerText
import dev.akkraizen.berill.plugins.planner.i18n.pluginI18n
import kotlinx.datetime.LocalDate

private val DATE_COLUMN_WIDTH = 76.dp
private const val MAX_DOTS = 4

/** A week as an agenda: a strip of the seven days, then one row per busy day; free days in a row fold into one. */
@Composable
internal fun WeekAgenda(
  data: PlannerData,
  weekId: String,
  days: List<LocalDate>,
  all: List<Item<PlannerTask>>,
  deadlines: List<Deadline>,
  onSwipe: (SwipeDirection) -> Unit,
) {
  val now = today()
  val tasksByDay = days.associateWith { day ->
    all.filter { it.value.date == day.toString() }.sortedWith(taskOrder)
  }
  val deadlinesByDay = days.associateWith { day -> deadlines.filter { it.date == day } }
  val totalsByDay = days.associateWith { day -> plannerDayTotals(all.map { it.value }, day) }
  var addingDay by remember(weekId) { mutableStateOf<LocalDate?>(null) }
  var unfolded by remember(weekId) { mutableStateOf(false) }
  // The day to scroll to, with a counter so that picking the same day again scrolls again.
  // Opening the current week brings today into view.
  var reveal by remember(weekId) {
    mutableStateOf(
      if (now in days)
        now to 0
      else
        null,
    )
  }
  val requesters = remember(weekId) { days.associateWith { BringIntoViewRequester() } }

  LaunchedEffect(reveal) {
    reveal?.let { (day, _) -> requesters[day]?.bringIntoView() }
  }

  fun revealDay(day: LocalDate) {
    reveal = day to (reveal?.second ?: 0) + 1
  }

  fun isBusy(day: LocalDate) = unfolded ||
    day == now ||
    day == addingDay ||
    totalsByDay.getValue(day).planned > 0 ||
    deadlinesByDay[day].orEmpty().isNotEmpty()

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    WeekQuickAdd(data, weekId, days) { revealDay(it) }
    WeekStrip(days, tasksByDay, deadlinesByDay) { day ->
      addingDay = day
      revealDay(day)
    }
    Surface(
      shape = MaterialTheme.shapes.extraLarge,
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      modifier = Modifier.fillMaxWidth().swipeArea(onSwipe = onSwipe),
    ) {
      Column(Modifier.animateContentSize(BerillMotion.spatial()).padding(vertical = 6.dp)) {
        agendaRuns(days, ::isBusy).forEachIndexed { index, run ->
          if (index > 0)
            HorizontalDivider(
              Modifier.padding(horizontal = 16.dp),
              color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )
          val first = run.first()
          val anchor = Modifier.bringIntoViewRequester(requesters.getValue(first))
          if (isBusy(first))
            AgendaDay(
              data,
              first,
              tasksByDay[first].orEmpty(),
              deadlinesByDay[first].orEmpty(),
              totalsByDay.getValue(first),
              adding = addingDay == first,
              onAdd = { addingDay = first },
              onStopAdding = { addingDay = null },
              modifier = anchor,
            )
          else
            FreeRun(run, anchor) {
              if (run.size == 1)
                addingDay = first
              else
                unfolded = true
            }
        }
      }
    }
  }
}

/** One field for the whole week: a leading weekday ("fri 18:00 Call") picks the day, else today or Monday. */
@Composable
private fun WeekQuickAdd(data: PlannerData, weekId: String, days: List<LocalDate>, onAdded: (LocalDate) -> Unit) {
  var input by rememberDraft("planner/week/$weekId")
  val now = today()
  fun submit() {
    if (input.isBlank())
      return
    val names = DAYS_SHORT.indices.map { listOf(DAYS_SHORT[it], DAYS_FULL[it]) }
    val (weekday, text) = splitWeekday(input, names)
    val day = weekday?.let { days[it] } ?: if (now in days)
      now
    else
      days.first()
    data.addDayTask(day.toString(), text)
    input = ""
    onAdded(day)
  }
  Row(verticalAlignment = Alignment.CenterVertically) {
    BerillTextField(
      input,
      { input = it },
      placeholder = { Text(PlannerText.weekTaskHint(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
      singleLine = true,
      modifier = Modifier.weight(1f),
      supportingText = { Text(PlannerText.weekTaskSyntax()) },
      onSubmit = { submit() },
    )
    TextButton(enabled = input.isNotBlank(), onClick = { submit() }) {
      Icon(BerillIcons.Add, contentDescription = PlannerText.addTask())
    }
  }
}

/** Seven tiles: red dots are deadlines, filled dots open tasks, hollow ones done tasks. */
@Composable
private fun WeekStrip(
  days: List<LocalDate>,
  tasksByDay: Map<LocalDate, List<Item<PlannerTask>>>,
  deadlinesByDay: Map<LocalDate, List<Deadline>>,
  onPick: (LocalDate) -> Unit,
) {
  val now = today()
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    days.forEach { day ->
      val tasks = tasksByDay[day].orEmpty()
      val dots =
        List(deadlinesByDay[day].orEmpty().size) { MaterialTheme.colorScheme.error } +
          tasks.filter { !it.value.done }.map { MaterialTheme.colorScheme.primary } +
          tasks.filter { it.value.done }.map { MaterialTheme.colorScheme.outline }
      Surface(
        onClick = { onPick(day) },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (day == now)
          BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        else
          null,
        modifier = Modifier.weight(1f),
      ) {
        Column(
          Modifier.padding(vertical = 8.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Text(
            DAYS_SHORT[day.weekdayIndex],
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(day.day.toString(), style = MaterialTheme.typography.titleMedium)
          Row(
            Modifier.height(10.dp).padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
          ) {
            dots.take(MAX_DOTS).forEach { Dot(it) }
          }
        }
      }
    }
  }
}

@Composable
private fun Dot(color: Color) {
  Box(Modifier.size(6.dp).background(color, CircleShape))
}

@Composable
private fun DateColumn(weekday: String, date: String, highlight: Boolean, note: String? = null) {
  Column(Modifier.width(DATE_COLUMN_WIDTH)) {
    Text(
      weekday,
      style = MaterialTheme.typography.labelMedium,
      color = if (highlight)
        MaterialTheme.colorScheme.primary
      else
        MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(date, style = MaterialTheme.typography.titleSmall)
    if (note != null)
      Text(
        note,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
  }
}

@Composable
private fun AgendaDay(
  data: PlannerData,
  day: LocalDate,
  tasks: List<Item<PlannerTask>>,
  deadlines: List<Deadline>,
  totals: PlannerDayTotals,
  adding: Boolean,
  onAdd: () -> Unit,
  onStopAdding: () -> Unit,
  modifier: Modifier,
) {
  val isToday = day == today()
  Row(
    modifier
      .fillMaxWidth()
      .padding(horizontal = 6.dp)
      .background(
        if (isToday)
          MaterialTheme.colorScheme.surfaceContainerHighest
        else
          Color.Transparent,
        MaterialTheme.shapes.large,
      )
      .padding(horizontal = 12.dp, vertical = 10.dp),
  ) {
    DateColumn(
      if (isToday)
        // "Сб · Сегодня" does not fit the date column; the strip and the date already name the weekday.
        PlannerText.today()
      else
        DAYS_SHORT[day.weekdayIndex],
      day.dayMonthShort(),
      highlight = isToday,
      note = if (totals.planned == 0)
        null
      else
        "${totals.completed}/${totals.planned}",
    )
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      if (isToday && totals.planned > 0)
        ProgressLine(totals.completed / totals.planned.toFloat())
      if (totals.deferred > 0)
        Text(
          pluginI18n.text("planner.deferredCount", "count" to totals.deferred),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      if (deadlines.isNotEmpty())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          deadlines.forEach { DeadlineChip(data, it) }
        }
      tasks.forEach { DayTaskRow(data, it, day, compact = false) }
      // The link gives way to the field by a cross-fade; the row's height already follows on its own.
      AnimatedContent(
        targetState = adding,
        transitionSpec = {
          fadeIn(BerillMotion.slowEffects()) togetherWith fadeOut(BerillMotion.effects()) using
            SizeTransform(clip = false)
        },
        label = "add-task",
      ) { open ->
        if (open)
          InlineAdd(data, day, onStopAdding)
        else
          AddLink(onAdd)
      }
    }
  }
}

@Composable
private fun DeadlineChip(data: PlannerData, deadline: Deadline) {
  Surface(
    onClick = { data.ctx.nav.openPlugin(deadline.pluginId, deadline.route) },
    shape = MaterialTheme.shapes.small,
    // Neutral, with only the alarm in red: a deadline stands out without outshouting the day's tasks.
    color = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor = MaterialTheme.colorScheme.onSurface,
  ) {
    Row(
      Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Ic(Icons.Outlined.Alarm, size = 16.dp, tint = MaterialTheme.colorScheme.error)
      Text(deadline.title, style = MaterialTheme.typography.labelLarge)
    }
  }
}

@Composable
private fun AddLink(onClick: () -> Unit) {
  Row(
    Modifier.interactive(bleed = 4.dp, onClick = onClick).padding(vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Ic(BerillIcons.Add, size = 16.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
      PlannerText.taskLink(),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun InlineAdd(data: PlannerData, day: LocalDate, onClose: () -> Unit) {
  var input by rememberDraft("planner/day/$day")
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  fun submit() {
    if (input.isBlank())
      return
    data.addDayTask(day.toString(), input)
    input = ""
  }
  Row(verticalAlignment = Alignment.CenterVertically) {
    BerillTextField(
      input,
      { input = it },
      placeholder = { Text(PlannerText.taskShort(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
      singleLine = true,
      modifier = Modifier.weight(1f).focusRequester(focus),
      onSubmit = { submit() },
    )
    IconButton(onClick = { submit() }, enabled = input.isNotBlank()) {
      Icon(BerillIcons.Add, contentDescription = PlannerText.addTask())
    }
    IconButton(onClick = onClose) {
      Icon(BerillIcons.Close, contentDescription = UiText.close())
    }
  }
}

/** Free days in a row; a single one opens its field, several unfold into separate days. */
@Composable
private fun FreeRun(run: List<LocalDate>, modifier: Modifier, onClick: () -> Unit) {
  val first = run.first()
  val last = run.last()
  val weekdays =
    if (run.size == 1)
      DAYS_SHORT[first.weekdayIndex]
    else
      "${DAYS_SHORT[first.weekdayIndex]}–${DAYS_SHORT[last.weekdayIndex]}"
  val dates = when {
    run.size == 1 -> first.dayMonthShort()
    first.month == last.month -> "${first.day}–${last.dayMonthShort()}"
    else -> "${first.dayMonthShort()} – ${last.dayMonthShort()}"
  }
  Row(
    modifier
      .fillMaxWidth()
      .padding(horizontal = 6.dp)
      .interactive(shape = MaterialTheme.shapes.large, onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    DateColumn(weekdays, dates, highlight = false)
    Text(
      PlannerText.free(),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.weight(1f),
    )
    Ic(BerillIcons.Add, size = 18.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}
