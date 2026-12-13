package dev.akkraizen.berill.core.connections

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.i18n.I18n
import dev.akkraizen.berill.api.ui.dayMonth
import dev.akkraizen.berill.api.ui.layout.BoundedList
import dev.akkraizen.berill.api.ui.layout.TwoPane
import dev.akkraizen.berill.api.widgets.WidgetAction
import dev.akkraizen.berill.core.BerillCore
import dev.akkraizen.berill.core.notifications.*
import dev.akkraizen.berill.core.sync.*
import dev.akkraizen.berill.core.ui.settings.SettingsPage
import dev.akkraizen.berill.protocol.SyncRecord
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NotificationDialog(core: BerillCore) {
  val conflicts by core.store.conflicts.state.collectAsState()
  var onlyUnread by remember { mutableStateOf(false) }
  val visible = visibleNotices(core, onlyUnread)
  ConnectionPanel(
    I18n.text("center.title"),
    Icons.Outlined.Notifications,
    { core.notifications.open.value = false },
  ) {
    TextButton(onClick = { core.openSettingsFromCenter("notifications") }) {
      Text(I18n.text("notification.settings"))
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      FilterChip(onlyUnread, { onlyUnread = !onlyUnread }, { Text(I18n.text("center.unread")) })
      TextButton(onClick = core.notifications::readAll) { Text(I18n.text("center.readAll")) }
      TextButton(onClick = core.notifications::clearRead) { Text(I18n.text("center.clearRead")) }
    }
    if (conflicts.isNotEmpty()) {
      FilledTonalButton(onClick = core::openConflictsFromCenter) {
        Text(I18n.text("center.conflictsCount", "count" to conflicts.size))
      }
    }
    LazyColumn(
      Modifier.weight(1f, fill = false),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (visible.isEmpty())
        item { Text(I18n.text(if (onlyUnread) "center.noUnread" else "center.empty")) }
      items(visible, key = { it.id }) { notice -> NoticeCard(core, notice) }
    }
  }
}

@Composable
private fun visibleNotices(core: BerillCore, onlyUnread: Boolean): List<Notice> {
  val notices by core.notifications.state.collectAsState()
  val preferences by core.notificationPreferences.state.collectAsState()
  val activePlugins by core.plugins.enabled.collectAsState()
  val activePluginIds = activePlugins.map { it.id }.toSet()
  return notices.filter { notice ->
    val pluginId = notice.pluginId ?: (notice.open as? WidgetAction.Open)?.pluginId
    preferences.allows(notice.kind, pluginId, notice.reminderEvent) &&
      core.notifications.isVisible(notice, activePluginIds) &&
      (!onlyUnread || !notice.read)
  }
}

@Composable
private fun NoticeCard(core: BerillCore, notice: Notice) {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color =
    if (notice.read) MaterialTheme.colorScheme.surfaceContainerLow
    else MaterialTheme.colorScheme.surfaceContainerHigh,
  ) {
    Column(
      Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(noticeTitle(notice), style = MaterialTheme.typography.titleSmall)
      Text(
        noticeDetail(notice),
        color =
        if (notice.status == NoticeStatus.ERROR) MaterialTheme.colorScheme.error
        else MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(noticeTime(notice), style = MaterialTheme.typography.labelSmall)
      NoticeActions(core, notice)
    }
  }
}

private fun noticeTitle(notice: Notice): String = notice.title
  ?: when {
    notice.operation != null && notice.reason != null ->
      FeatureProblem(notice.operation, notice.reason).title()

    notice.operation != null -> I18n.text("errors.operation.${notice.operation}")

    else -> I18n.text("center.kind.${notice.kind}")
  }

private fun noticeDetail(notice: Notice): String = notice.reason?.let { I18n.text("errors.reason.$it") }
  ?: notice.detail
  ?: I18n.text("center.status.${notice.status}")

private fun noticeTime(notice: Notice): String {
  val time = Instant.fromEpochMilliseconds(notice.at).toLocalDateTime(TimeZone.currentSystemDefault())
  val hour = time.hour.toString().padStart(2, '0')
  val minute = time.minute.toString().padStart(2, '0')
  return "${time.date.dayMonth()} $hour:$minute"
}

@Composable
private fun NoticeActions(core: BerillCore, notice: Notice) {
  Row {
    if (!notice.read) {
      TextButton(onClick = { core.notifications.markRead(notice.id) }) {
        Text(I18n.text("center.markRead"))
      }
    }
    val openTarget: (() -> Unit)? =
      when (notice.kind) {
        NoticeKind.CONFLICT -> core::openConflictsFromCenter
        NoticeKind.UPDATE -> { -> core.openSettingsFromCenter(SettingsPage.Updates.id) }
        NoticeKind.REMINDER -> { -> core.openReminderTarget(notice) }
        NoticeKind.ERROR -> { -> core.openErrorTarget(notice) }
        else -> null
      }
    if (openTarget != null)
      TextButton(onClick = openTarget) { Text(I18n.text("center.view")) }
  }
}

private fun BerillCore.openSettingsFromCenter(page: String) {
  notifications.open.value = false
  nav.openSettings(page)
}

private fun BerillCore.openConflictsFromCenter() {
  notifications.open.value = false
  notifications.conflictsOpen.value = true
}

private fun BerillCore.openReminderTarget(notice: Notice) {
  when (val action = notice.open) {
    is WidgetAction.Open ->
      action.pluginId
        ?.takeIf { id -> plugins.enabled.value.any { it.id == id } }
        ?.let { nav.openPlugin(it, action.route, action.page) }

    is WidgetAction.OpenNote -> nav.openNote(action.noteId)

    else -> Unit
  }
  notifications.markRead(notice.id)
  notifications.open.value = false
}

private fun BerillCore.openErrorTarget(notice: Notice) {
  notifications.open.value = false
  when (notice.operation) {
    FailureOperation.SEARCH -> connections.searchOpen.value = true

    FailureOperation.DAY -> connections.dayOpen.value = true

    FailureOperation.TRASH,
    FailureOperation.RESTORE,
    FailureOperation.DELETE,
    -> connections.trashOpen.value = true

    FailureOperation.HEALTH -> retryInBackground(FailureOperation.HEALTH) { healthImport?.refresh() }

    FailureOperation.REMINDERS ->
      retryInBackground(FailureOperation.REMINDERS) { reminders.refresh(plugins) }

    else -> nav.openSettings("data")
  }
}

private fun BerillCore.retryInBackground(operation: FailureOperation, block: suspend () -> Unit) {
  scope.launch { connections.errors.runSuspending(operation, block) }
}

@Composable
internal fun ConflictsDialog(core: BerillCore) {
  LaunchedEffect(core) { core.editorSessions.flushNow() }
  val conflicts by core.store.conflicts.state.collectAsState()
  var stale by remember { mutableStateOf<String?>(null) }
  var confirm by remember { mutableStateOf<Pair<String, ConflictChoice>?>(null) }
  fun resolve(id: String, choice: ConflictChoice) {
    core.connections.errors.run(FailureOperation.COMMAND) {
      stale = if (core.store.resolveConflict(id, choice)) null else id
    }
  }
  ConnectionPanel(
    I18n.text("center.conflicts"),
    Icons.Outlined.SyncProblem,
    { core.notifications.conflictsOpen.value = false },
  ) {
    Text(I18n.text("center.conflictsHint"), style = MaterialTheme.typography.bodySmall)
    LazyColumn(
      Modifier.weight(1f, fill = false),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      if (conflicts.isEmpty())
        item { Text(I18n.text("center.noConflicts")) }
      items(conflicts, key = { it.id }) { conflict ->
        ConflictCard(
          conflict,
          isStale = stale == conflict.id,
          choose = { choice, deletes ->
            if (deletes)
              confirm = conflict.id to choice
            else
              resolve(conflict.id, choice)
          },
        )
      }
    }
  }
  confirm?.let { (id, choice) ->
    ConfirmDeletionDialog(
      onConfirm = {
        confirm = null
        resolve(id, choice)
      },
      onDismiss = { confirm = null },
    )
  }
}

/** [choose] receives the picked version and whether picking it deletes the record. */
@Composable
private fun ConflictCard(
  conflict: SyncConflict,
  isStale: Boolean,
  choose: (choice: ConflictChoice, deletes: Boolean) -> Unit,
) {
  Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(conflictLabel(conflict.local), style = MaterialTheme.typography.titleSmall)
      Text(
        "${conflict.local.collection} · ${conflict.local.id}",
        style = MaterialTheme.typography.labelSmall,
      )
      if (isStale)
        Text(I18n.text("center.conflictStale"), color = MaterialTheme.colorScheme.error)
      TwoPane(
        breakpoint = 560.dp,
        leftWeight = 1f,
        left = { ConflictSide(conflict, ConflictChoice.LOCAL, conflict.local, choose) },
        right = { ConflictSide(conflict, ConflictChoice.REMOTE, conflict.remote, choose) },
      )
      TextButton(onClick = { choose(ConflictChoice.MERGED, false) }) {
        Text(I18n.text("center.keepCurrent"))
      }
    }
  }
}

@Composable
private fun ConflictSide(
  conflict: SyncConflict,
  choice: ConflictChoice,
  record: SyncRecord,
  choose: (choice: ConflictChoice, deletes: Boolean) -> Unit,
) {
  val fields = if (conflict.deletion) record.fields.keys else conflict.fields.toSet()
  ConflictVersion(choice, record, fields) { choose(choice, record.deleted) }
}

private val CONFLICT_LABEL_FIELDS = listOf("title", "name", "text", "word")
private const val CONFLICT_LABEL_MAX_LENGTH = 120

private fun conflictLabel(record: SyncRecord): String {
  val label =
    CONFLICT_LABEL_FIELDS.firstNotNullOfOrNull { key ->
      (record.fields[key] as? JsonPrimitive)
        ?.takeIf { it.isString }
        ?.content
        ?.takeIf { it.isNotBlank() }
    }
  return label?.take(CONFLICT_LABEL_MAX_LENGTH) ?: record.id
}

@Composable
private fun ConfirmDeletionDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(I18n.text("center.deleteQuestion")) },
    confirmButton = { TextButton(onClick = onConfirm) { Text(I18n.text("ui.save")) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(I18n.text("ui.cancel")) } },
  )
}

@Composable
private fun ConflictVersion(choice: ConflictChoice, record: SyncRecord, fields: Set<String>, choose: () -> Unit) {
  Text(I18n.text("center.choice.$choice"), style = MaterialTheme.typography.titleSmall)
  BoundedList {
    SelectionContainer {
      Text(
        if (record.deleted) I18n.text("center.deleted")
        else
          fields.joinToString("\n\n") { key ->
            "$key:\n" +
              (
                (record.fields[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
                  ?: record.fields[key].toString()
                )
          },
      )
    }
  }
  TextButton(onClick = choose) { Text(I18n.text("center.useVersion")) }
}
