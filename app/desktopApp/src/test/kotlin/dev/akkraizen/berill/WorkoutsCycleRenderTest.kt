package dev.akkraizen.berill

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.akkraizen.berill.api.ui.minusDays
import dev.akkraizen.berill.api.ui.mondayOfWeek
import dev.akkraizen.berill.api.ui.today
import dev.akkraizen.berill.core.BerillCore
import dev.akkraizen.berill.core.db.BerillDatabase
import dev.akkraizen.berill.plugins.workouts.WorkoutsPlugin
import dev.akkraizen.berill.plugins.workouts.data.Cycle
import dev.akkraizen.berill.plugins.workouts.data.Exercise
import dev.akkraizen.berill.plugins.workouts.data.ProgramWeek
import dev.akkraizen.berill.plugins.workouts.data.WorkoutDay
import dev.akkraizen.berill.plugins.workouts.data.WorkoutLog
import dev.akkraizen.berill.plugins.workouts.data.cycleSource
import dev.akkraizen.berill.plugins.workouts.ui.ProgramsTab
import dev.akkraizen.berill.plugins.workouts.ui.ProgramsTabState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class WorkoutsCycleRenderTest {
  private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)

  @Test fun cycleCardShowsWeekStrip() = runBlocking(Dispatchers.Main) {
    val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
    BerillDatabase.Schema.create(driver)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val core = BerillCore(driver, listOf(WorkoutsPlugin), scope)
    core.appearance.setLanguage("ru")
    val ctx = core.plugins.context(WorkoutsPlugin)
    val days = listOf(
      WorkoutDay("День 1", listOf(Exercise("Присед", 5, "5", 100.0))),
      WorkoutDay("День 2", listOf(Exercise("Жим", 5, "5", 80.0))),
    )
    ctx.data.collection(WorkoutsPlugin.CYCLES, Cycle.serializer()).save(
      "c",
      Cycle(
        title = "Силовой блок",
        weeks = 8,
        start = today().mondayOfWeek().minusDays(21).toString(),
        days = days,
        deloadLast = true,
        weekPrograms = (5..7).associateWith { ProgramWeek("Пиковая фаза", days) },
      ),
    )
    val logs = ctx.data.collection(WorkoutsPlugin.LOGS, WorkoutLog.serializer())
    // Week 1 fully done, week 2 half done, week 3 missed, week 4 is the current one.
    listOf(1 to 0, 1 to 1, 2 to 0).forEach { (week, day) ->
      logs.save("log-$week-$day", WorkoutLog(source = cycleSource("c", week, day), finished = true))
    }
    ProgramsTabState.selected = ProgramsTab.CYCLE
    val page = WorkoutsPlugin.pages.first { it.id == WorkoutsPlugin.PAGE_PROGRAM }
    val scene = ImageComposeScene(520, 900) {
      MaterialTheme(colorScheme = darkColorScheme()) { Surface(Modifier.fillMaxSize()) { page.content(ctx) } }
    }
    try {
      repeat(12) {
        delay(40)
        scene.render(System.nanoTime()).close()
      }
      val image = scene.render(System.nanoTime())
      try {
        val data = image.encodeToData()!!
        try {
          File(System.getProperty("berill.uiEvidenceDir"), "workouts-cycle-weeks.png").apply {
            parentFile.mkdirs()
            writeBytes(data.bytes)
          }
        } finally {
          data.close()
        }
      } finally {
        image.close()
      }
      val descriptions = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
        .flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
      assertTrue("Неделя 1: выполнена" in descriptions, "week 1 is not shown as done: $descriptions")
      assertTrue("Неделя 2: частично" in descriptions, "week 2 is not shown as partly done")
      assertTrue("Неделя 3: пропущена" in descriptions, "week 3 is not shown as missed")
      assertTrue("Неделя 8: впереди" in descriptions, "week 8 is missing from the strip")
      assertTrue("Недели 5–7: Пиковая фаза" in descriptions, "the program band is missing: $descriptions")
    } finally {
      scene.close()
      scope.cancel()
    }
  }
}
