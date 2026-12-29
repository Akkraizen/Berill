package dev.akkraizen.berill.core

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.akkraizen.berill.core.data.LocalStore
import dev.akkraizen.berill.core.data.SettingsCache
import dev.akkraizen.berill.core.db.BerillDatabase
import dev.akkraizen.berill.protocol.Collections
import dev.akkraizen.berill.protocol.HybridClock
import dev.akkraizen.berill.protocol.SyncRecord
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.*

class StoreObserveTest {
  private fun withStore(block: suspend CoroutineScope.(LocalStore) -> Unit) {
    val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
    try {
      BerillDatabase.Schema.create(driver)
      runBlocking { block(LocalStore(BerillDatabase(driver), HybridClock("observe") { 1L })) }
    } finally {
      driver.close()
    }
  }

  private fun title(value: String) = mapOf("title" to JsonPrimitive(value))

  @Test fun collectionObserverWakesOnlyForItsOwnCollection() = withStore { store ->
    store.put("books", "b1", title("Dune"))
    val updates = async(start = CoroutineStart.UNDISPATCHED) {
      withTimeoutOrNull(1_000) { store.observe("books").take(2).toList() }
    }
    store.observe("books").first()
    store.put("films", "f1", title("Alien"))
    assertNull(updates.await(), "a change in another collection must not re-read this one")
  }

  @Test fun collectionObserverSeesWritesAndRemoteChanges() = withStore { store ->
    store.put("books", "b1", title("Dune"))
    val observed = store.observe("books")
    assertEquals(1, observed.first().size)
    store.put("books", "b2", title("Solaris"))
    assertEquals(2, withTimeout(5_000) { observed.first { it.size == 2 } }.size)
    store.applyRemote(listOf(remote("b3", "Emma")))
    assertEquals(setOf("b1", "b2", "b3"), withTimeout(5_000) { observed.first { it.size == 3 } }.map { it.id }.toSet())
  }

  @Test fun singleRecordObserverFollowsItsRecordOnly() = withStore { store ->
    store.put("books", "b1", title("Dune"))
    val observed = store.observe("books", "b1")
    assertEquals("Dune", observed.first()?.titleText())
    store.put("books", "b2", title("Solaris"))
    store.put("books", "b1", title("Dune Messiah"))
    assertEquals(
      "Dune Messiah",
      withTimeout(5_000) {
        observed.first { it?.titleText() == "Dune Messiah" }
      }?.titleText(),
    )
    store.delete("books", "b1")
    assertNull(withTimeout(5_000) { observed.first { it == null } }, "a deleted record reads as absent")
  }

  @Test fun saveThatChangesNothingEmitsNoChange() = withStore { store ->
    store.put("books", "b1", title("Dune"))
    val change = async(start = CoroutineStart.UNDISPATCHED) { withTimeoutOrNull(500) { store.changes.first() } }
    store.put("books", "b1", title("Dune"))
    assertNull(change.await())
  }

  @Test fun seriesOfSavesIsObservedInFewStepsAndEndsWithTheLastState() = withStore { store ->
    val sizes = mutableListOf<Int>()
    val observer = async(Dispatchers.Default) {
      withTimeout(10_000) {
        store.observe("books").first {
          sizes += it.size
          it.size == 300
        }
      }
    }
    withContext(Dispatchers.Default) { repeat(300) { store.put("books", "b$it", title("Book $it")) } }
    assertEquals(300, observer.await().size)
    assertTrue(sizes.size < 100, "observed ${sizes.size} times")
  }

  @Test fun largeRemotePageIsAppliedCompletely() = withStore { store ->
    val page = (1..450).map { remote("r$it", "Book $it") }
    store.applyRemote(page)
    assertEquals(450, store.list("books").size)
  }

  @Test fun cachedSettingsFollowEveryKindOfWrite() = withStore { store ->
    fun value() = store.get(Collections.SETTINGS, "s1")?.takeUnless { it.deleted }?.titleText()
    assertNull(value())
    store.put(Collections.SETTINGS, "s1", title("a"))
    assertEquals("a", value())
    store.put(Collections.SETTINGS, "s1", title("b"))
    assertEquals("b", value())
    val clock = HybridClock("other") { 10L }
    store.applyRemote(
      listOf(
        SyncRecord(Collections.SETTINGS, "s1", JsonObject(title("remote")), mapOf("title" to clock.tick())),
      ),
    )
    assertEquals("remote", value())
    store.delete(Collections.SETTINGS, "s1")
    assertNull(value())
    assertTrue(store.get(Collections.SETTINGS, "s1")!!.deleted, "the tombstone stays visible")
  }

  @Test fun valueReadBeforeACommitIsNotCachedAfterIt() {
    val cache = SettingsCache()
    val old = SyncRecord(Collections.SETTINGS, "s1", JsonObject(title("old")))
    val new = old.copy(fields = JsonObject(title("new")))
    cache.get("s1") {
      cache.forget("s1")
      old
    }
    assertEquals(new, cache.get("s1") { new })
    assertEquals(new, cache.get("s1") { fail("the second read must come from memory") })
  }

  private val remoteClock = HybridClock("remote") { 1L }

  private fun remote(id: String, value: String) =
    SyncRecord("books", id, JsonObject(title(value)), mapOf("title" to remoteClock.tick()))

  private fun SyncRecord.titleText() = (fields["title"] as? JsonPrimitive)?.content
}
