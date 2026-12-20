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
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.ui.minusDays
import dev.akkraizen.berill.api.ui.mondayOfWeek
import dev.akkraizen.berill.api.ui.today
import dev.akkraizen.berill.core.BerillCore
import dev.akkraizen.berill.core.db.BerillDatabase
import dev.akkraizen.berill.plugins.workouts.WorkoutsPlugin
import dev.akkraizen.berill.plugins.workouts.data.Cycle
import dev.akkraizen.berill.plugins.workouts.data.Exercise
import dev.akkraizen.berill.plugins.workouts.data.LoggedExercise
import dev.akkraizen.berill.plugins.workouts.data.LoggedSet
import dev.akkraizen.berill.plugins.workouts.data.Program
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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class WorkoutsTodayRenderTest {
  private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)

  private fun withCycle(block: suspend (PluginContext) -> Unit) = runBlocking(Dispatchers.Main) {
    val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
    BerillDatabase.Schema.create(driver)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    try {
      val core = BerillCore(driver, listOf(WorkoutsPlugin), scope)
      core.appearance.setLanguage("ru")
      val ctx = core.plugins.context(WorkoutsPlugin)
      val days = listOf(
        WorkoutDay("Присед", listOf(Exercise("Присед", 5, "5", 100.0))),
        WorkoutDay("Жим", listOf(Exercise("Жим лёжа", 5, "5", 80.0), Exercise("Тяга", 4, "8", 70.0))),
        WorkoutDay("Тяга", listOf(Exercise("Становая", 3, "5", 120.0))),
      )
      ctx.data.collection(WorkoutsPlugin.CYCLES, Cycle.serializer()).save(
        "c",
        Cycle(title = "Силовой блок", weeks = 8, start = today().mondayOfWeek().toString(), days = days),
      )
      ctx.data.collection(WorkoutsPlugin.LOGS, WorkoutLog.serializer())
        .save(
          "done",
          WorkoutLog(
            date = today().minusDays(2).toString(),
            title = "Присед",
            source = cycleSource("c", 1, 0),
            finished = true,
          ),
        )
      block(ctx)
    } finally {
      scope.cancel()
    }
  }

  private suspend fun render(
    ctx: PluginContext,
    file: String,
    pageId: String = WorkoutsPlugin.PAGE_TODAY,
    height: Int = 900,
  ): List<String> {
    val page = WorkoutsPlugin.pages.first { it.id == pageId }
    val scene = ImageComposeScene(520, height) {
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
          File(System.getProperty("berill.uiEvidenceDir"), file).apply {
            parentFile.mkdirs()
            writeBytes(data.bytes)
          }
        } finally {
          data.close()
        }
      } finally {
        image.close()
      }
      return scene.semanticsOwners.flatMap { nodes(it.rootSemanticsNode) }
        .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text } }
    } finally {
      scene.close()
    }
  }

  @Test fun todayOffersTheNextCycleDay() = withCycle { ctx ->
    assertTrue(WorkoutsPlugin.pages.first().id == WorkoutsPlugin.PAGE_TODAY, "Today is not the first page")
    val texts = render(ctx, "workouts-today-plan.png")
    assertTrue("Жим" in texts, "the next day is not offered: $texts")
    assertTrue("Начать" in texts, "no start button: $texts")
    assertTrue("Эта неделя" in texts, "the week card is missing: $texts")
  }

  @Test fun todayResumesAStartedWorkout() = withCycle { ctx ->
    ctx.data.collection(WorkoutsPlugin.LOGS, WorkoutLog.serializer()).save(
      "now",
      WorkoutLog(
        date = today().toString(),
        title = "Жим",
        source = cycleSource("c", 1, 1),
        exercises = listOf(LoggedExercise("Жим лёжа", List(5) { LoggedSet(80.0, 5, done = it < 2) })),
      ),
    )
    val texts = render(ctx, "workouts-today-progress.png")
    assertTrue("Идёт тренировка" in texts, "the started workout is not shown: $texts")
    assertTrue("Продолжить" in texts, "no resume button: $texts")
  }

  @Test fun programDaysShareColumns() = withCycle { ctx ->
    ctx.data.collection(WorkoutsPlugin.PROGRAMS, Program.serializer()).save(
      "p",
      Program(
        "Фулбади",
        listOf(
          WorkoutDay(
            "День A",
            listOf(
              Exercise("Приседания со штангой", 4, "6", percent = 75.0),
              Exercise("Жим лёжа", 4, "6", percent = 75.0),
              Exercise("Тяга штанги в наклоне", 3, "10", 55.0),
            ),
          ),
          WorkoutDay(
            "День B",
            listOf(
              Exercise("Становая тяга", 3, "5", percent = 80.0),
              Exercise("Жим стоя", 4, "8", 40.0),
              Exercise("Подтягивания", 3, "8"),
            ),
          ),
          WorkoutDay(
            "День C",
            listOf(
              Exercise("Фронтальные приседания", 3, "8", 55.0),
              Exercise("Отжимания на брусьях", 3, "10"),
              Exercise("Планка", 3, durationSeconds = 60, durationPerSet = true),
            ),
          ),
        ),
      ),
    )
    ProgramsTabState.selected = ProgramsTab.PROGRAM
    val texts = render(ctx, "workouts-program-columns.png", WorkoutsPlugin.PAGE_PROGRAM, height = 1000)
    assertTrue("Фронтальные приседания" in texts, "the program days are not shown: $texts")
  }

  @Test fun maxesShowAsTilesAndOfferMissingOnes() = withCycle { ctx ->
    ctx.data.collection(WorkoutsPlugin.PROGRAMS, Program.serializer()).save(
      "p",
      Program(
        "Фулбади",
        listOf(
          WorkoutDay(
            "День A",
            listOf(
              Exercise("Приседания со штангой", 4, "6", percent = 75.0),
              Exercise("Становая тяга", 3, "5", percent = 80.0),
            ),
          ),
        ),
      ),
    )
    ctx.settings.set(
      "maxes",
      JsonObject(
        mapOf(
          "Приседания со штангой" to JsonPrimitive(100.0),
          "Жим лёжа" to JsonPrimitive(82.5),
          "Тяга штанги в наклоне" to JsonPrimitive(70.0),
          "Подтягивания с весом" to JsonPrimitive(20.0),
        ),
      ),
    )
    val texts = render(ctx, "workouts-maxes.png", WorkoutsPlugin.PAGE_CALCULATOR, height = 1400)
    assertTrue("82,5 кг" in texts || "82.5 кг" in texts, "the 1RM tiles are missing: $texts")
    assertTrue("Становая тяга" in texts, "the missing 1RM is not offered: $texts")
  }

  @Test fun finishedWorkoutShowsItsSummaryAndOffersANewMax() = withCycle { ctx ->
    val journal = ctx.data.collection(WorkoutsPlugin.LOGS, WorkoutLog.serializer())
    journal.save(
      "before",
      WorkoutLog(
        date = today().minusDays(7).toString(),
        title = "Жим",
        source = cycleSource("c", 1, 1),
        finished = true,
        exercises = listOf(LoggedExercise("Жим лёжа", List(5) { LoggedSet(75.0, 5, done = true) })),
      ),
    )
    journal.save(
      "now",
      WorkoutLog(
        date = today().toString(),
        title = "Жим",
        source = cycleSource("c", 2, 1),
        finished = true,
        exercises = listOf(LoggedExercise("Жим лёжа", List(5) { LoggedSet(80.0, 5, done = true) })),
      ),
    )
    ctx.settings.set("maxes", JsonObject(mapOf("Жим лёжа" to JsonPrimitive(85.0))))
    val today = render(ctx, "workouts-today-max-update.png")
    assertTrue("Можно обновить 1ПМ" in today, "the 1RM update is not offered on Today: $today")
    assertTrue(today.any { it.startsWith("85 → ") }, "the update does not show old and new values: $today")
    ctx.nav.open("log:now") // WorkoutsPlugin.LOG_ROUTE is internal to the plugin
    val summary = render(ctx, "workouts-summary.png", height = 1400)
    assertTrue("Итог" in summary, "the summary is missing: $summary")
    assertTrue("Новые рекорды" in summary, "the record is missing: $summary")
    assertTrue(summary.none { it.startsWith("Первая такая") }, "the previous workout was not found: $summary")
  }
}
