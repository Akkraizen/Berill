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
import androidx.compose.ui.unit.Density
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
import kotlin.test.assertEquals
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

  @Test fun longCycleNamesShortProgramsInTheLegend() = runBlocking(Dispatchers.Main) {
    val days = listOf(WorkoutDay("День 1", listOf(Exercise("Присед", 5, "5", 100.0))))
    val base = ProgramWeek("Базовая сила", days)
    val deload = ProgramWeek("Разгрузка", days)
    val peak = ProgramWeek("Пиковая фаза", days)
    // Fractional densities make cell widths that do not divide into whole pixels.
    for ((width, density) in listOf(400 to 1f, 900 to 1f, 830 to 1.25f, 1290 to 1.5f)) {
      val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
      BerillDatabase.Schema.create(driver)
      val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
      val core = BerillCore(driver, listOf(WorkoutsPlugin), scope)
      core.appearance.setLanguage("ru")
      val ctx = core.plugins.context(WorkoutsPlugin)
      ctx.data.collection(WorkoutsPlugin.CYCLES, Cycle.serializer()).save(
        "c",
        Cycle(
          title = "Длинный цикл",
          weeks = 13,
          start = today().mondayOfWeek().toString(),
          days = days,
          weekPrograms = (1..6).associateWith { base } + (8..12).associateWith { peak } +
            mapOf(7 to deload, 13 to deload),
        ),
      )
      ProgramsTabState.selected = ProgramsTab.CYCLE
      val page = WorkoutsPlugin.pages.first { it.id == WorkoutsPlugin.PAGE_PROGRAM }
      val scene = ImageComposeScene(width, 700, Density(density)) {
        MaterialTheme(colorScheme = darkColorScheme()) { Surface(Modifier.fillMaxSize()) { page.content(ctx) } }
      }
      try {
        repeat(12) {
          delay(40)
          scene.render(System.nanoTime()).close()
        }
        scene.render(System.nanoTime()).use { image ->
          image.encodeToData()!!.use { data ->
            File(System.getProperty("berill.uiEvidenceDir"), "workouts-cycle-13-weeks-$width.png").apply {
              parentFile.mkdirs()
              writeBytes(data.bytes)
            }
          }
        }
        val all = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
        val descriptions = all.flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
        val texts = all.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
        assertTrue("Недели 1–6: Базовая сила" in descriptions, "no band at $width: $descriptions")
        assertTrue("Неделя 7: Разгрузка" in descriptions, "no short band at $width: $descriptions")
        assertTrue("Базовая сила" in texts, "the long program is not named at $width: $texts")
        assertTrue("Разгрузка (7, 13)" in texts, "the short program is not in the legend at $width: $texts")
        fun edges(description: String) = all.first {
          description in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }.let { it.positionInRoot.x to it.positionInRoot.x + it.size.width }
        listOf(
          "Недели 1–6: Базовая сила" to 1..6,
          "Недели 8–12: Пиковая фаза" to 8..12,
          "Неделя 13: Разгрузка" to 13..13,
        )
          .forEach { (band, weeks) ->
            val cells = edges("Неделя ${weeks.first}: впереди").first to edges("Неделя ${weeks.last}: впереди").second
            assertEquals(cells, edges(band), "$band is off its weeks at $width, density $density")
          }
      } finally {
        scene.close()
        scope.cancel()
      }
    }
  }
}
