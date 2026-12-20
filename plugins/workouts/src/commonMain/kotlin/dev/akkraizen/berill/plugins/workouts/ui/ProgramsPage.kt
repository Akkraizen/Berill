package dev.akkraizen.berill.plugins.workouts.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.ui.animation.AnimatedRoute
import dev.akkraizen.berill.api.ui.layout.AnimatedTabs
import dev.akkraizen.berill.api.ui.layout.TabsToolbar
import dev.akkraizen.berill.plugins.workouts.WorkoutsPlugin
import dev.akkraizen.berill.plugins.workouts.i18n.WorkoutsText

enum class ProgramsTab { PROGRAM, CYCLE }

/**
 * The tab the programs page shows. It lives outside the page so a link elsewhere (the Today page)
 * can open the cycle tab, and so the page comes back on the tab it was left on.
 */
object ProgramsTabState {
  var selected by mutableStateOf(ProgramsTab.PROGRAM)
}

/** Opens the programs page on [tab]. */
internal fun openProgramsTab(ctx: PluginContext, tab: ProgramsTab) {
  ProgramsTabState.selected = tab
  ctx.nav.openPlugin(WorkoutsPlugin.id, page = WorkoutsPlugin.PAGE_PROGRAM)
}

/** Day templates and the cycles built from them: one page, a tab each. */
@Composable
internal fun ProgramsPage(ctx: PluginContext) {
  val route by ctx.nav.route.collectAsState()
  AnimatedRoute(route) { r ->
    when {
      r != null && r.startsWith(WorkoutsPlugin.PROGRAM_ROUTE) ->
        ProgramEditor(ctx, r.removePrefix(WorkoutsPlugin.PROGRAM_ROUTE))

      r != null && r.startsWith(WorkoutsPlugin.CYCLE_ROUTE) ->
        CycleEditor(ctx, r.removePrefix(WorkoutsPlugin.CYCLE_ROUTE))

      else -> ProgramTabs(ctx)
    }
  }
}

@Composable
private fun ProgramTabs(ctx: PluginContext) {
  val selected = ProgramsTabState.selected
  Column(Modifier.fillMaxSize()) {
    TabsToolbar(
      tabs = listOf(WorkoutsText.pageProgram(), WorkoutsText.pageCycle()),
      selected = selected.ordinal,
      onSelect = { ProgramsTabState.selected = ProgramsTab.entries[it] },
    )
    AnimatedTabs(
      selected.ordinal,
      ProgramsTab.entries.size,
      { ProgramsTabState.selected = ProgramsTab.entries[it] },
      Modifier.fillMaxWidth().weight(1f),
    ) { tab ->
      when (ProgramsTab.entries[tab]) {
        ProgramsTab.PROGRAM -> ProgramList(ctx)
        ProgramsTab.CYCLE -> CycleList(ctx)
      }
    }
  }
}
