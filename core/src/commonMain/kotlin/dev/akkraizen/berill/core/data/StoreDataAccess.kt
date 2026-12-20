package dev.akkraizen.berill.core.data

import dev.akkraizen.berill.api.DataAccess
import dev.akkraizen.berill.api.DataCollection
import dev.akkraizen.berill.api.Item
import dev.akkraizen.berill.api.RawCollection
import dev.akkraizen.berill.api.RawRecord
import dev.akkraizen.berill.protocol.SyncRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

class StoreDataAccess(private val store: LocalStore) : DataAccess {
  override fun <T> collection(name: String, serializer: KSerializer<T>): DataCollection<T> =
    TypedCollection(store, name, serializer)

  override fun raw(name: String): RawCollection = StoreRawCollection(store, name)

  @OptIn(ExperimentalUuidApi::class)
  override fun newId(): String = Uuid.random().toString()
}

class TypedCollection<T>(
  private val store: LocalStore,
  override val name: String,
  private val serializer: KSerializer<T>,
) : DataCollection<T> {
  // Decoding runs off the UI thread too, not in the collector's context.
  override fun observe(): Flow<List<Item<T>>> =
    store.observe(name).map { records -> records.mapNotNull(::decode) }.flowOn(Dispatchers.Default)

  override fun observe(id: String): Flow<T?> = store
    .observe(name, id)
    .map { record -> record?.let(::decode)?.value }
    .distinctUntilChanged()
    .flowOn(Dispatchers.Default)

  override fun get(id: String): T? = store.get(name, id)?.takeUnless { it.deleted }?.let(::decode)?.value

  override fun all(): List<Item<T>> = store.list(name).mapNotNull(::decode)

  override fun save(id: String, value: T) {
    val next = json.encodeToJsonElement(serializer, value).jsonObject
    store.update(name, id) { current -> changedFields(current, next) }
  }

  /**
   * Fields the caller actually changed. A field whose stored value decodes and re-encodes to the
   * new value is left as stored, so values this version does not understand (an enum value from a
   * newer client, a lenient number) survive edits of other fields.
   */
  private fun changedFields(current: SyncRecord?, next: JsonObject): JsonObject {
    if (current == null || current.deleted)
      return next
    val normalized =
      runCatching {
        json.encodeToJsonElement(serializer, json.decodeFromJsonElement(serializer, current.fields)).jsonObject
      }
        .getOrNull() ?: return next
    return JsonObject(next.filter { (key, value) -> key !in current.fields || normalized[key] != value })
  }

  override fun delete(id: String) = store.delete(name, id)

  private fun decode(record: SyncRecord): Item<T>? =
    runCatching { Item(record.id, json.decodeFromJsonElement(serializer, record.fields)) }
      .getOrNull()

  private companion object {

    val json = Json {
      ignoreUnknownKeys = true
      encodeDefaults = true
      isLenient = true
      coerceInputValues = true
    }
  }
}

class StoreRawCollection(private val store: LocalStore, override val name: String) : RawCollection {
  override fun createIfAbsent(id: String, fields: JsonObject): Boolean = store.createIfAbsent(name, id, fields)

  override fun mutateIfCurrent(id: String, expected: JsonObject, patch: JsonObject?, delete: Boolean): Boolean =
    store.mutateIfCurrent(name, id, expected, patch, delete)

  override fun patchIfCurrent(id: String, field: String, expected: JsonElement, value: JsonElement): Boolean =
    store.putIfCurrent(name, id, field, expected, value)

  override fun isDeleted(id: String): Boolean = store.get(name, id)?.deleted == true

  override fun search(query: String, limit: Int): List<RawRecord>? =
    store.search(query, setOf(name), limit)?.map { RawRecord(it.id, it.fields) }

  override fun observe(): Flow<List<RawRecord>> = store.observe(name).map { records ->
    records.map { RawRecord(it.id, it.fields) }
  }.flowOn(Dispatchers.Default)

  override fun get(id: String): RawRecord? = store.get(name, id)?.takeUnless {
    it.deleted
  }?.let { RawRecord(it.id, it.fields) }

  override fun all(): List<RawRecord> = store.list(name).filterNot { it.deleted }.map { RawRecord(it.id, it.fields) }

  override fun patch(id: String, fields: Map<String, JsonElement>) = store.put(name, id, fields)

  override fun delete(id: String) = store.delete(name, id)
}
