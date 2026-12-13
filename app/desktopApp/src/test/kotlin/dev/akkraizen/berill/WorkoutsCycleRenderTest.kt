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
import dev.akkraizen.berill.plugins.workouts.data.WorkoutDay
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

  @Test fun cycleCardShowsWeekSlider() = runBlocking(Dispatchers.Main) {
    val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
    BerillDatabase.Schema.create(driver)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val core = BerillCore(driver, listOf(WorkoutsPlugin), scope)
    core.appearance.setLanguage("ru")
    val ctx = core.plugins.context(WorkoutsPlugin)
    ctx.data.collection(WorkoutsPlugin.CYCLES, Cycle.serializer()).save(
      "c",
      Cycle(
        title = "Силовой блок",
        weeks = 8,
        start = today().mondayOfWeek().minusDays(14).toString(),
        days = listOf(WorkoutDay("День 1", listOf(Exercise("Присед", 5, "5", 100.0)))),
        deloadLast = true,
      ),
    )
    val page = WorkoutsPlugin.pages.first { it.id == WorkoutsPlugin.PAGE_CYCLE }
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
          File(System.getProperty("berill.uiEvidenceDir"), "workouts-cycle-slider.png").apply {
            parentFile.mkdirs()
            writeBytes(data.bytes)
          }
        } finally {
          data.close()
        }
      } finally {
        image.close()
      }
      val hasSlider = scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
        .any { it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) != null }
      assertTrue(hasSlider, "week slider is missing")
    } finally {
      scene.close()
      scope.cancel()
    }
  }
}
