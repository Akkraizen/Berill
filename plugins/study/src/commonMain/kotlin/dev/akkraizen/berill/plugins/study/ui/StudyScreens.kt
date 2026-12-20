package dev.akkraizen.berill.plugins.study.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddTask
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.Item
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.ui.BerillIcons
import dev.akkraizen.berill.api.ui.UiText
import dev.akkraizen.berill.api.ui.animation.BerillMotion
import dev.akkraizen.berill.api.ui.cards.SectionCard
import dev.akkraizen.berill.api.ui.deadlineInfo
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.feedback.EmptyHint
import dev.akkraizen.berill.api.ui.feedback.color
import dev.akkraizen.berill.api.ui.fields.DateTextField
import dev.akkraizen.berill.api.ui.interaction.BerillTextField
import dev.akkraizen.berill.api.ui.interaction.RowSwipeAction
import dev.akkraizen.berill.api.ui.interaction.SwipeActions
import dev.akkraizen.berill.api.ui.interaction.interactive
import dev.akkraizen.berill.api.ui.layout.CardGrid
import dev.akkraizen.berill.api.ui.layout.FieldsRow
import dev.akkraizen.berill.api.ui.layout.ListLayout
import dev.akkraizen.berill.api.ui.layout.ListLayoutKey
import dev.akkraizen.berill.api.ui.layout.ListLayoutSwitcher
import dev.akkraizen.berill.api.ui.layout.PluginList
import dev.akkraizen.berill.api.ui.layout.TAB_STATISTICS
import dev.akkraizen.berill.api.ui.layout.TabbedPluginList
import dev.akkraizen.berill.api.ui.layout.TwoPane
import dev.akkraizen.berill.api.ui.layout.rememberListLayout
import dev.akkraizen.berill.api.ui.plusDays
import dev.akkraizen.berill.api.ui.selection.DropdownField
import dev.akkraizen.berill.api.ui.state.rememberDraft
import dev.akkraizen.berill.api.ui.toDateOrNull
import dev.akkraizen.berill.api.ui.today
import dev.akkraizen.berill.plugins.study.StudyPlugin
import dev.akkraizen.berill.plugins.study.data.SUBMITTED
import dev.akkraizen.berill.plugins.study.data.StudyTask
import dev.akkraizen.berill.plugins.study.data.Subject
import dev.akkraizen.berill.plugins.study.data.SubjectControl
import dev.akkraizen.berill.plugins.study.data.TODO
import dev.akkraizen.berill.plugins.study.data.activeSorted
import dev.akkraizen.berill.plugins.study.data.nextStatus
import dev.akkraizen.berill.plugins.study.data.rememberTaskTypes
import dev.akkraizen.berill.plugins.study.data.subjects
import dev.akkraizen.berill.plugins.study.data.tasks
import dev.akkraizen.berill.plugins.study.i18n.StudyText

internal val NO_SUBJECT: String
  get() = StudyText.noSubject()

internal val STUDY_LAYOUT = ListLayoutKey("listLayout", listOf(ListLayout.ROWS, ListLayout.CARDS), ListLayout.ROWS)

@Composable
internal fun StudyScreen(ctx: PluginContext) {
  val taskCollection = remember(ctx) { tasks(ctx) }
  val subjectCollection = remember(ctx) { subjects(ctx) }
  val allTasks by remember(taskCollection) { taskCollection.observe() }.collectAsState(emptyList())
  val allSubjects by
    remember(subjectCollection) { subjectCollection.observe() }.collectAsState(emptyList())
  var filter by rememberSaveable { mutableStateOf<String?>(null) }
  val taskTypes = rememberTaskTypes(ctx)
  var showDone by rememberSaveable { mutableStateOf(false) }
  var addingSubject by remember { mutableStateOf(false) }
  val layout = rememberListLayout(ctx, STUDY_LAYOUT)

  val subjectsSorted = allSubjects.sortedWith(
    compareByDescending<Item<Subject>> { it.value.isExam }
      .thenBy { it.value.title.lowercase() },
  )
  val shownTasks = if (filter == null) allTasks else allTasks.filter { it.value.subject == filter }
  val active = activeSorted(shownTasks)
  val done = shownTasks
    .filter { it.value.normalizedStatus == SUBMITTED }
    .sortedByDescending { it.value.deadline ?: "" }

  fun cycle(item: Item<StudyTask>) {
    val current = taskCollection.get(item.id) ?: return
    taskCollection.save(item.id, current.copy(status = nextStatus(current.normalizedStatus)))
  }

  val actions = TaskActions(
    cycle = ::cycle,
    open = { item -> ctx.nav.open(StudyPlugin.TASK_ROUTE + item.id) },
    submit = { item -> taskCollection.get(item.id)?.let { taskCollection.save(item.id, it.copy(status = SUBMITTED)) } },
    delete = { item -> taskCollection.delete(item.id) },
  )

  TabbedPluginList { tab ->
    if (tab == TAB_STATISTICS) {
      item { StudyStatistics(shownTasks.map { it.value }) }
      return@TabbedPluginList
    }
    item {
      TwoPane(
        left = {
          DeadlinesCard(
            filter,
            onClearFilter = { filter = null },
            switcher = { ListLayoutSwitcher(ctx, STUDY_LAYOUT) },
            cards = layout == ListLayout.CARDS,
            active = active,
            done = done,
            showDone = showDone,
            onToggleDone = { showDone = !showDone },
            actions = actions,
          )
        },
        right = {
          SectionCard(StudyText.newTask(), Icons.Outlined.AddTask) {
            NewTaskForm(subjectsSorted.map { it.value.title }, taskTypes, filter) { task ->
              taskCollection.save(ctx.data.newId(), task)
            }
          }
          SubjectsCard(
            subjects = subjectsSorted,
            tasks = allTasks,
            filter = filter,
            onToggleFilter = { name -> filter = if (filter == name) null else name },
            onOpen = { item -> ctx.nav.open(StudyPlugin.SUBJECT_ROUTE + item.id) },
            onAdd = { addingSubject = true },
          )
        },
      )
    }
  }

  if (addingSubject)
    NewSubjectDialog(
      onDismiss = { addingSubject = false },
      onAdd = { name ->
        val id = ctx.data.newId()
        subjectCollection.save(id, Subject(title = name, control = SubjectControl.CREDIT.wire))
        addingSubject = false
        ctx.nav.open(StudyPlugin.SUBJECT_ROUTE + id)
      },
    )
}

@Composable
private fun TaskTile(item: Item<StudyTask>, modifier: Modifier, onCycle: () -> Unit, onOpen: () -> Unit) {
  val t = item.value
  val info = deadlineInfo(t.deadline.toDateOrNull())
  val tone = info.tone.color()
  Surface(
    modifier.interactive(MaterialTheme.shapes.large, onClick = onOpen),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
  ) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
          info.label,
          style = MaterialTheme.typography.titleMedium,
          color = tone,
          modifier = Modifier.weight(1f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        IconButton(onClick = onCycle) {
          Icon(
            statusIcon(t.normalizedStatus),
            contentDescription = StudyText.statusDescription(t.normalizedStatus)(),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      Text(t.shortTitle, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
      val sub = listOfNotNull(
        t.subject,
        t.type,
        t.normalizedStatus.takeIf {
          it != TODO
        }?.let { StudyText.statusLabel(it) },
      ).joinToString(" · ")
      if (sub.isNotEmpty())
        Text(
          sub,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
    }
  }
}

@Composable
internal fun TaskRow(item: Item<StudyTask>, onCycle: () -> Unit, onOpen: () -> Unit) {
  val t = item.value
  val submitted = t.normalizedStatus == SUBMITTED
  Row(
    Modifier.fillMaxWidth().alpha(if (submitted) 0.6f else 1f),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconButton(onClick = onCycle) {
      Icon(
        statusIcon(t.normalizedStatus),
        contentDescription = StudyText.statusDescription(t.normalizedStatus)(),
        tint = if (submitted)
          MaterialTheme.colorScheme.primary
        else
          MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Column(Modifier.weight(1f).interactive(bleed = 6.dp, onClick = onOpen)) {
      Text(
        t.shortTitle,
        style = MaterialTheme.typography.bodyLarge,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      val sub =
        listOfNotNull(
          t.subject,
          t.type,
          t.normalizedStatus.takeIf { it != TODO }?.let { StudyText.statusLabel(it) },
        )
          .joinToString(" · ")
      if (sub.isNotEmpty())
        Text(
          sub,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (submitted) {
      Text(
        t.grade?.let { StudyText.grade(it)() } ?: StudyText.submittedShort(),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
      )
    } else {
      val info = deadlineInfo(t.deadline.toDateOrNull())
      Text(info.label, style = MaterialTheme.typography.labelLarge, color = info.tone.color())
    }
  }
}

@Composable
private fun NewTaskForm(subjects: List<String>, types: List<String>, preselected: String?, onAdd: (StudyTask) -> Unit) {
  var title by rememberDraft("study/new-task/title")
  var subject by
    rememberSaveable(preselected, subjects.isEmpty()) {
      mutableStateOf(preselected ?: subjects.firstOrNull())
    }
  var type by rememberSaveable { mutableStateOf(types.firstOrNull() ?: StudyText.otherType()) }
  if (type !in types)
    type = types.firstOrNull() ?: StudyText.otherType()
  var deadline by rememberDraft("study/new-task/deadline", today().plusDays(7).toString())
  var error by remember { mutableStateOf<String?>(null) }
  fun submit() {
    val name = title.trim()
    if (name.isEmpty()) {
      error = StudyText.enterTaskName()
      return
    }
    onAdd(
      StudyTask(
        title = if (subject != null) "$subject — $name" else name,
        subject = subject,
        type = type,
        deadline = deadline.toDateOrNull()?.toString(),
      ),
    )
    title = ""
    deadline = today().plusDays(7).toString()
  }

  BerillTextField(
    title,
    {
      title = it
      error = null
    },
    label = { Text(StudyText.whatToDo(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
    singleLine = true,
    modifier = Modifier.fillMaxWidth(),
    onSubmit = { submit() },
  )
  DropdownField(
    StudyText.subject(),
    listOf(NO_SUBJECT) + subjects,
    subject ?: NO_SUBJECT,
    { it },
    { subject = it.takeIf { s -> s != NO_SUBJECT } },
    Modifier.fillMaxWidth(),
  )
  FieldsRow(minItemWidth = 170.dp) {
    DropdownField(StudyText.type(), types, type, { it }, { type = it })
    DateTextField(deadline, { deadline = it }, StudyText.deadline(), onSubmit = { submit() })
  }
  error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
  Button(onClick = { submit() }) { Text(StudyText.add()) }
}

@Composable
internal fun Badge(text: String, muted: Boolean = false) {
  Surface(
    shape = MaterialTheme.shapes.small,
    color = if (muted)
      MaterialTheme.colorScheme.surfaceContainerHighest
    else
      MaterialTheme.colorScheme.primaryContainer,
  ) {
    Text(
      text,
      style = MaterialTheme.typography.labelSmall,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
    )
  }
}

/** What can be done with a task from the deadlines list. */
private class TaskActions(
  val cycle: (Item<StudyTask>) -> Unit,
  val open: (Item<StudyTask>) -> Unit,
  val submit: (Item<StudyTask>) -> Unit,
  val delete: (Item<StudyTask>) -> Unit,
)

/** Open tasks as cards or swipeable rows, with submitted ones folded below. */
@Composable
private fun DeadlinesCard(
  filter: String?,
  onClearFilter: () -> Unit,
  switcher: @Composable () -> Unit,
  cards: Boolean,
  active: List<Item<StudyTask>>,
  done: List<Item<StudyTask>>,
  showDone: Boolean,
  onToggleDone: () -> Unit,
  actions: TaskActions,
) {
  SectionCard(
    StudyText.deadlines() + (filter?.let { " · $it" } ?: ""),
    Icons.Outlined.Alarm,
    trailing = {
      Row(verticalAlignment = Alignment.CenterVertically) {
        if (filter != null)
          TextButton(onClick = onClearFilter) {
            Ic(BerillIcons.Close, size = 18.dp)
            Spacer(Modifier.width(6.dp))
            Text(StudyText.allSubjects())
          }
        switcher()
      }
    },
  ) {
    if (active.isEmpty())
      EmptyHint(StudyText.noActiveTasks())
    if (cards)
      CardGrid(active, minCardWidth = 190.dp, maxColumns = 3, spacing = 10.dp) { item, modifier ->
        TaskTile(item, modifier, onCycle = { actions.cycle(item) }, onOpen = { actions.open(item) })
      }
    else
      active.forEach { item -> SwipeableTaskRow(item, actions) }
    if (done.isEmpty())
      return@SectionCard
    val arrow by animateFloatAsState(if (showDone) 180f else 0f, BerillMotion.spatial(), label = "submitted")
    TextButton(onClick = onToggleDone) {
      Ic(Icons.Outlined.ExpandMore, size = 18.dp, modifier = Modifier.rotate(arrow))
      Spacer(Modifier.width(6.dp))
      Text(StudyText.submittedCount(done.size)())
    }
    AnimatedVisibility(
      showDone,
      enter = expandVertically(BerillMotion.spatial(), expandFrom = Alignment.Top) + fadeIn(BerillMotion.slowEffects()),
      exit = shrinkVertically(BerillMotion.spatial(), shrinkTowards = Alignment.Top) + fadeOut(BerillMotion.effects()),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        done.forEach { item -> TaskRow(item, onCycle = { actions.cycle(item) }, onOpen = { actions.open(item) }) }
      }
    }
  }
}

/** Swiping a task to the end submits it, to the start deletes it. */
@Composable
private fun SwipeableTaskRow(item: Item<StudyTask>, actions: TaskActions) {
  SwipeActions(
    start = RowSwipeAction(StudyText.statusLabel(SUBMITTED), Icons.Outlined.TaskAlt) { actions.submit(item) },
    end = RowSwipeAction(UiText.bulkDelete(), BerillIcons.Delete, destructive = true) { actions.delete(item) },
  ) {
    TaskRow(item, onCycle = { actions.cycle(item) }, onOpen = { actions.open(item) })
  }
}
