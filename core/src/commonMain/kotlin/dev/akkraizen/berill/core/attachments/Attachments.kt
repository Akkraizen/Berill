package dev.akkraizen.berill.core.attachments

import dev.akkraizen.berill.core.connections.*
import dev.akkraizen.berill.core.data.LocalStore
import dev.akkraizen.berill.core.log.AppLog
import dev.akkraizen.berill.core.secure.SecretVault
import dev.akkraizen.berill.core.sync.*
import io.ktor.client.call.body
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import kotlin.time.Clock

interface AttachmentCache {
  fun put(hash: String, bytes: ByteArray)
  fun get(hash: String): ByteArray?
  fun hashes(): List<String>

  /** Bytes used on disk. */
  fun size(): Long = 0

  /** Removes least recently used files, except [keep], until at most [maxBytes] remain. Returns removed count. */
  fun trim(maxBytes: Long, keep: Set<String>): Int = 0
}
class MemoryAttachmentCache : AttachmentCache {
  private val data = mutableMapOf<String, ByteArray>()
  override fun put(hash: String, bytes: ByteArray) {
    data[hash] = bytes.copyOf()
  }
  override fun get(hash: String): ByteArray? = data[hash]?.copyOf()
  override fun hashes(): List<String> = data.keys.toList()
}
expect fun attachmentHash(bytes: ByteArray): String

class Attachments(
  val cache: AttachmentCache,
  private val store: LocalStore,
  private val vault: SecretVault,
  private val encryption: SyncEncryption,
) {
  private val http by lazy { createHttpClient() }
  private val mutex = Mutex()
  private val downloadMutex = Mutex()
  companion object {
    private const val TAG = "attachments"
    private const val KEY_CACHE_LIMIT = "blobs.cache_limit"
    private const val KEY_TRIMMED = "blobs.trimmed_at"
    const val DEFAULT_CACHE_LIMIT = 512L * 1024 * 1024
    private const val TRIM_INTERVAL = 6L * 60 * 60 * 1000
  }
  private fun pending(): Set<String> = store.meta("blobs.pending")?.split(',')?.filter {
    it.length == 64
  }?.toSet().orEmpty()
  private fun pending(value: Set<String>) = store.setMeta("blobs.pending", value.sorted().joinToString(","))

  suspend fun put(bytes: ByteArray): String = mutex.withLock {
    if (bytes.size > 20 * 1024 * 1024)
      throw FeatureException(FailureReason.TOO_LARGE)
    val hash = attachmentHash(bytes)
    withContext(Dispatchers.Default) { cache.put(hash, bytes) }
    pending(pending() + hash)
    hash
  }

  /** Disk limit of downloaded and uploaded files; files that exist only here are never removed. */
  var cacheLimitBytes: Long
    get() = store.meta(KEY_CACHE_LIMIT)?.toLongOrNull() ?: DEFAULT_CACHE_LIMIT
    set(value) {
      store.setMeta(KEY_CACHE_LIMIT, value.toString())
    }

  fun cacheSize(): Long = cache.size()

  /**
   * Frees space once the server has every file: only possible with sync configured and nothing
   * pending, because otherwise the cache may hold the only copy. Removed files download again on use.
   */
  suspend fun trimCache(force: Boolean = false): Int = mutex.withLock {
    if (store.meta(SyncEngine.KEY_URL).isNullOrBlank() || vault.read(SyncEngine.VAULT_TOKEN) == null)
      return@withLock 0
    val now = Clock.System.now().toEpochMilliseconds()
    val last = store.meta(KEY_TRIMMED)?.toLongOrNull() ?: 0L
    if (!force && now - last < TRIM_INTERVAL)
      return@withLock 0
    val removed = withContext(Dispatchers.Default) { cache.trim(cacheLimitBytes, pending()) }
    store.setMeta(KEY_TRIMMED, now.toString())
    if (removed > 0)
      AppLog.info(TAG, "removed $removed cached attachment(s) over the ${cacheLimitBytes / (1024 * 1024)} MB limit")
    removed
  }

  suspend fun uploadPending() = mutex.withLock {
    val url = store.meta(SyncEngine.KEY_URL)?.takeIf { it.isNotBlank() } ?: return@withLock
    val token = vault.read(SyncEngine.VAULT_TOKEN) ?: return@withLock
    if (encryption.state.value == E2eState.Locked)
      return@withLock
    val mode = encryption.state.value.name
    when {
      // Encryption was switched on or off: every file must be stored again in the new form.
      store.meta("blobs.mode") != mode -> pending(pending() + cache.hashes())

      // After a reconciliation the server may have lost files; send only the ones it reports missing.
      store.meta(SyncEngine.KEY_RECONCILED) != "1" -> pending(pending() + missingOnServer(url, token, cache.hashes()))
    }
    for (hash in pending()) {
      val bytes = withContext(Dispatchers.Default) { cache.get(hash) }
      if (bytes == null) {
        // Nothing can ever upload these bytes again; keeping the hash would block every sync.
        AppLog.warn(TAG, "attachment $hash is missing from the local cache; upload skipped")
        pending(pending() - hash)
        continue
      }
      val response = http.put("$url/api/blobs/$hash") {
        bearerAuth(token)
        contentType(ContentType.Application.OctetStream)
        setBody(encryption.encryptAttachment(bytes))
      }
      if (response.status == HttpStatusCode.PayloadTooLarge) {
        // A permanent rejection of one file must not stop records and other files from syncing.
        AppLog.warn(TAG, "server rejected attachment $hash (${bytes.size} bytes) as too large; upload skipped")
        pending(pending() - hash)
        continue
      }
      checkServiceStatus(response.status.value)
      pending(pending() - hash)
    }
    store.setMeta("blobs.mode", mode)
  }

  /** Asks the server which files it lacks; an older server without the endpoint gets all of them. */
  private suspend fun missingOnServer(url: String, token: String, hashes: List<String>): List<String> {
    val missing = mutableListOf<String>()
    for (chunk in hashes.chunked(1000)) {
      val response = http.post("$url/api/blobs/missing") {
        bearerAuth(token)
        contentType(ContentType.Application.Json)
        setBody(buildJsonObject { putJsonArray("hashes") { chunk.forEach { add(it) } } }.toString())
      }
      if (response.status == HttpStatusCode.NotFound || response.status == HttpStatusCode.MethodNotAllowed)
        return hashes
      checkServiceStatus(response.status.value)
      val body = Json.parseToJsonElement(response.bodyAsText()).jsonObject["hashes"]?.jsonArray.orEmpty()
      missing += body.mapNotNull { (it as? JsonPrimitive)?.content }.filter { it in chunk }
    }
    return missing
  }

  suspend fun get(hash: String): ByteArray? = try {
    require(hash.matches(Regex("[0-9a-f]{64}")))
    // Cached photos must not wait for a slow upload, even when offline or encryption is locked.
    withContext(Dispatchers.Default) { cache.get(hash) } ?: download(hash)
  } catch (
    e: CancellationException,
  ) {
    throw e
  } catch (e: Exception) {
    AppLog.warn(TAG, "download failed", e)
    throw e
  }

  private suspend fun download(hash: String): ByteArray? = downloadMutex.withLock {
    require(hash.matches(Regex("[0-9a-f]{64}")))
    withContext(Dispatchers.Default) { cache.get(hash) }?.let { return@withLock it }
    val url = store.meta(SyncEngine.KEY_URL)?.takeIf { it.isNotBlank() } ?: return@withLock null
    val token = vault.read(SyncEngine.VAULT_TOKEN) ?: return@withLock null
    if (encryption.state.value == E2eState.Locked)
      throw FeatureException(FailureReason.ENCRYPTION_LOCKED)
    val response = http.get("$url/api/blobs/$hash") { bearerAuth(token) }
    if (response.status == HttpStatusCode.NotFound)
      return@withLock null
    checkServiceStatus(response.status.value)
    val bytes =
      encryption.decryptAttachment(response.body<ByteArray>())
        ?: throw FeatureException(FailureReason.CORRUPT_ATTACHMENT)
    if (attachmentHash(bytes) != hash)
      throw FeatureException(FailureReason.CORRUPT_ATTACHMENT)
    withContext(Dispatchers.Default) { cache.put(hash, bytes) }
    bytes
  }
}
