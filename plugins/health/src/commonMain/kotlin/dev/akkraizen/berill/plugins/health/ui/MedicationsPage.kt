package dev.akkraizen.berill.plugins.health.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.Item
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.ui.BerillIcons
import dev.akkraizen.berill.api.ui.UiText
import dev.akkraizen.berill.api.ui.cards.SectionCard
import dev.akkraizen.berill.api.ui.dayMonth
import dev.akkraizen.berill.api.ui.dialogs.ConfirmDialog
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.feedback.EmptyState
import dev.akkraizen.berill.api.ui.fields.DateField
import dev.akkraizen.berill.api.ui.fields.parseClock
import dev.akkraizen.berill.api.ui.interaction.BerillTextField
import dev.akkraizen.berill.api.ui.layout.PageActions
import dev.akkraizen.berill.api.ui.layout.PluginList
import dev.akkraizen.berill.api.ui.minusDays
import dev.akkraizen.berill.api.ui.nowMillis
import dev.akkraizen.berill.api.ui.selection.ChoiceChips
import dev.akkraizen.berill.api.ui.toDateOrNull
import dev.akkraizen.berill.api.ui.today
import dev.akkraizen.berill.plugins.health.data.Intake
import dev.akkraizen.berill.plugins.health.data.IntakeStatus
import dev.akkraizen.berill.plugins.health.data.Medication
import dev.akkraizen.berill.plugins.health.data.MedicationKind
import dev.akkraizen.berill.plugins.health.data.intakes
import dev.akkraizen.berill.plugins.health.data.medications
import dev.akkraizen.berill.plugins.health.i18n.HealthText

private const val NEW = ""

@Composable
internal fun MedicationsPage(ctx: PluginContext) {
  val collection = remember(ctx) { medications(ctx) }
  val all by remember(collection) { collection.observe() }.collectAsState(emptyList())
  val log by remember(ctx) { intakes(ctx).observe() }.collectAsState(emptyList())
  var editing by remember { mutableStateOf<String?>(null) }
  val day = today()
  val intakeMap = remember(log) { log.associate { it.id to it.value } }
  val (active, inactive) = all.sortedBy { it.value.name.lowercase() }
    .partition { it.value.active && !it.value.finished(day) }

  PluginList {
    item {
      PageActions {
        FilledTonalButton(onClick = { editing = NEW }) {
          Ic(BerillIcons.Add, size = 18.dp)
          Spacer(Modifier.width(8.dp))
          Text(HealthText.newMedication())
        }
      }
    }
    if (all.isEmpty())
      item {
        SectionCard {
          EmptyState(Icons.Outlined.Medication, HealthText.noMedications(), actionLabel = HealthText.newMedication()) {
            editing =
              NEW
          }
        }
      }
    else
      item { MedicationOverview(all, intakeMap, day) }
    if (active.isNotEmpty()) {
      item { SectionTitle(HealthText.medsActiveTitle(), active.size) }
      item {
        MedicationGrid(active) { med, modifier ->
          MedicationCard(med, intakeMap, day, modifier) { editing = med.id }
        }
      }
    }
    if (inactive.isNotEmpty()) {
      item { SectionTitle(HealthText.medsInactiveTitle(), inactive.size) }
      item {
        MedicationGrid(inactive) { med, modifier ->
          MedicationCard(med, intakeMap, day, modifier) { editing = med.id }
        }
      }
    }
    if (log.isNotEmpty())
      item { IntakeHistory(log.map { it.value }, all) }
  }

  editing?.let { id ->
    val current = if (id == NEW) null else all.firstOrNull { it.id == id }?.value
    MedicationDialog(
      initial = current,
      onSave = { value ->
        val key = if (id == NEW) ctx.data.newId() else id
        collection.save(key, value.copy(createdAt = current?.createdAt ?: nowMillis()))
        editing = null
      },
      onDelete = if (id == NEW) null else (
        {
          collection.delete(id)
          editing = null
        }
        ),
      onDismiss = { editing = null },
    )
  }
}

@Composable
private fun IntakeHistory(log: List<Intake>, meds: List<Item<Medication>>) {
  val names = meds.associate { it.id to it.value }
  val day = today()
  val colors = MaterialTheme.colorScheme
  val recent = log.sortedWith(compareByDescending<Intake> { it.date }.thenByDescending { it.time ?: "" }).take(40)
  SectionCard(HealthText.history(), Icons.Outlined.History) {
    recent.groupBy { it.date }.forEach { (date, entries) ->
      val parsed = date.toDateOrNull()
      Text(
        when (parsed) {
          day -> HealthText.today()
          day.minusDays(1) -> HealthText.yesterday()
          null -> date
          else -> parsed.dayMonth()
        },
        style = MaterialTheme.typography.labelLarge,
        color = colors.primary,
        modifier = Modifier.padding(top = 4.dp),
      )
      entries.forEach { intake ->
        val med = names[intake.medication]
        val taken = intake.status == IntakeStatus.TAKEN
        Row(
          Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          val state = if (taken) HealthText.taken() else HealthText.skipped()
          Box(
            Modifier
              .size(22.dp)
              .background(if (taken) colors.primary else colors.surfaceContainerHighest, CircleShape)
              .semantics { contentDescription = state },
            contentAlignment = Alignment.Center,
          ) {
            Ic(
              if (taken) Icons.Outlined.Check else Icons.Outlined.Close,
              size = 14.dp,
              tint = if (taken) colors.onPrimary else colors.onSurfaceVariant,
            )
          }
          Text(
            intake.time ?: "—",
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.width(40.dp),
          )
          med?.let { Ic(medicationIcon(it.kind), size = 16.dp, tint = colors.onSurfaceVariant) }
          Text(
            med?.name ?: HealthText.deleted(),
            style = MaterialTheme.typography.bodyMedium,
            color = if (taken) colors.onSurface else colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          // Taken is the usual case and the check already says it: only a skipped dose is spelled out.
          if (!taken)
            Text(state, style = MaterialTheme.typography.labelSmall, color = colors.error)
        }
      }
    }
  }
}

@Composable
private fun MedicationDialog(
  initial: Medication?,
  onSave: (Medication) -> Unit,
  onDelete: (() -> Unit)?,
  onDismiss: () -> Unit,
) {
  var name by remember { mutableStateOf(initial?.name ?: "") }
  var kind by remember { mutableStateOf(initial?.kind ?: MedicationKind.MEDICATION) }
  var dose by remember { mutableStateOf(initial?.dose ?: "") }
  var times by remember { mutableStateOf(initial?.sortedTimes()?.joinToString(", ") ?: "") }
  var every by remember { mutableStateOf((initial?.everyDays ?: 1).toString()) }
  var start by remember { mutableStateOf(initial?.start) }
  var end by remember { mutableStateOf(initial?.end) }
  var active by remember { mutableStateOf(initial?.active ?: true) }
  var notes by remember { mutableStateOf(initial?.notes ?: "") }
  var confirmDelete by remember { mutableStateOf(false) }

  val parsedTimes = times.split(',', ';', ' ').map { it.trim() }.filter { it.isNotEmpty() }
  val timesValid = parsedTimes.all { parseClock(it) != null }
  val everyDays = every.trim().toIntOrNull()?.takeIf { it in 1..365 }
  val startDate = start.toDateOrNull()
  val endDate = end.toDateOrNull()
  val rangeValid = startDate == null || endDate == null || startDate <= endDate
  val valid = name.isNotBlank() && timesValid && everyDays != null && rangeValid

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (initial == null) HealthText.newMedication() else HealthText.editMedication()) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BerillTextField(name, {
          name = it.take(120)
        }, label = { Text(HealthText.name()) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        ChoiceChips(MedicationKind.entries, kind, ::kindLabel, { kind = it })
        BerillTextField(dose, {
          dose = it.take(60)
        }, label = { Text(HealthText.dose()) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        BerillTextField(
          times,
          { times = it.take(120) },
          label = { Text(HealthText.times()) },
          placeholder = { Text("08:00, 20:00") },
          supportingText = { Text(HealthText.timesHint()) },
          isError = !timesValid,
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        BerillTextField(
          every,
          { every = it.filter(Char::isDigit).take(3) },
          label = { Text(HealthText.everyDaysLabel()) },
          isError = everyDays == null,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        DateField(start, { start = it }, HealthText.startDate())
        DateField(end, { end = it }, HealthText.endDate())
        if (!rangeValid)
          Text(
            HealthText.badRange(),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
          )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Switch(checked = active, onCheckedChange = { active = it })
          Text(HealthText.activeLabel())
        }
        BerillTextField(notes, {
          notes = it.take(500)
        }, label = { Text(HealthText.notes()) }, modifier = Modifier.fillMaxWidth())
        if (onDelete != null)
          TextButton(onClick = {
            confirmDelete = true
          }) { Text(UiText.delete(), color = MaterialTheme.colorScheme.error) }
      }
    },
    confirmButton = {
      TextButton(enabled = valid, onClick = {
        onSave(
          Medication(
            name = name.trim(),
            kind = kind,
            dose = dose.trim().ifEmpty { null },
            times = parsedTimes,
            everyDays = everyDays ?: 1,
            start = startDate?.toString() ?: if ((everyDays ?: 1) > 1) today().toString() else null,
            end = endDate?.toString(),
            active = active,
            notes = notes.trim().ifEmpty { null },
          ).let { it.copy(times = it.sortedTimes()) },
        )
      }) { Text(HealthText.save()) }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(UiText.cancel()) } },
  )

  if (confirmDelete && onDelete != null)
    ConfirmDialog(
      HealthText.deleteMedication(),
      HealthText.deleteMedicationText(
        name,
      )(),
      onConfirm = onDelete,
      onDismiss = {
        confirmDelete =
          false
      },
    )
}
