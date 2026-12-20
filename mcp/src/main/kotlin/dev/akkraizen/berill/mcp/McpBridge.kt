package dev.akkraizen.berill.mcp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.IOException
import java.io.Writer
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI
import java.time.Duration
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class BridgeTarget(val url: String, val token: String)

class McpBridge(
  private val target: () -> BridgeTarget?,
  private val input: BufferedReader,
  private val output: Writer,
  private val log: (String) -> Unit = {},
  private val wakeUp: (() -> Unit)? = null,
  private val wakeUpTimeout: Duration = Duration.ofSeconds(30),
  private val requestTimeout: Duration = Duration.ofMinutes(5),
) {
  private val lock = Any()
  private val workers: ExecutorService = Executors.newCachedThreadPool { task ->
    Thread(task, "berill-mcp-request").apply { isDaemon = true }
  }
  private var current: BridgeTarget? = null

  @Volatile private var session: String? = null

  @Volatile private var protocolVersion: String? = null

  @Volatile private var eventSession: String? = null

  @Volatile private var eventConnection: HttpURLConnection? = null
  private var initialize: String? = null
  private var initialized: String? = null
  private var wokeUp = false

  fun run() {
    try {
      while (true) {
        val line = input.readLine() ?: break
        if (line.isBlank())
          continue
        dispatch(line)
      }
    } finally {
      workers.shutdown()
      runCatching { workers.awaitTermination(requestTimeout.toMillis() + 5_000, TimeUnit.MILLISECONDS) }
      close()
    }
  }

  private fun dispatch(line: String) {
    val message = runCatching { Json.parseToJsonElement(line) }.getOrNull()
    if (message !is JsonObject) {
      reply(error(JsonNull, PARSE_ERROR, "Parse error: expected one JSON-RPC message per line"))
      return
    }
    val id = message["id"]
    val method = (message["method"] as? JsonPrimitive)?.takeIf { it.isString }?.content
    when {
      method == "initialize" -> initialize(line, id)
      method == null || id == null -> forward(line, null, method)
      else -> workers.execute { forward(line, id, method) }
    }
  }

  private fun initialize(line: String, id: JsonElement?) {
    synchronized(lock) {
      stopEvents()
      initialize = line
      initialized = null
      session = null
      protocolVersion = null
    }
    forward(line, id, "initialize")
  }

  private fun forward(line: String, id: JsonElement?, method: String?) {
    if (method == "notifications/initialized")
      synchronized(lock) { initialized = line }
    val endpoint = ready(method)
    if (endpoint == null) {
      if (id != null)
        reply(error(id, INTERNAL_ERROR, OFF_MESSAGE))
      return
    }
    var used = session
    var result = runCatching { send(endpoint, line, forward = true) }
    if (result.exceptionOrNull()?.let(::notDelivered) == true) {
      // Nothing reached Berill (it restarted or moved to another port), so sending again cannot repeat a change.
      log("Berill moved or restarted, reconnecting")
      val fresh = synchronized(lock) {
        stopEvents()
        current = null
        session = null
        ready(method)
      }
      if (fresh == null) {
        if (id != null)
          reply(error(id, INTERNAL_ERROR, OFF_MESSAGE))
        return
      }
      used = session
      result = runCatching { send(fresh, line, forward = true) }
    }
    val status = result.getOrNull()
    if ((status == 404 || status == 401) && method != "initialize" && hasHandshake()) {
      log("Berill session was lost, reconnecting")
      val fresh = reconnect(used)
      val resent =
        fresh != null && runCatching { send(fresh, line, forward = true) }.getOrNull()?.let { it < 400 } == true
      if (!resent && id != null)
        reply(error(id, INTERNAL_ERROR, OFF_MESSAGE))
      return
    }
    if (result.isFailure) {
      synchronized(lock) {
        stopEvents()
        current = null
        session = null
      }
      if (id != null)
        reply(
          error(
            id,
            INTERNAL_ERROR,
            "Connection lost. The outcome may be unknown; read the record before retrying a change.",
          ),
        )
    } else if (status != null && status >= 400 && id != null) {
      reply(error(id, INTERNAL_ERROR, "Berill answered with HTTP $status"))
    }
  }

  private fun hasHandshake(): Boolean = synchronized(lock) { initialize != null }

  private fun ready(method: String?): BridgeTarget? = synchronized(lock) {
    val endpoint = resolve() ?: return null
    if (method == "initialize" || session != null || initialize == null)
      return endpoint
    handshake(endpoint)
  }

  private fun reconnect(stale: String?): BridgeTarget? = synchronized(lock) {
    if (session != null && session != stale)
      return current
    stopEvents()
    current = null
    session = null
    val endpoint = resolve() ?: return null
    handshake(endpoint)
  }

  private fun handshake(endpoint: BridgeTarget): BridgeTarget? {
    val hello = initialize ?: return endpoint
    val ok = runCatching {
      check(send(endpoint, hello, forward = false) < 400)
      initialized?.let { check(send(endpoint, it, forward = false) < 400) }
    }.isSuccess
    if (!ok) {
      current = null
      session = null
    }
    return endpoint.takeIf { ok }
  }

  private fun resolve(): BridgeTarget? {
    current?.let { return it }
    val found = target() ?: wake()
    current = found
    return found
  }

  private fun wake(): BridgeTarget? {
    val start = wakeUp ?: return null
    if (wokeUp)
      return null
    wokeUp = true
    log("Berill is not running, starting it in the background")
    runCatching(start).onFailure { log("Cannot start Berill: ${it.message}") }
    val deadline = System.nanoTime() + wakeUpTimeout.toNanos()
    while (System.nanoTime() < deadline) {
      target()?.let { return it }
      Thread.sleep(300)
    }
    return null
  }

  private fun send(endpoint: BridgeTarget, body: String, forward: Boolean): Int {
    val bytes = body.encodeToByteArray()
    val connection = open(endpoint, "POST", session, requestTimeout)
    connection.doOutput = true
    // Streaming the body also stops HttpURLConnection from silently sending a change twice on a stale connection.
    connection.setFixedLengthStreamingMode(bytes.size)
    connection.setRequestProperty("Content-Type", "application/json")
    connection.setRequestProperty("Accept", "application/json, text/event-stream")
    try {
      connection.connect()
    } catch (e: IOException) {
      throw NotDeliveredException(e)
    }
    connection.outputStream.use { it.write(bytes) }
    val status = connection.responseCode
    connection.getHeaderField(SESSION_HEADER)?.let { session = it }
    if (status >= 400) {
      runCatching { connection.errorStream?.close() }
      return status
    }
    if (connection.contentType.orEmpty().startsWith("text/event-stream")) {
      connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
        val rest = readEvents(reader) { accept(it, forward) }
        if (rest.isNotEmpty())
          accept(rest, forward)
      }
    } else {
      val content = connection.inputStream.use { it.readBytes() }
      // HttpURLConnection reports a body cut short of its Content-Length as a normal end; never forward half a reply.
      val length = connection.contentLengthLong
      if (length >= 0 && content.size < length)
        throw IOException("Berill's reply ended after ${content.size} of $length bytes")
      val text = content.decodeToString().trim()
      if (text.isNotEmpty())
        accept(text, forward)
    }
    if (body == initialized)
      startEvents(endpoint)
    return status
  }

  // Not java.net.http.HttpClient: building one loads the whole TLS stack, about half a second of the bridge's start,
  // and a plain HTTP connection to 127.0.0.1 does not need it.
  private fun open(endpoint: BridgeTarget, method: String, session: String?, timeout: Duration): HttpURLConnection {
    val connection = URI.create(endpoint.url).toURL().openConnection(Proxy.NO_PROXY) as HttpURLConnection
    connection.requestMethod = method
    connection.instanceFollowRedirects = false
    connection.useCaches = false
    connection.connectTimeout = CONNECT_TIMEOUT_MS
    connection.readTimeout = timeout.toMillis().toInt()
    connection.setRequestProperty("Authorization", "Bearer ${endpoint.token}")
    session?.let { connection.setRequestProperty(SESSION_HEADER, it) }
    protocolVersion?.let { connection.setRequestProperty(PROTOCOL_HEADER, it) }
    return connection
  }

  /** Emits each complete server-sent event's data and returns the data of an unfinished last event. */
  private fun readEvents(reader: BufferedReader, emit: (String) -> Unit): String {
    val data = StringBuilder()
    reader.forEachLine { line ->
      if (line.startsWith("data:")) {
        if (data.isNotEmpty())
          data.append('\n')
        data.append(line.removePrefix("data:").removePrefix(" "))
      } else if (line.isEmpty() && data.isNotEmpty()) {
        emit(data.toString())
        data.clear()
      }
    }
    return data.toString()
  }

  private fun accept(text: String, forward: Boolean) {
    val response = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()
    val result = response?.get("result") as? JsonObject
    (result?.get("protocolVersion") as? JsonPrimitive)?.content?.let { protocolVersion = it }
    if (forward)
      reply(text)
  }

  private fun stopEvents() {
    eventSession = null
    val stale = eventConnection ?: return
    eventConnection = null
    // disconnect() waits for the lock the events thread holds while it blocks on a read, which lasts until Berill
    // sends something or ends the stream (as it does once the session is deleted), so it must not run here.
    Thread { runCatching { stale.disconnect() } }.apply {
      isDaemon = true
      name = "berill-mcp-events-close"
      start()
    }
  }

  private fun startEvents(endpoint: BridgeTarget) {
    val id = session ?: return
    if (eventSession == id)
      return
    stopEvents()
    eventSession = id
    Thread {
      try {
        // The stream stays open while the session lives, so it has no read timeout.
        val connection = open(endpoint, "GET", id, Duration.ZERO)
        connection.setRequestProperty("Accept", "text/event-stream")
        if (connection.responseCode != 200 || eventSession != id) {
          connection.disconnect()
          return@Thread
        }
        eventConnection = connection
        connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
          readEvents(reader) { event ->
            // A stopped stream can still deliver what was already on its way; it belongs to a session that is gone.
            if (eventSession == id)
              accept(event, true)
          }
        }
      } catch (e: Exception) {
        if (eventSession == id)
          log("Notification stream ended")
      } finally {
        if (eventSession == id) {
          eventSession = null
          eventConnection = null
        }
      }
    }.apply {
      isDaemon = true
      name = "berill-mcp-events"
      start()
    }
  }

  private fun close() {
    stopEvents()
    val endpoint = synchronized(lock) { current } ?: return
    val id = session ?: return
    runCatching {
      val connection = open(endpoint, "DELETE", id, Duration.ofSeconds(3))
      connection.connectTimeout = 3_000
      connection.responseCode
      connection.disconnect()
    }
  }

  private fun reply(text: String) {
    synchronized(output) {
      output.write(text.replace("\r", "").replace("\n", " ").trim())
      output.write("\n")
      output.flush()
    }
  }

  private fun error(id: JsonElement, code: Int, message: String): String = buildJsonObject {
    put("jsonrpc", "2.0")
    put("id", id)
    put(
      "error",
      buildJsonObject {
        put("code", code)
        put("message", message)
      },
    )
  }.toString()

  private fun notDelivered(e: Throwable): Boolean = e is NotDeliveredException

  /** The request failed before any of it reached Berill, so sending it again cannot repeat a change. */
  private class NotDeliveredException(cause: IOException) : IOException(cause)

  companion object {
    private const val CONNECT_TIMEOUT_MS = 5_000
    const val SESSION_HEADER = "Mcp-Session-Id"
    const val PROTOCOL_HEADER = "MCP-Protocol-Version"
    private const val PARSE_ERROR = -32700
    private const val INTERNAL_ERROR = -32603
    const val OFF_MESSAGE =
      "Berill is not reachable. Start Berill and turn on Settings → AI assistants (MCP), then try again."
  }
}
