package dev.akkraizen.berill.core.data

import dev.akkraizen.berill.protocol.SyncRecord
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/**
 * Settings records kept in memory: screens read them while they are being drawn, where waiting for the
 * database shows as a dropped frame. A null value means the record is known to be absent.
 */
internal class SettingsCache {
  private val lock = SynchronizedObject()
  private val records = HashMap<String, SyncRecord?>()
  private var version = 0L

  /** [read] runs outside the lock; its result is not kept if a write was committed meanwhile. */
  fun get(id: String, read: () -> SyncRecord?): SyncRecord? {
    val started = synchronized(lock) {
      if (id in records)
        return records[id]
      version
    }
    val record = read()
    synchronized(lock) {
      if (version == started)
        records[id] = record
    }
    return record
  }

  fun preload(all: List<SyncRecord>) = synchronized(lock) { all.forEach { records[it.id] = it } }

  /** Called once the write is committed, before observers are told about it. */
  fun forget(id: String) = synchronized(lock) {
    version++
    records.remove(id)
    Unit
  }
}
