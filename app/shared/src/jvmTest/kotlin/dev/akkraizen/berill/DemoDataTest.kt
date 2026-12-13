package dev.akkraizen.berill

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.akkraizen.berill.core.BerillCore
import dev.akkraizen.berill.core.db.BerillDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DemoDataTest {
  private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val core: BerillCore

  init {
    BerillDatabase.Schema.create(driver)
    core = BerillCore(driver, BerillPlugins, scope)
  }

  @AfterTest fun close() {
    scope.cancel()
    driver.close()
  }

  @Test
  fun seedsEveryPluginOnceAndSkipsOnboarding() {
    assertTrue(DemoData.seedIfEmpty(core, LocalDate(2026, 12, 10)))
    assertTrue(core.onboarded.value)
    assertEquals(BerillPlugins.map { it.id }.toSet(), core.plugins.enabled.value.map { it.id }.toSet())
    assertTrue(core.notes.all().isNotEmpty())
    for (plugin in BerillPlugins) {
      val filled = plugin.collections.filter { core.data.raw(it).all().isNotEmpty() }
      assertTrue(filled.isNotEmpty(), "${plugin.id} has no demo records")
    }
    val before = core.data.raw("workout_logs").all().size
    assertFalse(DemoData.seedIfEmpty(core))
    assertEquals(before, core.data.raw("workout_logs").all().size)
  }
}
