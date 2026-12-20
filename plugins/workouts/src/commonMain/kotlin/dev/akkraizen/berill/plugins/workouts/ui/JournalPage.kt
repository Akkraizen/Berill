package dev.akkraizen.berill.plugins.workouts.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.EventNote
import androidx.compose.material.icons.outlined.Scale
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import dev.akkraizen.berill.api.ui.animation.AnimatedRoute
import dev.akkraizen.berill.api.ui.cards.SectionCard
import dev.akkraizen.berill.api.ui.dayMonth
import dev.akkraizen.berill.api.ui.display.Fact
import dev.akkraizen.berill.api.ui.display.Facts
import dev.akkraizen.berill.api.ui.display.HealthSummary
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.feedback.EmptyState
import dev.akkraizen.berill.api.ui.interaction.interactive
import dev.akkraizen.berill.api.ui.layout.AnimatedTabs
import dev.akkraizen.berill.api.ui.layout.PluginList
import dev.akkraizen.berill.api.ui.layout.TabsToolbar
import dev.akkraizen.berill.api.ui.toDateOrNull
import dev.akkraizen.berill.plugins.workouts.WorkoutsPlugin
import dev.akkraizen.berill.plugins.workouts.data.WorkoutLog
import dev.akkraizen.berill.plugins.workouts.data.cycles
import dev.akkraizen.berill.plugins.workouts.data.doneSets
import dev.akkraizen.berill.plugins.workouts.data.formatKg
import dev.akkraizen.berill.plugins.workouts.data.logs
import dev.akkraizen.berill.plugins.workouts.data.startWorkout
import dev.akkraizen.berill.plugins.workouts.data.tonnage
import dev.akkraizen.berill.plugins.workouts.data.totalSets
import dev.akkraizen.berill.plugins.workouts.i18n.WorkoutsText
import dev.akkraizen.berill.plugins.workouts.i18n.pluginI18n

@Composable
internal fun JournalPage(ctx: PluginContext) {
  val route by ctx.nav.route.collectAsState()
  AnimatedRoute(route) { r ->
    if (r != null && r.startsWith(WorkoutsPlugin.LOG_ROUTE))
      WorkoutScreen(ctx, r.removePrefix(WorkoutsPlugin.LOG_ROUTE))
    else
      JournalList(ctx)
  }
}

private val newestFirst =
  compareByDescending<Item<WorkoutLog>> { it.value.date }.thenByDescending { it.value.createdAt }

private enum class JournalTab { RECORDS, STATISTICS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JournalList(ctx: PluginContext) {
  val collection = remember(ctx) { logs(ctx) }
  val all by remember(collection) { collection.observe() }.collectAsState(emptyList())
  var selected by rememberSaveable { mutableStateOf(JournalTab.RECORDS) }

  Column(Modifier.fillMaxSize()) {
    TabsToolbar(
      tabs = JournalTab.entries.map { pluginI18n.text("workouts.journal.tab.${it.name}") },
      selected = selected.ordinal,
      onSelect = { selected = JournalTab.entries[it] },
      actions = {
        FilledTonalButton(onClick = { startWorkout(ctx, WorkoutsText.workoutTitle(), null, emptyList()) }) {
          Ic(BerillIcons.Add, size = 18.dp)
          Spacer(Modifier.width(8.dp))
          Text(WorkoutsText.emptyWorkout())
        }
      },
    )
    AnimatedTabs(selected.ordinal, JournalTab.entries.size, {
      selected = JournalTab.entries[it]
    }, Modifier.weight(1f)) { tab ->
      when (JournalTab.entries[tab]) {
        JournalTab.RECORDS -> PluginList {
          val sorted = all.sortedWith(newestFirst)
          if (sorted.isEmpty())
            item {
              SectionCard {
                EmptyState(Icons.Outlined.EventNote, WorkoutsText.noLogs(), actionLabel = WorkoutsText.emptyWorkout()) {
                  startWorkout(ctx, WorkoutsText.workoutTitle(), null, emptyList())
                }
              }
            }
          items(sorted, key = { it.id }) { item ->
            Box(Modifier.animateItem()) { LogRow(item.value) { ctx.nav.open(WorkoutsPlugin.LOG_ROUTE + item.id) } }
          }
        }

        JournalTab.STATISTICS -> {
          val catalog = rememberCatalog(ctx)
          val prefs = rememberWorkoutPrefs(ctx)
          val templates = remember(ctx) { dev.akkraizen.berill.plugins.workouts.data.programs(ctx) }
          val programs by remember(templates) { templates.observe() }.collectAsState(emptyList())
          val cycleCollection = remember(ctx) { cycles(ctx) }
          val cycleItems by remember(cycleCollection) { cycleCollection.observe() }.collectAsState(emptyList())
          val savedPlan = rememberRadarPlan(ctx)
          PluginList {
            item { HealthSummary(ctx) }
            item {
              MuscleBalanceCard(
                all.map {
                  it.value
                },
                catalog.visible + catalog.hidden,
                programs,
                cycleItems,
                savedPlan,
                { setRadarPlan(ctx, it) },
                prefs.maxes,
                prefs.rounding,
              )
            }
            item { WorkoutStatistics(all.map { it.value }) }
          }
        }
      }
    }
  }
}

@Composable
private fun LogRow(log: WorkoutLog, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  Surface(
    color = colors.surfaceContainerHigh,
    shape = MaterialTheme.shapes.large,
    modifier = Modifier.fillMaxWidth().interactive(MaterialTheme.shapes.large, onClick = onClick),
  ) {
    Row(
      Modifier.padding(16.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Column(Modifier.widthIn(min = 72.dp)) {
        Text(log.date.toDateOrNull()?.dayMonth() ?: log.date, style = MaterialTheme.typography.titleSmall)
      }
      Column(Modifier.weight(1f)) {
        Text(log.title.ifBlank { WorkoutsText.workoutTitle() }, style = MaterialTheme.typography.titleMedium)
        Facts(
          listOf(
            Fact(Icons.AutoMirrored.Outlined.ListAlt, WorkoutsText.exercises(log.exercises.size)),
            Fact(Icons.Outlined.TaskAlt, WorkoutsText.setsDone(log.doneSets(), log.totalSets())()),
            Fact(Icons.Outlined.Scale, WorkoutsText.tonnage(formatKg(log.tonnage()))()),
          ),
        )
      }
      // Finished is the usual case: only a workout still in progress is marked.
      if (!log.finished)
        Text(WorkoutsText.inProgress(), style = MaterialTheme.typography.labelLarge, color = colors.tertiary)
    }
  }
}
