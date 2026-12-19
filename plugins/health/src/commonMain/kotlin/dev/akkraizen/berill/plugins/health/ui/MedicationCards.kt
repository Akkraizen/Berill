package dev.akkraizen.berill.plugins.health.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.Item
import dev.akkraizen.berill.api.ui.DAYS_SHORT
import dev.akkraizen.berill.api.ui.cards.Stat
import dev.akkraizen.berill.api.ui.cards.StatTiles
import dev.akkraizen.berill.api.ui.dayMonth
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.feedback.ProgressLine
import dev.akkraizen.berill.api.ui.feedback.Tone
import dev.akkraizen.berill.api.ui.minusDays
import dev.akkraizen.berill.api.ui.toDateOrNull
import dev.akkraizen.berill.api.ui.weekdayIndex
import dev.akkraizen.berill.plugins.health.data.Dose
import dev.akkraizen.berill.plugins.health.data.Intake
import dev.akkraizen.berill.plugins.health.data.IntakeStatus
import dev.akkraizen.berill.plugins.health.data.Medication
import dev.akkraizen.berill.plugins.health.data.MedicationKind
import dev.akkraizen.berill.plugins.health.data.dosesOn
import dev.akkraizen.berill.plugins.health.i18n.HealthText
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

internal fun medicationIcon(kind: MedicationKind): ImageVector =
  if (kind == MedicationKind.SUPPLEMENT) Icons.Outlined.Spa else Icons.Outlined.Medication

/** A medication whose course has an end date in the past. */
internal fun Medication.finished(today: LocalDate): Boolean = end.toDateOrNull()?.let { it < today } == true

/** Taken / missed / still-upcoming counts for a set of scheduled doses. */
internal data class DoseTally(val taken: Int, val missed: Int, val upcoming: Int) {
  val total: Int get() = taken + missed + upcoming
}

internal fun tally(doses: List<Dose>, today: LocalDate): DoseTally {
  var taken = 0
  var missed = 0
  var upcoming = 0
  doses.forEach { dose ->
    when {
      dose.intake?.status == IntakeStatus.TAKEN -> taken++

      dose.intake?.status == IntakeStatus.SKIPPED -> missed++

      dose.date < today.toString() -> missed++

      // Today's doses stay open until the day ends, even once their time has come.
      else -> upcoming++
    }
  }
  return DoseTally(taken, missed, upcoming)
}

private fun lastWeek(today: LocalDate): List<LocalDate> = (6 downTo 0).map { today.minusDays(it) }

@Composable
internal fun MedicationOverview(meds: List<Item<Medication>>, intakes: Map<String, Intake>, today: LocalDate) {
  val active = meds.filter { it.value.active && !it.value.finished(today) }
  val pairs = active.map { it.id to it.value }
  val todayTally = tally(dosesOn(today, pairs, intakes), today)
  val week = lastWeek(today).map { tally(dosesOn(it, pairs, intakes), today) }
  val weekTaken = week.sumOf { it.taken }
  val weekDue = week.sumOf { it.taken + it.missed }
  val percent = if (weekDue == 0) null else weekTaken * 100 / weekDue
  val supplements = active.count { it.value.kind == MedicationKind.SUPPLEMENT }
  StatTiles(
    listOf(
      Stat(
        HealthText.statActive(),
        active.size.toString(),
        sub = if (supplements > 0) HealthText.statSupplements(supplements)() else null,
        icon = Icons.Outlined.Medication,
      ),
      Stat(
        HealthText.today(),
        if (todayTally.total == 0) "—" else "${todayTally.taken} / ${todayTally.total}",
        sub = when {
          todayTally.total == 0 -> HealthText.noDosesToday()
          todayTally.taken == todayTally.total -> HealthText.allTaken()
          else -> null
        },
        tone = if (todayTally.total > 0 && todayTally.taken == todayTally.total) Tone.Good else Tone.Normal,
        icon = Icons.Outlined.Today,
      ),
      Stat(
        HealthText.statAdherence(),
        percent?.let { "$it%" } ?: "—",
        sub = if (weekDue > 0) HealthText.statAdherenceSub(weekTaken, weekDue)() else null,
        tone = when {
          percent == null -> Tone.Muted
          percent >= 80 -> Tone.Good
          percent >= 50 -> Tone.Warn
          else -> Tone.Bad
        },
        icon = Icons.Outlined.TaskAlt,
      ),
    ),
  )
}

/** Lays cards out in as many columns as fit, each row stretched to the tallest card. */
@Composable
internal fun MedicationGrid(items: List<Item<Medication>>, content: @Composable (Item<Medication>, Modifier) -> Unit) {
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    val cols = (maxWidth / 320.dp).toInt().coerceIn(1, 3)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
      items.chunked(cols).forEach { row ->
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          row.forEach { content(it, Modifier.weight(1f).fillMaxHeight()) }
          repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
        }
      }
    }
  }
}

@Composable
internal fun MedicationCard(
  item: Item<Medication>,
  intakes: Map<String, Intake>,
  today: LocalDate,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  val med = item.value
  val finished = med.finished(today)
  val inactive = !med.active || finished
  val colors = MaterialTheme.colorScheme
  Surface(
    onClick = onClick,
    modifier = modifier,
    shape = MaterialTheme.shapes.extraLarge,
    color = colors.surfaceContainerHigh,
  ) {
    Column(
      Modifier.padding(16.dp).alpha(if (inactive) 0.65f else 1f),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        KindBadge(med.kind)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(med.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text(
            listOfNotNull(kindLabel(med.kind), med.dose?.takeIf { it.isNotBlank() }).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        when {
          finished -> StatusTag(HealthText.courseFinished())
          !med.active -> StatusTag(HealthText.paused())
        }
      }

      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val times = med.sortedTimes()
        if (times.isEmpty()) InfoPill(Icons.Outlined.Schedule, HealthText.anyTime())
        times.forEach { InfoPill(Icons.Outlined.Schedule, it) }
        if (med.everyDays > 1) InfoPill(Icons.Outlined.EventRepeat, HealthText.everyDays(med.everyDays)())
      }

      CourseProgress(med, today)

      if (!inactive) WeekStrip(item, intakes, today)

      med.notes?.takeIf { it.isNotBlank() }?.let {
        Text(
          it,
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun KindBadge(kind: MedicationKind) {
  val colors = MaterialTheme.colorScheme
  val (container, content) =
    if (kind == MedicationKind.SUPPLEMENT) colors.tertiaryContainer to colors.onTertiaryContainer
    else colors.primaryContainer to colors.onPrimaryContainer
  Box(Modifier.size(44.dp).background(container, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
    Ic(medicationIcon(kind), size = 24.dp, tint = content)
  }
}

@Composable
private fun StatusTag(text: String) {
  Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
    Text(
      text,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
      maxLines = 1,
    )
  }
}

@Composable
private fun InfoPill(icon: ImageVector, text: String) {
  Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
    Row(
      Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Ic(icon, size = 14.dp, tint = MaterialTheme.colorScheme.primary)
      Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
  }
}

@Composable
private fun CourseProgress(med: Medication, today: LocalDate) {
  val start = med.start.toDateOrNull()
  val end = med.end.toDateOrNull()
  val colors = MaterialTheme.colorScheme
  when {
    start != null && end != null && start <= end -> {
      val total = start.daysUntil(end) + 1
      val day = (start.daysUntil(today) + 1).coerceIn(0, total)
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Ic(Icons.Outlined.CalendarMonth, size = 14.dp, tint = colors.onSurfaceVariant)
          Spacer(Modifier.width(6.dp))
          Text(
            if (day == 0) HealthText.courseFrom(start.dayMonth())() else HealthText.courseDay(day, total)(),
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.weight(1f),
          )
          Text(
            HealthText.courseUntil(end.dayMonth())(),
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
          )
        }
        ProgressLine(day.toFloat() / total)
      }
    }

    end != null || (start != null && start > today) -> Row(verticalAlignment = Alignment.CenterVertically) {
      Ic(Icons.Outlined.CalendarMonth, size = 14.dp, tint = colors.onSurfaceVariant)
      Spacer(Modifier.width(6.dp))
      Text(
        listOfNotNull(
          start?.takeIf { it > today }?.let { HealthText.courseFrom(it.dayMonth())() },
          end?.let { HealthText.courseUntil(it.dayMonth())() },
        ).joinToString(" "),
        style = MaterialTheme.typography.labelMedium,
        color = colors.onSurfaceVariant,
      )
    }
  }
}

private enum class DayMark { NONE, DONE, PARTIAL, MISSED, UPCOMING }

@Composable
private fun WeekStrip(item: Item<Medication>, intakes: Map<String, Intake>, today: LocalDate) {
  val colors = MaterialTheme.colorScheme
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(HealthText.lastWeek(), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      lastWeek(today).forEach { date ->
        val t = tally(dosesOn(date, listOf(item.id to item.value), intakes), today)
        val mark = when {
          t.total == 0 -> DayMark.NONE
          t.taken == t.total -> DayMark.DONE
          t.taken > 0 -> DayMark.PARTIAL
          t.missed > 0 -> DayMark.MISSED
          else -> DayMark.UPCOMING
        }
        Column(
          Modifier.weight(1f),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          DayCell(mark, isToday = date == today, count = "${t.taken}/${t.total}")
          Text(
            DAYS_SHORT[date.weekdayIndex],
            style = MaterialTheme.typography.labelSmall,
            color = if (date == today) colors.primary else colors.onSurfaceVariant,
            maxLines = 1,
          )
        }
      }
    }
  }
}

@Composable
private fun DayCell(mark: DayMark, isToday: Boolean, count: String) {
  val colors = MaterialTheme.colorScheme
  val shape = RoundedCornerShape(8.dp)
  val fill = when (mark) {
    DayMark.DONE -> colors.primary
    DayMark.PARTIAL -> colors.primary.copy(alpha = 0.4f)
    DayMark.MISSED -> colors.error.copy(alpha = 0.18f)
    DayMark.UPCOMING -> Color.Transparent
    DayMark.NONE -> colors.surfaceContainerHighest.copy(alpha = 0.6f)
  }
  Box(
    Modifier
      .fillMaxWidth()
      .height(26.dp)
      .background(fill, shape)
      .border(
        1.5.dp,
        when {
          mark == DayMark.UPCOMING -> colors.primary.copy(alpha = 0.6f)
          isToday -> colors.primary
          else -> Color.Transparent
        },
        shape,
      ),
    contentAlignment = Alignment.Center,
  ) {
    when (mark) {
      DayMark.DONE -> Ic(Icons.Outlined.Check, size = 16.dp, tint = colors.onPrimary)

      DayMark.MISSED -> Ic(Icons.Outlined.Close, size = 14.dp, tint = colors.error)

      // A lighter fill alone does not say "part of the doses": the cell also shows how many were taken.
      DayMark.PARTIAL -> Text(
        count,
        style = MaterialTheme.typography.labelSmall,
        color = colors.onSurface,
        maxLines = 1,
      )

      else -> Unit
    }
  }
}

@Composable
internal fun SectionTitle(text: String, count: Int) {
  Row(
    Modifier.padding(top = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(text, style = MaterialTheme.typography.titleMedium)
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
      Text(
        count.toString(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
      )
    }
  }
}
