package dev.akkraizen.berill.mcp

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Science
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.akkraizen.berill.api.*
import dev.akkraizen.berill.api.mcp.*
import dev.akkraizen.berill.core.BerillCore
import dev.akkraizen.berill.core.db.BerillDatabase
import dev.akkraizen.berill.core.notes.Note
import dev.akkraizen.berill.core.secure.MemoryVault
import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.client.StdioClientTransport
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.io.asSink
import kotlinx.io.asSource
import kotlinx.io.buffered
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.io.StringWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration

class EmbeddedMcpTest {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val dir: File = Files.createTempDirectory("berill-embedded-mcp").toFile()
  private val vault = MemoryVault()
  private val core: BerillCore = run {
    val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
    BerillDatabase.Schema.create(driver)
    BerillCore(driver, listOf(DemoMcpPlugin), scope, vault = vault)
  }
  private val mcp = EmbeddedMcp(core, dir, preferredPort = 0)

  @AfterTest
  fun tearDown() {
    mcp.stop()
    scope.cancel()
    dir.deleteRecursively()
  }

  private fun post(url: String, token: String?, origin: String? = null): Int {
    val builder = HttpRequest.newBuilder(URI.create(url))
      .header("Content-Type", "application/json")
      .header("Accept", "application/json, text/event-stream")
      .POST(HttpRequest.BodyPublishers.ofString("""{"jsonrpc":"2.0","id":1,"method":"ping"}"""))
    token?.let { builder.header("Authorization", "Bearer $it") }
    origin?.let { builder.header("Origin", it) }
    return HttpClient.newHttpClient().send(builder.build(), HttpResponse.BodyHandlers.discarding()).statusCode()
  }

  private fun withBridge(block: suspend (Client) -> Unit) = runBlocking {
    val toBridge = PipedOutputStream()
    val bridgeIn = PipedInputStream(toBridge, 1 shl 16)
    val toClient = PipedOutputStream()
    val clientIn = PipedInputStream(toClient, 1 shl 16)
    val bridge = Thread {
      McpBridge(
        target = { bridgeTarget(dir, vault) },
        input = BufferedReader(InputStreamReader(bridgeIn, Charsets.UTF_8)),
        output = OutputStreamWriter(toClient, Charsets.UTF_8),
      ).run()
    }.apply {
      isDaemon = true
      start()
    }
    val client = Client(Implementation("test", "1.0"))
    withTimeout(30_000) {
      client.connect(StdioClientTransport(clientIn.asSource().buffered(), toBridge.asSink().buffered()))
      block(client)
    }
    client.close()
    toBridge.close()
    bridge.join(5_000)
  }

  @Test
  fun serverIsOffUntilEnabled() {
    mcp.start()
    assertFalse(mcp.status.value.running)
    assertNull(EmbeddedMcp.readEndpoint(dir))
  }

  @Test
  fun enabledServerRequiresTheToken() {
    mcp.setEnabled(true)
    val status = mcp.status.value
    assertTrue(status.running, status.toString())
    val url = assertNotNull(status.url)
    assertTrue(url.startsWith("http://127.0.0.1:"))
    assertEquals(url, EmbeddedMcp.readEndpoint(dir)?.url)
    assertEquals(401, post(url, null))
    assertEquals(401, post(url, "wrong"))
    assertTrue(post(url, mcp.token()) != 401)
    assertEquals(403, post(url, mcp.token(), origin = "https://evil.example"))
    mcp.setEnabled(false)
    assertFalse(mcp.status.value.running)
    assertNull(EmbeddedMcp.readEndpoint(dir))
  }

  @Test
  fun bridgeReachesTheAppAndRespectsReadOnlyMode() {
    core.notes.save("n1", "Plan", "Ship the embedded MCP server")
    mcp.setEnabled(true)
    withBridge { client ->
      val names = client.listTools().tools.map { it.name }.toSet()
      assertTrue("search" in names, names.toString())
      assertTrue("create_note" !in names, names.toString())
      val text = (client.callTool("search", mapOf("query" to "embedded")).content.single() as TextContent).text
      assertTrue("n1" in text, text)
      assertTrue("today" in names && "weekly_review" in names, names.toString())
      val today = Json.parseToJsonElement(
        (client.callTool("today", emptyMap()).content.single() as TextContent).text,
      ).jsonObject
      assertTrue("items" in today, today.toString())
      val week = Json.parseToJsonElement(
        (client.callTool("weekly_review", mapOf("week_start" to "2026-11-02")).content.single() as TextContent).text,
      ).jsonObject
      assertEquals("2026-11-08", week["weekEnd"]!!.jsonPrimitive.content)
      assertEquals(7, week["days"]!!.jsonArray.size)
    }
    mcp.setWritable(true)
    withBridge { client ->
      assertTrue("create_note" in client.listTools().tools.map { it.name })
      val created = (
        client.callTool(
          "create_note",
          mapOf("title" to "From Claude", "body" to "Hello"),
        ).content.single() as TextContent
        ).text
      val id = Json.parseToJsonElement(created).jsonObject["id"]!!.jsonPrimitive.content
      assertEquals("Hello", core.notes.get(id)?.body)
    }
  }

  @Test
  fun pluginToolsAreDiscoveredByAGenericClientAndDisappearWhenDisabled() {
    mcp.setEnabled(true)
    withBridge { client ->
      val names = client.listTools().tools.map { it.name }
      assertTrue("berill_demo_read" in names)
      assertFalse("berill_demo_edit" in names)
      assertTrue("berill_demo_count" in names, names.toString())
      assertFalse("berill_demo_stamp" in names, names.toString())
      val invalid = client.callTool("berill_demo_count", emptyMap())
      assertTrue(invalid.isError == true)
      assertEquals(
        "INVALID_ARGUMENT",
        invalid.structuredContent?.get("error")?.jsonObject?.get("code")?.jsonPrimitive?.content,
      )
    }
    mcp.setWritable(true)
    withBridge { client ->
      assertTrue("berill_demo_stamp" in client.listTools().tools.map { it.name })
      val created = client.callTool(
        "berill_demo_edit",
        mapOf(
          "action" to "create",
          "collection" to "demo_records",
          "fields" to mapOf("title" to "Plugin record", "body" to "Initial"),
        ),
      )
      assertFalse(created.isError == true, created.toString())
      val record = Json.parseToJsonElement((created.content.single() as TextContent).text).jsonObject
      val id = record.getValue("id").jsonPrimitive.content
      val updated = client.callTool(
        "update_record",
        mapOf(
          "collection" to "demo_records",
          "id" to id,
          "fields" to mapOf("body" to "Edited"),
          "expected" to record.getValue("expected"),
        ),
      )
      assertFalse(updated.isError == true, updated.toString())
      val stale = client.callTool(
        "update_record",
        mapOf(
          "collection" to "demo_records",
          "id" to id,
          "fields" to mapOf("body" to "Stale"),
          "expected" to record.getValue("expected"),
        ),
      )
      assertTrue(stale.isError == true)
      assertEquals("CONFLICT", stale.structuredContent?.get("error")?.jsonObject?.get("code")?.jsonPrimitive?.content)
      assertEquals("Edited", core.data.collection<Note>("demo_records").get(id)?.body)
      val counted = client.callTool("berill_demo_count", mapOf("prefix" to "Plugin"))
      assertEquals(
        1,
        Json.parseToJsonElement(
          (counted.content.single() as TextContent).text,
        ).jsonObject.getValue("count").jsonPrimitive.int,
      )
      val stamped = client.callTool("berill_demo_stamp", mapOf("mark" to "!"))
      assertFalse(stamped.isError == true, stamped.toString())
      assertEquals("Edited!", core.data.collection<Note>("demo_records").get(id)?.body)
      core.plugins.setEnabled("demo", false)
      withTimeout(5000) { core.plugins.enabled.first { list -> list.none { it.id == "demo" } } }
      withTimeout(5000) { while (client.listTools().tools.any { it.name == "berill_demo_read" }) delay(20) }
      val hidden = client.callTool("read_records", mapOf("collection" to "demo_records"))
      assertTrue(hidden.isError == true)
      core.plugins.setEnabled("demo", true)
      withTimeout(5000) { while (client.listTools().tools.none { it.name == "berill_demo_read" }) delay(20) }
    }
  }

  @Test
  fun bridgeReconnectsAfterTheServerRestarts() {
    mcp.setEnabled(true)
    withBridge { client ->
      assertTrue(client.listTools().tools.isNotEmpty())
      mcp.regenerateToken()
      val result = client.callTool("list_notes", emptyMap())
      assertTrue(result.isError != true, (result.content.firstOrNull() as? TextContent)?.text)
    }
  }

  @Test
  fun busyPreferredPortIsReclaimedInsteadOfStickingToTheFallback() {
    val host = InetAddress.getByName(EmbeddedMcp.HOST)
    var blocker = ServerSocket(0, 50, host)
    val preferred = blocker.localPort
    val slow = Duration.parse("1h")
    // The default port was busy at startup, for example while a previous instance was still exiting.
    val first = EmbeddedMcp(core, dir, preferredPort = preferred, reclaimInterval = slow)
    first.setEnabled(true)
    assertTrue(first.status.value.url != EmbeddedMcp.urlFor(preferred), first.status.value.toString())
    first.stop()
    blocker.close()
    // The next start must return to the default port instead of keeping the fallback forever.
    val restarted = EmbeddedMcp(core, dir, preferredPort = preferred, reclaimInterval = slow)
    restarted.start()
    assertEquals(EmbeddedMcp.urlFor(preferred), restarted.status.value.url)
    restarted.stop()
    // While running on a fallback, the server moves back once the default port is free.
    blocker = ServerSocket(preferred, 50, host)
    val running = EmbeddedMcp(core, dir, preferredPort = preferred, reclaimInterval = Duration.parse("200ms"))
    try {
      running.start()
      assertTrue(running.status.value.url != EmbeddedMcp.urlFor(preferred), running.status.value.toString())
      blocker.close()
      runBlocking { withTimeout(10_000) { running.status.first { it.url == EmbeddedMcp.urlFor(preferred) } } }
      assertEquals(EmbeddedMcp.urlFor(preferred), EmbeddedMcp.readEndpoint(dir)?.url)
      assertTrue(post(EmbeddedMcp.urlFor(preferred), running.token()) != 401)
    } finally {
      blocker.close()
      running.stop()
    }
  }

  @Test
  fun bridgeFollowsTheServerToAnotherPortWithoutFailingACall() {
    val host = InetAddress.getByName(EmbeddedMcp.HOST)
    val blocker = ServerSocket(0, 50, host)
    val preferred = blocker.localPort
    val moving = EmbeddedMcp(core, dir, preferredPort = preferred, reclaimInterval = Duration.parse("200ms"))
    try {
      moving.setEnabled(true)
      withBridge { client ->
        assertTrue(client.callTool("list_notes", emptyMap()).isError != true)
        blocker.close()
        withTimeout(10_000) { moving.status.first { it.url == EmbeddedMcp.urlFor(preferred) } }
        val result = client.callTool("list_notes", emptyMap())
        assertTrue(result.isError != true, (result.content.firstOrNull() as? TextContent)?.text)
      }
    } finally {
      blocker.close()
      moving.stop()
    }
  }

  @Test
  fun bridgeExplainsWhenBerillIsOff() {
    val toBridge = PipedOutputStream()
    val bridgeIn = PipedInputStream(toBridge, 1 shl 16)
    val out = StringWriter()
    val bridge = Thread {
      McpBridge(target = {
        bridgeTarget(dir, vault)
      }, input = BufferedReader(InputStreamReader(bridgeIn)), output = out).run()
    }.apply { start() }
    toBridge.write("""{"jsonrpc":"2.0","id":7,"method":"initialize","params":{}}""".toByteArray())
    toBridge.write("\n".toByteArray())
    toBridge.close()
    bridge.join(10_000)
    val reply = Json.parseToJsonElement(out.toString().trim()) as JsonObject
    assertEquals("7", reply["id"]!!.jsonPrimitive.content)
    assertTrue(McpBridge.OFF_MESSAGE in reply["error"].toString())
  }

  @Test
  fun clientConfigsPointAtTheBridgeOrTheUrl() {
    mcp.setEnabled(true)
    assertTrue(mcp.desktopClientConfig().contains("Bearer ${mcp.token()}"))
    assertTrue(
      mcp.claudeCodeCommand().startsWith("claude mcp add --scope user --transport http berill http://127.0.0.1:"),
    )
    assertEquals(McpClient.entries.map { it.id }, mcp.clientConfigs().map { it.id })
    assertTrue(mcp.clientConfigs().all { "Bearer ${mcp.token()}" in it.text })
    val bridged = EmbeddedMcp(core, dir, bridgeCommand = "C:\\Program Files\\Berill\\Berill.exe", preferredPort = 0)
    assertTrue(bridged.desktopClientConfig().contains("\"--mcp\""))
    assertFalse(bridged.desktopClientConfig().contains("Bearer"))
    assertEquals(
      "claude mcp add --scope user berill -- \"C:\\Program Files\\Berill\\Berill.exe\" --mcp",
      bridged.claudeCodeCommand(),
    )
    assertTrue(bridged.clientConfigs().none { "Bearer" in it.text })
  }
}

private object DemoMcpPlugin : BerillPlugin {
  override val id = "demo"
  override val title = "Demo"
  override val icon = Icons.Outlined.Science
  override val installedByDefault = true
  override val collections = listOf("demo_records")
  override fun provides(ctx: PluginContext): List<Capability> = listOf(object : McpSource {
    override val pluginId = id
    override val collections: List<McpCollection> =
      listOf(TypedMcpCollection(ctx, "demo_records", Note.serializer(), validate = { require(it.title.isNotBlank()) }))
    override val actions: List<McpAction> = listOf(
      McpAction(
        "count",
        "Counts records whose title starts with a prefix",
        mcpInput {
          string("prefix", "Title prefix", required = true)
        },
        readOnly = true,
      ) { args ->
        val prefix = args.mcpString("prefix")
        buildJsonObject {
          put("count", ctx.data.collection<Note>("demo_records").all().count { it.value.title.startsWith(prefix) })
        }
      },
      McpAction("stamp", "Appends a mark to every body", mcpInput { string("mark", "Mark", required = true) }) { args ->
        val records = ctx.data.collection<Note>("demo_records")
        records.all().forEach { records.save(it.id, it.value.copy(body = it.value.body + args.mcpString("mark"))) }
        buildJsonObject { put("stamped", records.all().size) }
      },
    )
  })
}
