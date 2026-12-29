package dev.akkraizen.berill.core.connections

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.akkraizen.berill.api.DayEntry
import dev.akkraizen.berill.api.RawRecord
import dev.akkraizen.berill.api.i18n.I18n
import dev.akkraizen.berill.api.label
import dev.akkraizen.berill.api.ui.dayMonth
import dev.akkraizen.berill.api.ui.today
import dev.akkraizen.berill.core.BerillCore
import dev.akkraizen.berill.core.data.TRASH_KEEP_DAYS
import dev.akkraizen.berill.core.log.AppLog
import dev.akkraizen.berill.core.notes.*
import dev.akkraizen.berill.core.widgets.MOOD_EMOJI
import dev.akkraizen.berill.core.widgets.WidgetText
import dev.akkraizen.berill.core.widgets.journalMood
import dev.akkraizen.berill.protocol.SyncRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.*
import kotlin.time.Clock

@Composable
internal fun ConnectionPanel(
  title: String,
  icon: ImageVector,
  close: () -> Unit,
  content: @Composable ColumnScope.() -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Surface(
      Modifier.padding(16.dp).widthIn(max = 720.dp).fillMaxWidth().heightIn(max = 720.dp),
      shape = RoundedCornerShape(32.dp),
      color = colors.surfaceContainer,
    ) {
      Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.secondaryContainer,
            contentColor = colors.onSecondaryContainer,
          ) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(26.dp)) }
          }
          Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
          IconButton(
            onClick = close,
            colors = IconButtonDefaults.iconButtonColors(contentColor = colors.onSurfaceVariant),
          ) {
            Icon(Icons.Outlined.Close, ConnectionsText.close())
          }
        }
        content()
      }
    }
  }
}

@Composable
internal fun TrashDialog(core: BerillCore, close: () -> Unit) {
  var deleted by remember { mutableStateOf(emptyList<SyncRecord>()) }
  var revision by remember { mutableIntStateOf(0) }
  var loadError by remember { mutableStateOf<String?>(null) }
  var pending by remember { mutableStateOf<List<SyncRecord>?>(null) }
  var clearAll by remember { mutableStateOf(false) }
  LaunchedEffect(revision) {
    core.store.changes.onStart { emit(Unit) }.conflate().collect {
      try {
        deleted = withContext(Dispatchers.Default) { core.store.deletedRecords() }
        loadError = null
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        AppLog.error("trash", "load", e)
        loadError = failureMessage(e)
      }
    }
  }
  val scope = rememberCoroutineScope()

  /** Changes the trash off the UI thread and shows what is left in it. */
  fun change(operation: FailureOperation, block: () -> Unit) {
    scope.launch {
      core.connections.errors.runSuspending(operation) {
        deleted = withContext(NonCancellable + Dispatchers.Default) {
          block()
          core.store.deletedRecords()
        }
      }
    }
  }
  ConnectionPanel(ConnectionsText.trash(), Icons.Outlined.DeleteOutline, close) {
    loadError?.let { FeatureErrorNotice(it) { revision++ } }
    if (deleted.isEmpty() && loadError == null) {
      EmptyTrash()
      return@ConnectionPanel
    }
    TrashHeader(
      count = deleted.size,
      onClear = {
        clearAll = true
        pending = deleted.toList()
      },
    )
    LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      items(deleted, key = { it.collection + "/" + it.id }) { record ->
        TrashItem(
          core,
          record,
          onDelete = {
            clearAll = false
            pending = listOf(record)
          },
          onRestore = { change(FailureOperation.RESTORE) { core.store.restore(record.collection, record.id) } },
        )
      }
    }
  }
  pending?.let { batch ->
    ConfirmPurgeDialog(
      clearAll,
      onConfirm = {
        pending = null
        change(FailureOperation.DELETE) { core.store.purgeDeleted(batch) }
      },
      onDismiss = { pending = null },
    )
  }
}

@Composable
private fun EmptyTrash() {
  val colors = MaterialTheme.colorScheme
  Column(
    Modifier.fillMaxWidth().padding(vertical = 40.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Icon(Icons.Outlined.DeleteOutline, null, Modifier.size(48.dp), tint = colors.onSurfaceVariant)
    Text(ConnectionsText.trashEmpty(), style = MaterialTheme.typography.titleMedium)
    Text(ConnectionsText.trashEmptyHint(), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
  }
}

@Composable
private fun TrashHeader(count: Int, onClear: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
      Text(count.toString(), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
      Text(
        ConnectionsText.trashKeep(TRASH_KEEP_DAYS)(),
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant,
      )
    }
    TextButton(onClick = onClear, colors = ButtonDefaults.textButtonColors(contentColor = colors.error)) {
      Icon(Icons.Outlined.DeleteSweep, null, Modifier.size(20.dp))
      Spacer(Modifier.width(8.dp))
      Text(ConnectionsText.clearTrash())
    }
  }
}

private val TRASH_ITEM_COMPACT_WIDTH = 480.dp
private const val MILLIS_PER_DAY = 24L * 60 * 60 * 1000

@Composable
private fun TrashItem(core: BerillCore, record: SyncRecord, onDelete: () -> Unit, onRestore: () -> Unit) {
  Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
    BoxWithConstraints {
      val compact = maxWidth < TRASH_ITEM_COMPACT_WIDTH
      Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            RawRecord(record.id, record.fields).label(),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            trashItemDetail(core, record),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (compact)
          CompactTrashActions(onDelete, onRestore)
        else
          WideTrashActions(onDelete, onRestore)
      }
    }
  }
}

/** Where the record came from and how many days it stays in the trash. */
private fun trashItemDetail(core: BerillCore, record: SyncRecord): String {
  val owner = core.collections.owner(record.collection)?.title ?: ConnectionsText.notes()
  val daysLeft =
    core.store.deletedMillis(record)?.let { deletedAt ->
      val daysInTrash = ((Clock.System.now().toEpochMilliseconds() - deletedAt) / MILLIS_PER_DAY).toInt()
      (TRASH_KEEP_DAYS - daysInTrash).coerceAtLeast(0)
    }
  return listOfNotNull(owner, daysLeft?.let { ConnectionsText.trashDaysLeft(it)() }).joinToString(" · ")
}

@Composable
private fun CompactTrashActions(onDelete: () -> Unit, onRestore: () -> Unit) {
  IconButton(
    onClick = onDelete,
    colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.error),
  ) {
    Icon(Icons.Outlined.DeleteForever, ConnectionsText.deleteForever(), Modifier.size(20.dp))
  }
  FilledTonalIconButton(onClick = onRestore) {
    Icon(Icons.Outlined.Restore, ConnectionsText.restore(), Modifier.size(20.dp))
  }
}

@Composable
private fun WideTrashActions(onDelete: () -> Unit, onRestore: () -> Unit) {
  TextButton(
    onClick = onDelete,
    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
  ) {
    Icon(Icons.Outlined.DeleteForever, null, Modifier.size(20.dp))
    Spacer(Modifier.width(6.dp))
    Text(ConnectionsText.deleteForever())
  }
  FilledTonalButton(onClick = onRestore) {
    Icon(Icons.Outlined.Restore, null, Modifier.size(20.dp))
    Spacer(Modifier.width(6.dp))
    Text(ConnectionsText.restore())
  }
}

@Composable
private fun ConfirmPurgeDialog(clearAll: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
  val error = MaterialTheme.colorScheme.error
  AlertDialog(
    onDismissRequest = onDismiss,
    icon = { Icon(Icons.Outlined.DeleteForever, null, tint = error) },
    title = { Text(if (clearAll) ConnectionsText.clearTrashTitle() else ConnectionsText.deleteTrashTitle()) },
    text = { Text(if (clearAll) ConnectionsText.clearTrashBody() else ConnectionsText.deleteTrashBody()) },
    confirmButton = {
      TextButton(onClick = onConfirm, colors = ButtonDefaults.textButtonColors(contentColor = error)) {
        Text(if (clearAll) ConnectionsText.clearTrash() else ConnectionsText.deleteForever())
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(ConnectionsText.cancel()) } },
  )
}

@Composable
internal fun DayDialog(core: BerillCore, close: () -> Unit) {
  var date by remember { mutableStateOf(today()) }
  var entries by remember { mutableStateOf(emptyList<DayEntry>()) }
  var revision by remember { mutableIntStateOf(0) }
  var loadError by remember { mutableStateOf<String?>(null) }
  val partial by core.connections.dayPartial.collectAsState()
  val enabledPlugins by core.plugins.enabled.collectAsState()
  LaunchedEffect(date, revision, enabledPlugins) {
    entries = emptyList()
    loadError = null
    // Every autosaved keystroke emits a change: collapse bursts and read all plugin sources off the UI thread.
    core.store.changes.onStart { emit(Unit) }.conflate().collect {
      try {
        entries = withContext(Dispatchers.Default) { core.connections.day(date) }
        loadError = null
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        AppLog.error("day", "load", e)
        loadError = failureMessage(e)
      }
      delay(REFRESH_GAP_MILLIS)
    }
  }
  val noteBody = rememberDailyNoteBody(core, date)

  /** Runs a navigation command and closes the panel when it succeeded. */
  fun openAndClose(command: () -> Unit) {
    if (core.connections.errors.run(FailureOperation.COMMAND, command))
      close()
  }
  ConnectionPanel(ConnectionsText.day(), Icons.Outlined.Today, close) {
    if (loadError != null || partial)
      FeatureErrorNotice(loadError ?: I18n.text("errors.partial")) { revision++ }
    DaySwitcher(date, onDateChange = { date = it })
    FilledTonalButton(
      onClick = { openAndClose { core.nav.openNote(core.dailyNotes.ensure(date)) } },
      modifier = Modifier.fillMaxWidth(),
    ) {
      Icon(Icons.Outlined.EditNote, null, Modifier.size(22.dp))
      Spacer(Modifier.width(8.dp))
      Text(ConnectionsText.dayNote())
    }
    MoodRow(noteBody?.let(::journalMood)) { value ->
      core.connections.errors.run(FailureOperation.COMMAND) { core.dailyNotes.setMood(date, value) }
    }
    LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      noteBody?.takeIf { it.isNotBlank() }?.let { body -> item { DayNotePreview(body) } }
      items(entries, key = { it.id }) { entry -> DayEntryCard(entry, onClick = { openAndClose { entry.open() } }) }
      if (entries.isEmpty() && loadError == null && !partial)
        item { EmptyDayHint() }
    }
  }
}

/** Body of the daily note for [date], or null when there is none. */
@Composable
private fun rememberDailyNoteBody(core: BerillCore, date: LocalDate): String? {
  val notes by remember {
    core.notes.observe().catch { error ->
      if (error !is Exception || error is CancellationException)
        throw error
      core.connections.errors.report(FailureOperation.DAY, error)
      emit(emptyList())
    }
  }.collectAsState(emptyList())
  val noteId = core.dailyNotes.id(date)
  return notes.firstOrNull { it.id == noteId }?.value?.body
}

@Composable
private fun DaySwitcher(date: LocalDate, onDateChange: (LocalDate) -> Unit) {
  val colors = MaterialTheme.colorScheme
  Surface(
    shape = RoundedCornerShape(24.dp),
    color = colors.secondaryContainer,
    contentColor = colors.onSecondaryContainer,
  ) {
    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
      IconButton(onClick = { onDateChange(date.minus(1, DateTimeUnit.DAY)) }) {
        Icon(
          Icons.AutoMirrored.Filled.KeyboardArrowLeft,
          ConnectionsText.previousDay(),
          tint = colors.onSecondaryContainer,
        )
      }
      TextButton(
        onClick = { onDateChange(today()) },
        modifier = Modifier.weight(1f),
        colors = ButtonDefaults.textButtonColors(contentColor = colors.onSecondaryContainer),
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(date.dayMonth(), style = MaterialTheme.typography.titleMedium)
          Text(
            if (date == today()) ConnectionsText.today() else date.year.toString(),
            style = MaterialTheme.typography.labelSmall,
          )
        }
      }
      IconButton(onClick = { onDateChange(date.plus(1, DateTimeUnit.DAY)) }) {
        Icon(
          Icons.AutoMirrored.Filled.KeyboardArrowRight,
          ConnectionsText.nextDay(),
          tint = colors.onSecondaryContainer,
        )
      }
    }
  }
}

private const val DAY_NOTE_PREVIEW_LENGTH = 400

@Composable
private fun DayNotePreview(body: String) {
  Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
    Text(
      body.take(DAY_NOTE_PREVIEW_LENGTH),
      Modifier.fillMaxWidth().padding(16.dp),
      style = MaterialTheme.typography.bodyMedium,
    )
  }
}

@Composable
private fun DayEntryCard(entry: DayEntry, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = colors.surfaceContainerHigh) {
    Row(
      Modifier.fillMaxWidth().padding(16.dp),
      horizontalArrangement = Arrangement.spacedBy(14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(Icons.Outlined.EventNote, null, Modifier.size(24.dp), tint = colors.primary)
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(entry.title, style = MaterialTheme.typography.titleSmall)
        Text(entry.detail, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
      }
    }
  }
}

@Composable
private fun EmptyDayHint() {
  Text(
    ConnectionsText.dayEmpty(),
    Modifier.fillMaxWidth().padding(vertical = 24.dp),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

/** Mood of the selected day, stored as the first line of its daily note (like the journal widget). */
@Composable
private fun MoodRow(selected: Int?, onSelect: (Int) -> Unit) {
  val labels = WidgetText.moods
  Row(
    Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(ConnectionsText.mood(), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
    MOOD_EMOJI.forEachIndexed { index, emoji ->
      FilterChip(
        selected = selected == index,
        onClick = { onSelect(index) },
        label = { Text(emoji, style = MaterialTheme.typography.titleMedium) },
        modifier = Modifier.semantics { contentDescription = labels.getOrNull(index).orEmpty() },
      )
    }
  }
}

/** Shortest gap between two reloads of the Day panel while changes keep coming. */
private const val REFRESH_GAP_MILLIS = 300L
