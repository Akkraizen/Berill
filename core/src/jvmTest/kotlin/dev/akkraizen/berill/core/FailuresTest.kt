package dev.akkraizen.berill.core

import dev.akkraizen.berill.api.BerillJson
import dev.akkraizen.berill.api.runCatchingCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class FailuresTest {
  @Test
  fun capturesOrdinaryFailures() {
    val result = runCatchingCancellable { error("boom") }
    assertTrue(result.isFailure)
    assertEquals("boom", result.exceptionOrNull()?.message)
  }

  @Test
  fun letsCancellationThrough() {
    assertFailsWith<CancellationException> { runCatchingCancellable { throw CancellationException("stop") } }
  }

  @Test
  fun cancelledCoroutineStopsInsteadOfCarryingOn() = runBlocking {
    val never = CompletableDeferred<Unit>()
    var carriedOn = false
    val job = async {
      runCatchingCancellable { never.await() }
      carriedOn = true
    }
    yield()
    job.cancel()
    job.join()
    assertTrue(!carriedOn)
  }

  @Serializable
  private data class Saved(val name: String, val count: Int = 1)

  @Test
  fun presetsReadDataWithKeysTheyDoNotKnow() {
    val newer = """{"name":"a","count":2,"addedLater":true}"""
    assertEquals(Saved("a", 2), BerillJson.tolerant.decodeFromString(Saved.serializer(), newer))
    assertEquals(Saved("a", 2), BerillJson.stored.decodeFromString(Saved.serializer(), newer))
  }

  @Test
  fun onlyStoredPresetWritesDefaults() {
    assertEquals("""{"name":"a"}""", BerillJson.tolerant.encodeToString(Saved.serializer(), Saved("a")))
    assertEquals("""{"name":"a","count":1}""", BerillJson.stored.encodeToString(Saved.serializer(), Saved("a")))
  }
}
