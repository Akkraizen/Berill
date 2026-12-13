package dev.akkraizen.berill.plugins.planner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.ui.BerillIcons
import dev.akkraizen.berill.api.ui.DAYS_SHORT
import dev.akkraizen.berill.api.ui.UiText
import dev.akkraizen.berill.api.ui.dialogs.ConfirmDialog
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.fields.DatePickerButton
import dev.akkraizen.berill.api.ui.fields.DateTextField
import dev.akkraizen.berill.api.ui.fields.TimeField
import dev.akkraizen.berill.api.ui.interaction.BerillChip
import dev.akkraizen.berill.api.ui.interaction.BerillTextField
import dev.akkraizen.berill.api.ui.interaction.DialogKeys
import dev.akkraizen.berill.api.ui.layout.FieldsRow
import dev.akkraizen.berill.api.ui.selection.ChoiceChips
import dev.akkraizen.berill.api.ui.selection.DropdownField
import dev.akkraizen.berill.api.ui.toDateOrNull
import dev.akkraizen.berill.api.ui.today
import dev.akkraizen.berill.api.ui.weekdayIndex
import dev.akkraizen.berill.plugins.planner.data.BIRTHDAY
import dev.akkraizen.berill.plugins.planner.data.CalendarEvent
import dev.akkraizen.berill.plugins.planner.data.DAILY
import dev.akkraizen.berill.plugins.planner.data.GoogleCalendarInfo
import dev.akkraizen.berill.plugins.planner.data.MONTHLY
import dev.akkraizen.berill.plugins.planner.data.Repeat
import dev.akkraizen.berill.plugins.planner.data.WEEKLY
import dev.akkraizen.berill.plugins.planner.data.YEARLY
import dev.akkraizen.berill.plugins.planner.data.hhmm
import dev.akkraizen.berill.plugins.planner.data.isLeap
import dev.akkraizen.berill.plugins.planner.data.parseTime
import dev.akkraizen.berill.plugins.planner.i18n.CalendarText
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

private const val LOCAL = ""
private const val NO_REPEAT = ""
private const val LEAP_YEAR = 2000

private fun repeatLabel(freq: String): String = when (freq) {
  DAILY -> CalendarText.repeatDaily()
  WEEKLY -> CalendarText.repeatWeekly()
  MONTHLY -> CalendarText.repeatMonthly()
  YEARLY -> CalendarText.repeatYearly()
  else -> CalendarText.repeatNone()
}

internal fun parseDayMonth(text: String, year: Int?): LocalDate? {
  val parts = text.trim().split('.', '/', '-').filter { it.isNotBlank() }
  if (parts.size != 2)
    return null
  val day = parts[0].toIntOrNull() ?: return null
  val month = parts[1].toIntOrNull() ?: return null
  if (month !in 1..12 || day !in 1..31)
    return null
  if (year != null && month == 2 && day == 29 && !isLeap(year))
    return null
  return runCatching { LocalDate(year ?: LEAP_YEAR, month, day) }.getOrNull()
}

private fun dayMonthText(date: LocalDate?): String =
  date?.let { "${it.day.toString().padStart(2, '0')}.${(it.month.ordinal + 1).toString().padStart(2, '0')}" }.orEmpty()

@Composable
private fun Field(
  value: String,
  onChange: (String) -> Unit,
  label: String,
  modifier: Modifier = Modifier.fillMaxWidth(),
  placeholder: String? = null,
  isError: Boolean = false,
  error: String? = null,
  number: Boolean = false,
  trailing: (@Composable () -> Unit)? = null,
) {
  BerillTextField(
    value,
    onChange,
    label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    placeholder = placeholder?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
    singleLine = true,
    isError = isError,
    supportingText = error?.let { { Text(it) } },
    trailingIcon = trailing,
    keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
    modifier = modifier,
  )
}

/** Editable state of the event dialog with its validation; [toEvent] builds the saved event. */
@Stable
private class EventForm(private val initial: CalendarEvent, isNew: Boolean, defaultCalendar: String?) {
  var birthday by mutableStateOf(initial.isBirthday)
  var title by mutableStateOf(initial.title)
  var allDay by mutableStateOf(initial.allDay)
  var date by mutableStateOf(initial.date)
  var endDate by mutableStateOf(initial.endDate ?: initial.date)
  var start by mutableStateOf(initial.start ?: "09:00")
  var end by mutableStateOf(initial.end ?: "10:00")
  var location by mutableStateOf(initial.location)
  var notes by mutableStateOf(initial.notes)
  var dayMonth by mutableStateOf(if (initial.isBirthday) dayMonthText(initial.firstDay) else "")
  var birthYear by mutableStateOf(initial.birthYear?.toString().orEmpty())
  var freq by mutableStateOf(initial.repeat?.freq ?: NO_REPEAT)
  var interval by mutableStateOf((initial.repeat?.interval ?: 1).toString())
  var weekdays by mutableStateOf(
    initial.repeat?.days?.toSet() ?: initial.firstDay?.let { setOf(it.weekdayIndex + 1) }.orEmpty(),
  )
  var until by mutableStateOf(initial.repeat?.until.orEmpty())
  var calendar by mutableStateOf(initial.calendarId ?: if (isNew) defaultCalendar ?: LOCAL else LOCAL)

  /** Events that came from Google Calendar stay in their calendar and keep their kind. */
  val linked = initial.googleId != null

  val startDay get() = date.toDateOrNull()
  val lastDay get() = endDate.toDateOrNull()
  val startTime get() = parseTime(start)
  val endTime get() = parseTime(end)
  val year get() = birthYear.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
  val birthDate get() = parseDayMonth(dayMonth, year)
  val repeating get() = freq != NO_REPEAT
  val intervalValue get() = interval.trim().toIntOrNull()
  val untilDay get() = until.trim().takeIf { it.isNotEmpty() }?.toDateOrNull()

  val yearValid get() = birthYear.isBlank() || (year?.let { it in 1900..today().year } == true)
  val intervalValid get() = intervalValue?.let { it in REPEAT_INTERVALS } == true

  /** False when the event would end before it starts. */
  val ordered: Boolean
    get() {
      val first = startDay ?: return true
      val last = lastDay ?: return true
      if (allDay)
        return last >= first
      val from = startTime ?: return true
      val to = endTime ?: return true
      return LocalDateTime(last, to) > LocalDateTime(first, from)
    }

  val untilValid: Boolean
    get() {
      if (until.isBlank())
        return true
      val last = untilDay ?: return false
      val first = startDay ?: return false
      return last >= first
    }

  /** Highlights the end of a series only when it is unreadable or falls before the first day. */
  val untilError: Boolean
    get() {
      if (until.isBlank())
        return false
      val last = untilDay ?: return true
      val first = startDay ?: return false
      return last < first
    }

  val valid: Boolean
    get() {
      if (title.isBlank())
        return false
      if (birthday)
        return birthDate != null && yearValid
      val timesValid = allDay || (startTime != null && endTime != null)
      val repeatValid = !repeating || (intervalValid && untilValid)
      return startDay != null && lastDay != null && timesValid && ordered && repeatValid
    }

  fun toggleWeekday(iso: Int) {
    val next = if (iso in weekdays) weekdays - iso else weekdays + iso
    if (next.isNotEmpty())
      weekdays = next
  }

  /** Moves the end date along with the start while they were equal. */
  fun changeStartDate(value: String) {
    val endFollowsStart = endDate == date
    date = value
    if (endFollowsStart)
      endDate = value
  }

  fun toEvent(): CalendarEvent {
    val calendarId = if (linked) initial.calendarId else calendar.takeIf { it != LOCAL }
    return if (birthday) toBirthday(calendarId) else toRegularEvent(calendarId)
  }

  private fun toBirthday(calendarId: String?) = initial.copy(
    title = title.trim(),
    date = birthDate.toString(),
    endDate = null,
    start = null,
    end = null,
    notes = notes.trim(),
    calendarId = calendarId,
    kind = BIRTHDAY,
    birthYear = year,
    repeat = Repeat(YEARLY),
    exceptions = emptyList(),
  )

  private fun toRegularEvent(calendarId: String?): CalendarEvent {
    val first = startDay!!
    return initial.copy(
      title = title.trim(),
      date = first.toString(),
      endDate = lastDay!!.takeIf { it != first }?.toString(),
      start = if (allDay) null else startTime!!.hhmm(),
      end = if (allDay) null else endTime!!.hhmm(),
      location = location.trim(),
      notes = notes.trim(),
      calendarId = calendarId,
      kind = null,
      birthYear = null,
      repeat = repeatRule(),
      exceptions = if (repeating) initial.exceptions else emptyList(),
    )
  }

  private fun repeatRule(): Repeat? {
    if (!repeating)
      return null
    val days = if (freq == WEEKLY) weekdays.sorted() else emptyList()
    return Repeat(freq, intervalValue ?: 1, days, untilDay?.toString())
  }
}

private val REPEAT_INTERVALS = 1..99

@Composable
internal fun EventDialog(
  initial: CalendarEvent,
  isNew: Boolean,
  occurrence: LocalDate?,
  calendars: List<GoogleCalendarInfo>,
  defaultCalendar: String?,
  onDismiss: () -> Unit,
  onSave: (CalendarEvent) -> Unit,
  onDelete: () -> Unit,
  onSkip: () -> Unit,
) {
  val form = remember { EventForm(initial, isNew, defaultCalendar) }
  var askDelete by remember { mutableStateOf(false) }
  val confirm = {
    if (form.valid)
      onSave(form.toEvent())
  }

  DialogKeys(onConfirm = confirm, confirmEnabled = form.valid, onDismiss = onDismiss)
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(eventDialogTitle(isNew, form.birthday)) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!form.linked)
          ChoiceChips(
            listOf(false, true),
            form.birthday,
            { if (it) CalendarText.birthday() else CalendarText.event() },
            { form.birthday = it },
            icon = { if (it) Icons.Outlined.Cake else Icons.Outlined.Event },
          )
        if (!isNew && initial.recurring && !form.birthday)
          Text(
            CalendarText.seriesNote(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        Field(form.title, { form.title = it }, if (form.birthday) CalendarText.name() else CalendarText.eventTitle())
        if (form.birthday) {
          BirthdayFields(form)
        } else {
          EventTimeFields(form)
          RepeatFields(form)
          Field(form.location, { form.location = it }, CalendarText.location())
        }
        BerillTextField(
          form.notes,
          { form.notes = it },
          label = { Text(CalendarText.notes(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          minLines = 2,
          modifier = Modifier.fillMaxWidth(),
        )
        CalendarField(form, initial, calendars)
        if (!isNew)
          DeleteEventButton(onClick = { askDelete = true })
      }
    },
    confirmButton = { TextButton(enabled = form.valid, onClick = confirm) { Text(UiText.save()) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(UiText.cancel()) } },
  )
  if (askDelete) {
    val onlyThisOccurrence = initial.recurring && occurrence != null && !initial.isBirthday
    if (onlyThisOccurrence)
      DeleteRepeatingEventDialog(onSkip, onDelete, onDismiss = { askDelete = false })
    else
      ConfirmDialog(
        CalendarText.deleteEventQuestion(),
        CalendarText.deleteEventText(),
        onConfirm = onDelete,
        onDismiss = { askDelete = false },
      )
  }
}

private fun eventDialogTitle(isNew: Boolean, birthday: Boolean): String = when {
  isNew && birthday -> CalendarText.newBirthday()
  isNew -> CalendarText.newEvent()
  birthday -> CalendarText.birthday()
  else -> CalendarText.event()
}

@Composable
private fun BirthdayFields(form: EventForm) {
  val birthDate = form.birthDate
  FieldsRow {
    Field(
      form.dayMonth,
      { form.dayMonth = it },
      CalendarText.birthdayDate(),
      placeholder = CalendarText.dayMonthPlaceholder(),
      isError = form.dayMonth.isNotBlank() && birthDate == null,
      trailing = {
        val pickerValue = if (form.year == null) null else birthDate?.toString()
        DatePickerButton(pickerValue) { picked ->
          val day = picked.toDateOrNull() ?: return@DatePickerButton
          form.dayMonth = dayMonthText(day)
          form.birthYear = day.year.toString()
        }
      },
    )
    Field(
      form.birthYear,
      { form.birthYear = it.filter(Char::isDigit).take(4) },
      CalendarText.birthYear(),
      placeholder = CalendarText.optional(),
      isError = !form.yearValid,
      number = true,
    )
  }
}

@Composable
private fun EventTimeFields(form: EventForm) {
  val ordered = form.ordered
  Row(verticalAlignment = Alignment.CenterVertically) {
    Text(CalendarText.allDay(), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    Switch(checked = form.allDay, onCheckedChange = { form.allDay = it })
  }
  FieldsRow(minItemWidth = 160.dp) {
    DateTextField(form.date, form::changeStartDate, CalendarText.startDate(), isError = form.startDay == null)
    DateTextField(
      form.endDate,
      { form.endDate = it },
      CalendarText.endDate(),
      isError = form.lastDay == null || (!ordered && form.allDay),
    )
  }
  if (form.allDay)
    return
  FieldsRow(minItemWidth = 130.dp) {
    TimeField(form.start, { form.start = it }, CalendarText.startTime())
    TimeField(
      form.end,
      { form.end = it },
      CalendarText.endTime(),
      isError = form.endTime == null || !ordered,
      supportingText = if (!ordered) CalendarText.endBeforeStart() else null,
    )
  }
}

@Composable
private fun RepeatFields(form: EventForm) {
  DropdownField(
    CalendarText.repeat(),
    listOf(NO_REPEAT, DAILY, WEEKLY, MONTHLY, YEARLY),
    form.freq,
    ::repeatLabel,
    { form.freq = it },
    Modifier.fillMaxWidth(),
  )
  if (!form.repeating)
    return
  if (form.freq == WEEKLY)
    WeekdayPicker(form.weekdays, form::toggleWeekday)
  FieldsRow(minItemWidth = 160.dp) {
    Field(
      form.interval,
      { form.interval = it.filter(Char::isDigit).take(2) },
      CalendarText.repeatEvery(),
      isError = !form.intervalValid,
      number = true,
    )
    DateTextField(
      form.until,
      { form.until = it },
      CalendarText.repeatUntil(),
      placeholder = CalendarText.optional(),
      isError = form.untilError,
    )
  }
}

/** Weekdays use ISO numbers: Monday is 1. */
@Composable
private fun WeekdayPicker(selected: Set<Int>, onToggle: (Int) -> Unit) {
  FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    DAYS_SHORT.forEachIndexed { index, name ->
      val iso = index + 1
      BerillChip(selected = iso in selected, onClick = { onToggle(iso) }, label = { Text(name) })
    }
  }
}

@Composable
private fun CalendarField(form: EventForm, initial: CalendarEvent, calendars: List<GoogleCalendarInfo>) {
  if (form.linked) {
    val name = calendars.firstOrNull { it.id == initial.calendarId }?.title ?: initial.calendarId.orEmpty()
    Text(
      "${CalendarText.calendar()}: $name",
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    return
  }
  val writable = calendars.filter { it.writable }
  if (writable.isEmpty())
    return
  DropdownField(
    CalendarText.calendar(),
    listOf(LOCAL) + writable.map { it.id },
    form.calendar,
    { id -> if (id == LOCAL) CalendarText.onlyBerill() else writable.firstOrNull { it.id == id }?.title ?: id },
    { form.calendar = it },
    Modifier.fillMaxWidth(),
  )
}

@Composable
private fun DeleteEventButton(onClick: () -> Unit) {
  TextButton(onClick = onClick) {
    Ic(BerillIcons.Delete, tint = MaterialTheme.colorScheme.error)
    Spacer(Modifier.width(6.dp))
    Text(CalendarText.deleteEvent(), color = MaterialTheme.colorScheme.error)
  }
}

@Composable
private fun DeleteRepeatingEventDialog(
  onDeleteOccurrence: () -> Unit,
  onDeleteSeries: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(CalendarText.deleteRepeatQuestion()) },
    text = { Text(CalendarText.deleteEventText()) },
    confirmButton = {
      Column(horizontalAlignment = Alignment.End) {
        TextButton(onClick = onDeleteOccurrence) {
          Text(CalendarText.deleteOccurrence(), color = MaterialTheme.colorScheme.error)
        }
        TextButton(onClick = onDeleteSeries) {
          Text(CalendarText.deleteSeries(), color = MaterialTheme.colorScheme.error)
        }
        TextButton(onClick = onDismiss) { Text(UiText.cancel()) }
      }
    },
  )
}
