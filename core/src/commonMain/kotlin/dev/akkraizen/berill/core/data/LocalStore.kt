package dev.akkraizen.berill.core.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import dev.akkraizen.berill.api.BerillJson
import dev.akkraizen.berill.core.db.BerillDatabase
import dev.akkraizen.berill.core.db.Record
import dev.akkraizen.berill.core.sync.ConflictChoice
import dev.akkraizen.berill.core.sync.ConflictJournal
import dev.akkraizen.berill.protocol.Collections
import dev.akkraizen.berill.protocol.HybridClock
import dev.akkraizen.berill.protocol.SyncRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.update
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Clock

data class DraftMergeResult(
  val record: SyncRecord?,
  val baseline: SyncRecord?,
  val conflictId: String?,
  val fields: Set<String> = emptySet(),
  val deletion: Boolean = false,
)

data class PendingDeletion(val collection: String, val id: String, val stamp: String)

class LocalStore(
  private val db: BerillDatabase,
  private val clock: HybridClock,
  private val index: SearchIndex? = null,
) {
  private val q = db.recordsQueries
  private val json = BerillJson.tolerant
  val conflicts = ConflictJournal(::meta, ::setMeta)
  private val clocksSerializer = MapSerializer(String.serializer(), String.serializer())
  private val settings = SettingsCache()

  init {
    // Earlier versions kept a base snapshot of every synced record; only unsent changes need one.
    if (q.getMeta(BASES_CLEANED).executeAsOneOrNull() == null)
      db.transaction {
        q.deleteCleanBases()
        q.setMeta(BASES_CLEANED, "1")
      }
    // Databases from before the search index get it built once.
    if (index != null && q.getMeta(SEARCH_INDEXED).executeAsOneOrNull() == null) {
      db.transaction {
        index.clear()
        q.selectAll().executeAsList().forEach { index.update(toRecord(it)) }
        q.setMeta(SEARCH_INDEXED, "1")
      }
    }
    settings.preload(list(Collections.SETTINGS))
  }

  /**
   * Full-text search over all records; null when this store has no index (tests, older callers),
   * in which case callers scan records themselves.
   */
  fun search(query: String, collections: Set<String>? = null, limit: Int = 100): List<SyncRecord>? {
    val index = index ?: return null
    return index.search(query, collections, limit).mapNotNull { (collection, id) ->
      get(collection, id)?.takeUnless { it.deleted }
    }
  }

  private val _localChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 64)

  val localChanges: SharedFlow<Unit> = _localChanges

  private val _changes = MutableSharedFlow<Unit>(extraBufferCapacity = 64)

  val changes: SharedFlow<Unit> = _changes

  private val _changedCollections = MutableSharedFlow<Set<String>?>(extraBufferCapacity = 64)

  /** Names of the collections touched by each change; null when any collection may have changed. */
  val changedCollections: SharedFlow<Set<String>?> = _changedCollections

  /**
   * Change counters per collection. SQLDelight notifies every query of the single `record` table on any
   * write, so observers would re-read and re-decode their whole collection after each keystroke anywhere;
   * these let an observer wake up only for its own collection. A StateFlow never drops an update.
   */
  private val revisions = MutableStateFlow(Revisions())

  private data class Revisions(val all: Long = 0, val byCollection: Map<String, Long> = emptyMap()) {
    fun of(collection: String) = all to (byCollection[collection] ?: 0L)
  }

  private fun bump(collections: Set<String>?) = revisions.update { current ->
    if (collections == null)
      current.copy(all = current.all + 1)
    else
      current.copy(
        byCollection =
        current.byCollection + collections.associateWith { (current.byCollection[it] ?: 0L) + 1 },
      )
  }

  private fun changed(collections: Set<String>?) {
    bump(collections)
    _localChanges.tryEmit(Unit)
    _changes.tryEmit(Unit)
    _changedCollections.tryEmit(collections)
  }

  private val _pendingDeletions = MutableStateFlow(emptyList<PendingDeletion>())
  val pendingDeletions = _pendingDeletions.asStateFlow()

  /**
   * The first change is delivered at once. After it the observer rests for a moment, so a series of saves,
   * such as a bulk action, redraws the screen a few times and not once per record; the last state always arrives.
   */
  private fun <T> watch(collection: String, read: () -> T): Flow<T> = revisions
    .map { it.of(collection) }
    .distinctUntilChanged()
    .transform {
      emit(read())
      delay(OBSERVER_REST_MILLIS)
    }
    .flowOn(Dispatchers.Default)

  fun observe(collection: String): Flow<List<SyncRecord>> = watch(collection) { list(collection) }

  /** One live record, or null when it is absent or deleted; reads only that row on changes to its collection. */
  fun observe(collection: String, id: String): Flow<SyncRecord?> =
    watch(collection) { get(collection, id)?.takeUnless { it.deleted } }.distinctUntilChanged()

  fun observeCounts(): Flow<Map<String, Long>> =
    q.countByCollection().asFlow().mapToList(Dispatchers.Default).map { rows ->
      rows.associate { it.collection to it.total }
    }

  fun get(collection: String, id: String): SyncRecord? = if (collection == Collections.SETTINGS)
    settings.get(id) { read(collection, id) }
  else
    read(collection, id)

  private fun read(collection: String, id: String): SyncRecord? =
    q.selectOne(collection, id).executeAsOneOrNull()?.let(::toRecord)

  fun list(collection: String): List<SyncRecord> = q.selectByCollection(collection).executeAsList().map(::toRecord)

  fun put(collection: String, id: String, fields: Map<String, JsonElement>) = update(collection, id) { fields }

  /**
   * Like [put], with the fields computed from the stored record (null when absent) read in the same
   * transaction, so callers that compare against the current value need no separate read.
   */
  fun update(collection: String, id: String, fields: (SyncRecord?) -> Map<String, JsonElement>) {
    var touched = false
    db.transaction {
      val row = q.selectOne(collection, id).executeAsOneOrNull()
      val stored = row?.let(::toRecord)
      val current = stored ?: SyncRecord(collection, id)
      val changed = fields(stored).filter { (k, v) -> current.fields[k] != v || current.deleted }
      if (changed.isEmpty())
        return@transaction
      val stamp = stampFor(current, changed.keys)
      val patch = SyncRecord(collection, id, JsonObject(changed), changed.keys.associateWith { stamp })
      write(
        current.mergeWith(patch),
        dirty = true,
        version = (row?.version ?: 0) + 1,
        previous = row,
        previousRecord = current,
      )
      touched = true
    }
    // A save that changes nothing wakes no observers, sync or reminders.
    if (touched)
      changed(setOf(collection))
  }

  fun putIfCurrent(collection: String, id: String, field: String, expected: JsonElement, value: JsonElement): Boolean {
    var updated = false
    db.transaction {
      val row = q.selectOne(collection, id).executeAsOneOrNull() ?: return@transaction
      val current = toRecord(row)
      if (current.deleted || current.fields[field] != expected || expected == value)
        return@transaction
      current.latestClock?.let(clock::observe)
      val patch =
        SyncRecord(collection, id, JsonObject(mapOf(field to value)), mapOf(field to stampFor(current, setOf(field))))
      write(current.mergeWith(patch), dirty = true, version = row.version + 1, previous = row, previousRecord = current)
      updated = true
    }
    if (updated)
      changed(setOf(collection))
    return updated
  }

  fun delete(collection: String, id: String) {
    var deletion: PendingDeletion? = null
    db.transaction {
      val row = q.selectOne(collection, id).executeAsOneOrNull() ?: return@transaction
      val current = toRecord(row)
      if (current.deleted)
        return@transaction
      val stamp = stampFor(current, current.clocks.keys)
      write(
        current.copy(deletedAt = stamp),
        dirty = true,
        version = row.version + 1,
        previous = row,
        previousRecord = current,
      )
      deletion = PendingDeletion(collection, id, stamp)
    }
    deletion?.let { item -> _pendingDeletions.update { it + item } }
    changed(setOf(collection))
  }

  fun dismissDeletions(batch: List<PendingDeletion>) {
    _pendingDeletions.update { pending -> pending.filterNot { it in batch } }
  }

  fun undoDeletions(batch: List<PendingDeletion>) {
    db.transaction {
      for (item in batch) {
        val row = q.selectOne(item.collection, item.id).executeAsOneOrNull() ?: continue
        val current = toRecord(row)
        if (!current.deleted || current.deletedAt != item.stamp)
          continue
        val stamp = stampFor(current, current.clocks.keys)
        write(
          current.copy(clocks = current.fields.keys.associateWith { stamp }),
          dirty = true,
          version =
          row.version + 1,
          previous = row,
          previousRecord = current,
        )
      }
    }
    dismissDeletions(batch)
    changed(batch.map { it.collection }.toSet())
  }

  fun restampAll() {
    db.transaction {
      for (row in q.selectAll().executeAsList()) {
        val current = toRecord(row)
        val stamp = stampFor(current, current.clocks.keys)
        var next = current.copy(clocks = current.fields.keys.associateWith { stamp })
        if (current.deleted)
          next = next.copy(deletedAt = clock.stampAbove(listOf(stamp)))
        write(next, dirty = true, version = row.version + 1, previous = row, previousRecord = current)
      }
    }
    changed(null)
  }

  fun enqueueAllForSync() {
    db.transaction {
      for (row in q.selectAll().executeAsList()) {
        write(toRecord(row), dirty = true, version = row.version + 1, previous = row)
      }
    }
  }
  fun records(): List<SyncRecord> = q.selectAll().executeAsList().map(::toRecord)

  fun deletedRecords(): List<SyncRecord> =
    q.selectDeleted().executeAsList().map(::toRecord).filter { it.deleted && it.fields[PURGED] != JsonPrimitive(true) }

  fun deletedMillis(record: SyncRecord): Long? = record.deletedAt?.let { HybridClock.decode(it)?.first }

  fun expiredDeleted(now: Long, keepMillis: Long = TRASH_KEEP_MILLIS): List<SyncRecord> =
    deletedRecords().filter { record -> deletedMillis(record)?.let { now - it > keepMillis } == true }

  fun purgeExpired(now: Long, keepMillis: Long = TRASH_KEEP_MILLIS): Int {
    val expired = expiredDeleted(now, keepMillis)
    if (expired.isNotEmpty())
      purgeDeleted(expired)
    return expired.size
  }

  fun restore(collection: String, id: String) {
    val record = get(collection, id)?.takeIf { it.deleted && it.fields[PURGED] != JsonPrimitive(true) } ?: return
    record.latestClock?.let(clock::observe)
    undoDeletions(listOf(PendingDeletion(collection, id, record.deletedAt!!)))
  }

  /** Erases deleted content while retaining a sync tombstone against stale replicas. */
  fun purgeDeleted(records: List<SyncRecord>) {
    db.transaction {
      for (record in records) {
        val row = q.selectOne(record.collection, record.id).executeAsOneOrNull() ?: continue
        val current = toRecord(row)
        if (!current.deleted || current.deletedAt != record.deletedAt)
          continue
        current.latestClock?.let(clock::observe)
        val stamp = stampFor(current, current.clocks.keys)
        val fields = current.fields.mapValues { JsonNull } + (PURGED to JsonPrimitive(true))
        write(
          current.copy(
            fields = JsonObject(fields),
            clocks = fields.keys.associateWith {
              stamp
            },
            deletedAt = clock.stampAbove(listOf(stamp)),
          ),
          dirty = true,
          version = row.version + 1,
          previous = row,
          previousRecord = current,
        )
        setMeta(
          baseKey(record.collection, record.id),
          json.encodeToString(SyncRecord.serializer(), read(record.collection, record.id)!!),
        )
        conflicts.forget(record.collection, record.id)
        _pendingDeletions.update { pending ->
          pending.filterNot {
            it.collection == record.collection &&
              it.id == record.id
          }
        }
      }
    }
    conflicts.reload()
    changed(records.map { it.collection }.toSet())
  }

  fun countAll(): Long = q.countAll().executeAsOne()

  /**
   * Gives local, not yet sent changes a current stamp if they were made while this device's clock ran
   * far ahead. Otherwise such a field would win against every later edit on all devices. Returns the
   * number of records changed.
   */
  fun restampFutureChanges(): Int {
    var count = 0
    db.transaction {
      for (row in q.selectDirty().executeAsList()) {
        val record = toRecord(row)
        // Successors of future stamps the server already has (see HybridClock.stampAbove) stay as they are.
        val base = meta(baseKey(record.collection, record.id))?.let {
          json.decodeFromString(SyncRecord.serializer(), it)
        }
        val known = (base?.clocks?.values.orEmpty() + listOfNotNull(base?.deletedAt)).mapNotNull {
          HybridClock.decode(it)?.first
        }.toSet()
        fun ownFuture(stamp: String) = clock.isFromFuture(stamp) && HybridClock.decode(stamp)?.first !in known
        val future = record.clocks.filterValues(::ownFuture).keys
        val futureDeletion = record.deletedAt?.let(::ownFuture) == true
        if (future.isEmpty() && !futureDeletion)
          continue
        val stamp = clock.tick()
        val next = record.copy(
          clocks = record.clocks + future.associateWith { stamp },
          deletedAt = if (futureDeletion) clock.tick() else record.deletedAt,
        )
        write(next, dirty = true, version = row.version + 1, previous = row, previousRecord = record)
        count++
      }
    }
    return count
  }

  fun dirty(): List<Pair<SyncRecord, Long>> = q.selectDirty().executeAsList().map { toRecord(it) to it.version }

  fun applyRemote(records: List<SyncRecord>) {
    if (records.isEmpty())
      return
    // A sync page holds up to 2000 records. One transaction per chunk keeps the shared connection free
    // between chunks, so a save from the UI waits for one chunk instead of the whole page. Each record
    // merges on its own and re-applying one is harmless, so a page cut short is simply applied again.
    for (chunk in records.chunked(APPLY_CHUNK)) {
      db.transaction {
        for (remote in chunk) {
          remote.latestClock?.let(clock::observe)
          val row = q.selectOne(remote.collection, remote.id).executeAsOneOrNull()
          val local = row?.let(::toRecord)
          val merged = local?.mergeWith(remote) ?: remote
          if (remote.collection != Collections.SETTINGS && row?.dirty == 1L && local != null) {
            val base = meta(baseKey(remote.collection, remote.id))?.let {
              json.decodeFromString(SyncRecord.serializer(), it)
            }
            conflicts.capture(local, remote, merged, base)
          }
          write(merged, dirty = row?.dirty == 1L, version = row?.version ?: 0, previous = row, previousRecord = local)
          if (remote.collection != Collections.SETTINGS) {
            val key = baseKey(remote.collection, remote.id)
            if (row?.dirty == 1L) {
              val known = meta(key)?.let { json.decodeFromString(SyncRecord.serializer(), it) }
              setMeta(key, json.encodeToString(SyncRecord.serializer(), known?.mergeWith(remote) ?: remote))
            } else {
              q.deleteMeta(key)
            }
          }
        }
      }
    }
    conflicts.reload()
    val collections = records.map { it.collection }.toSet()
    bump(collections)
    _changes.tryEmit(Unit)
    _changedCollections.tryEmit(collections)
  }

  fun markClean(record: SyncRecord, version: Long) {
    db.transaction {
      val row = q.selectOne(record.collection, record.id).executeAsOneOrNull()
      q.markClean(record.collection, record.id, version)
      // A clean record needs no base snapshot: the record itself is what the server has.
      if (row?.version == version)
        q.deleteMeta(baseKey(record.collection, record.id))
    }
  }

  /** A stamp that wins over the current stamps of [fields] and the record's tombstone. */
  private fun stampFor(current: SyncRecord, fields: Collection<String>): String =
    clock.stampAbove(fields.mapNotNull { current.clocks[it] } + listOfNotNull(current.deletedAt))

  private fun baseKey(collection: String, id: String) = "sync.base.$collection/$id"

  fun mergeDraft(
    collection: String,
    id: String,
    base: SyncRecord?,
    desired: JsonObject,
    existingConflict: String? = null,
  ): DraftMergeResult {
    var result = DraftMergeResult(null, base, existingConflict)
    var wrote = false
    db.transaction {
      val row = q.selectOne(collection, id).executeAsOneOrNull()
      val current = row?.let(::toRecord) ?: SyncRecord(collection, id)
      val delta = desired.filter { (key, value) -> key != "updatedAt" && base?.fields?.get(key) != value }
      if (delta.isEmpty()) {
        existingConflict?.let(conflicts::remove)
        result = DraftMergeResult(row?.let(::toRecord), row?.let(::toRecord), null)
        return@transaction
      }
      current.latestClock?.let(clock::observe)
      val collision = delta.keys.filter {
        current.fields[it] != base?.fields?.get(it) &&
          current.fields[it] != desired[it]
      }.toSet()
      val deletion = row != null && current.deleted
      val safe = if (deletion) emptyMap() else delta.filter { (key, value) ->
        key !in collision &&
          current.fields[key] != value
      }
      var merged = current
      if (safe.isNotEmpty()) {
        val patch = safe + desired.filterKeys { it == "updatedAt" }
        val stamp = stampFor(current, patch.keys)
        merged =
          current.copy(
            fields = JsonObject(current.fields + patch),
            clocks =
            current.clocks + patch.keys.associateWith { stamp },
          )
        write(merged, dirty = true, version = (row?.version ?: 0) + 1, previous = row, previousRecord = current)
        wrote = true
      }
      if (collision.isNotEmpty() || deletion) {
        val stamp = stampFor(merged, desired.keys)
        val local = merged.copy(
          fields = JsonObject(merged.fields + desired),
          clocks =
          merged.clocks + desired.keys.associateWith { stamp },
          deletedAt = null,
        )
        val conflictId = conflicts.draft(existingConflict, local, current, merged, collision.toList(), deletion)
        val baselineFields = merged.fields.toMutableMap()
        val baselineClocks = merged.clocks.toMutableMap()
        collision.forEach { key ->
          if (base?.fields?.containsKey(key) == true)
            baselineFields[key] = base.fields.getValue(key)
          else
            baselineFields.remove(key)
          base?.clocks?.get(key)?.let { baselineClocks[key] = it } ?: baselineClocks.remove(key)
        }
        val baseline = if (deletion) base else merged.copy(fields = JsonObject(baselineFields), clocks = baselineClocks)
        result = DraftMergeResult(merged, baseline, conflictId, collision, deletion)
      } else {
        existingConflict?.let(conflicts::remove)
        result = DraftMergeResult(merged, merged, null)
      }
    }
    conflicts.reload()
    if (wrote)
      changed(setOf(collection))
    return result
  }

  fun resolveConflict(id: String, choice: ConflictChoice): Boolean {
    var resolved = false
    db.transaction {
      val conflict = conflicts.get(id) ?: return@transaction
      val collection = conflict.local.collection
      val recordId = conflict.local.id
      val row = q.selectOne(collection, recordId).executeAsOneOrNull() ?: return@transaction
      val current = toRecord(row)
      if (choice != ConflictChoice.MERGED) {
        val fresh = if (conflict.deletion) current.sameContentAs(conflict.merged) else conflict.fields.all {
          current.fields[it] == conflict.merged.fields[it] && current.clocks[it] == conflict.merged.clocks[it]
        } && current.deleted == conflict.merged.deleted
        if (!fresh)
          return@transaction
        val selected = if (choice == ConflictChoice.LOCAL) conflict.local else conflict.remote
        current.latestClock?.let(clock::observe)
        conflict.local.latestClock?.let(clock::observe)
        conflict.remote.latestClock?.let(clock::observe)
        val stamp = stampFor(current, current.clocks.keys)
        val keys = if (conflict.deletion) selected.fields.keys else conflict.fields.toSet()
        val fields = keys.associateWith { selected.fields[it] ?: JsonNull }.toMutableMap()
        if (!selected.deleted) {
          val timestamp = current.fields["updatedAt"] as? JsonPrimitive
          if (timestamp != null && !timestamp.isString && timestamp.content.toLongOrNull() != null)
            fields["updatedAt"] = JsonPrimitive(Clock.System.now().toEpochMilliseconds())
          val flag = current.fields["dirty"] as? JsonPrimitive
          if (flag != null && !flag.isString && flag.content in setOf("true", "false"))
            fields["dirty"] = JsonPrimitive(true)
        }
        val next = current.copy(
          fields = JsonObject(current.fields + fields),
          clocks =
          current.clocks + fields.keys.associateWith { stamp },
          deletedAt = if (conflict.deletion) {
            if (selected.deleted)
              stamp
            else
              null
          } else current.deletedAt,
        )
        write(next, dirty = true, version = row.version + 1, previous = row, previousRecord = current)
      }
      conflicts.remove(id)
      resolved = true
    }
    conflicts.reload()
    if (resolved)
      changed(null)
    return resolved
  }

  fun createIfAbsent(collection: String, id: String, fields: JsonObject): Boolean {
    var created = false
    db.transaction {
      if (q.selectOne(collection, id).executeAsOneOrNull() != null)
        return@transaction
      val stamp = clock.tick()
      write(
        SyncRecord(
          collection,
          id,
          fields,
          fields.keys.associateWith {
            stamp
          },
        ),
        dirty = true,
        version = 1,
        previous = null,
      )
      created = true
    }
    if (created)
      changed(setOf(collection))
    return created
  }

  fun mutateIfCurrent(
    collection: String,
    id: String,
    expected: JsonObject,
    patch: JsonObject?,
    delete: Boolean,
  ): Boolean {
    var updated = false
    var deletion: PendingDeletion? = null
    db.transaction {
      val row = q.selectOne(collection, id).executeAsOneOrNull() ?: return@transaction
      val current = toRecord(row)
      if (current.deleted || current.fields != expected)
        return@transaction
      current.latestClock?.let(clock::observe)
      val stamp = stampFor(current, current.clocks.keys)
      val next = if (delete) current.copy(deletedAt = stamp) else {
        val changed = patch.orEmpty().filter { (key, value) -> current.fields[key] != value }
        current.copy(
          fields = JsonObject(current.fields + changed),
          clocks =
          current.clocks + changed.keys.associateWith { stamp },
        )
      }
      write(next, dirty = true, version = row.version + 1, previous = row, previousRecord = current)
      if (delete)
        deletion = PendingDeletion(collection, id, stamp)
      updated = true
    }
    deletion?.let { item -> _pendingDeletions.update { it + item } }
    if (updated)
      changed(setOf(collection))
    return updated
  }

  fun meta(key: String): String? = q.getMeta(key).executeAsOneOrNull()

  fun setMeta(key: String, value: String) = q.setMeta(key, value)

  /**
   * [previous] is the row as the caller read it earlier in the same transaction, and [previousRecord] its
   * decoded form when the caller already has it, so a save does not read and decode the row once more.
   */
  private fun write(
    r: SyncRecord,
    dirty: Boolean,
    version: Long,
    previous: Record?,
    previousRecord: SyncRecord? = null,
  ) {
    if (dirty && r.collection != Collections.SETTINGS) {
      if (previous?.dirty != 1L || meta(baseKey(r.collection, r.id)) == null) {
        val base = previous?.let { previousRecord ?: toRecord(it) } ?: SyncRecord(r.collection, r.id)
        setMeta(baseKey(r.collection, r.id), json.encodeToString(SyncRecord.serializer(), base))
      }
    }
    q.upsert(
      collection = r.collection,
      id = r.id,
      fields = json.encodeToString(JsonObject.serializer(), r.fields),
      clocks = json.encodeToString(clocksSerializer, r.clocks),
      deleted_at = r.deletedAt,
      is_deleted = if (r.deleted) 1 else 0,
      dirty = if (dirty) 1 else 0,
      version = version,
    )
    index?.update(r)
    // Joins the caller's transaction, so this runs when that one commits.
    if (r.collection == Collections.SETTINGS)
      db.transaction { afterCommit { settings.forget(r.id) } }
  }

  private fun toRecord(row: Record) = SyncRecord(
    collection = row.collection,
    id = row.id,
    fields = json.decodeFromString(JsonObject.serializer(), row.fields),
    clocks = json.decodeFromString(clocksSerializer, row.clocks),
    deletedAt = row.deleted_at,
  )

  private companion object {
    /** Marks a deleted record whose content was erased from the trash; the tombstone stays for sync. */
    const val PURGED = "__berill_purged"
    const val BASES_CLEANED = "maintenance.bases_cleaned_v1"
    const val SEARCH_INDEXED = "maintenance.search_index_v1"
    const val APPLY_CHUNK = 10
    const val OBSERVER_REST_MILLIS = 100L
  }
}

const val TRASH_KEEP_DAYS = 30
const val TRASH_KEEP_MILLIS = TRASH_KEEP_DAYS * 24L * 60 * 60 * 1000
