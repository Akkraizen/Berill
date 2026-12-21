package dev.akkraizen.berill.core

import app.cash.sqldelight.db.SqlDriver
import dev.akkraizen.berill.api.BerillPlugin
import dev.akkraizen.berill.api.DataAccess
import dev.akkraizen.berill.api.FileAccess
import dev.akkraizen.berill.api.HttpAccess
import dev.akkraizen.berill.api.MaintenanceSource
import dev.akkraizen.berill.api.NoFileAccess
import dev.akkraizen.berill.api.NoOAuthRedirects
import dev.akkraizen.berill.api.OAuthRedirects
import dev.akkraizen.berill.api.i18n.I18n
import dev.akkraizen.berill.api.ui.interaction.HotKeys
import dev.akkraizen.berill.core.attachments.AttachmentCache
import dev.akkraizen.berill.core.attachments.Attachments
import dev.akkraizen.berill.core.attachments.MemoryAttachmentCache
import dev.akkraizen.berill.core.connections.AutoExport
import dev.akkraizen.berill.core.connections.Connections
import dev.akkraizen.berill.core.connections.FailureOperation
import dev.akkraizen.berill.core.connections.HealthImport
import dev.akkraizen.berill.core.connections.LocalArchiveService
import dev.akkraizen.berill.core.connections.NoReminderScheduler
import dev.akkraizen.berill.core.connections.ReminderCenter
import dev.akkraizen.berill.core.connections.ReminderScheduler
import dev.akkraizen.berill.core.connections.ShortcutSettings
import dev.akkraizen.berill.core.connections.tolerateSource
import dev.akkraizen.berill.core.data.KtorHttpAccess
import dev.akkraizen.berill.core.data.LocalStore
import dev.akkraizen.berill.core.data.SearchIndex
import dev.akkraizen.berill.core.data.StoreDataAccess
import dev.akkraizen.berill.core.db.BerillDatabase
import dev.akkraizen.berill.core.external.ExternalPluginPlatform
import dev.akkraizen.berill.core.external.ExternalPlugins
import dev.akkraizen.berill.core.external.loadExternalPlugins
import dev.akkraizen.berill.core.log.AppLog
import dev.akkraizen.berill.core.nav.AppNavigator
import dev.akkraizen.berill.core.nav.Destination
import dev.akkraizen.berill.core.nav.Tab
import dev.akkraizen.berill.core.notes.DailyNotes
import dev.akkraizen.berill.core.notes.EditorSessions
import dev.akkraizen.berill.core.notes.NotesRepository
import dev.akkraizen.berill.core.notes.RepositoryNoteDirectory
import dev.akkraizen.berill.core.notifications.Notice
import dev.akkraizen.berill.core.notifications.NoticeKind
import dev.akkraizen.berill.core.notifications.NotificationCenter
import dev.akkraizen.berill.core.notifications.NotificationPreferences
import dev.akkraizen.berill.core.platform.DesktopIntegration
import dev.akkraizen.berill.core.platform.McpAccess
import dev.akkraizen.berill.core.plugin.CollectionRegistry
import dev.akkraizen.berill.core.plugin.PluginHost
import dev.akkraizen.berill.core.preferences.DisplayPreferences
import dev.akkraizen.berill.core.preferences.EditorPreferences
import dev.akkraizen.berill.core.preferences.HomePreferences
import dev.akkraizen.berill.core.preferences.LocalPreferences
import dev.akkraizen.berill.core.preferences.NotesViewPreferences
import dev.akkraizen.berill.core.secure.MemoryVault
import dev.akkraizen.berill.core.secure.SecretVault
import dev.akkraizen.berill.core.sync.SyncEncryption
import dev.akkraizen.berill.core.sync.SyncEngine
import dev.akkraizen.berill.core.today.TodayFeed
import dev.akkraizen.berill.core.ui.theme.AppearanceCache
import dev.akkraizen.berill.core.ui.theme.AppearanceStore
import dev.akkraizen.berill.core.update.AppUpdates
import dev.akkraizen.berill.core.update.NoUpdateInstaller
import dev.akkraizen.berill.core.update.UpdateCheck
import dev.akkraizen.berill.core.update.UpdateInstaller
import dev.akkraizen.berill.core.widgets.WidgetHub
import dev.akkraizen.berill.core.widgets.coreWidgets
import dev.akkraizen.berill.protocol.HybridClock
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.uuid.Uuid

class BerillCore(
  driver: SqlDriver,
  plugins: List<BerillPlugin>,
  val scope: CoroutineScope,
  val files: FileAccess = NoFileAccess,
  externalPlatform: ExternalPluginPlatform? = null,
  val vault: SecretVault = MemoryVault(),
  val desktop: DesktopIntegration? = null,
  oauth: OAuthRedirects = NoOAuthRedirects,
  private val appearanceCache: AppearanceCache? = null,
  mcpFactory: ((BerillCore) -> McpAccess)? = null,
  reminderScheduler: ReminderScheduler = NoReminderScheduler,
  attachmentCache: AttachmentCache = MemoryAttachmentCache(),
  updateInstaller: UpdateInstaller = NoUpdateInstaller,
) {
  private val db = BerillDatabase(driver)

  val deviceId: String = db.recordsQueries.getMeta("device_id").executeAsOneOrNull()
    ?: Uuid.random().toString().take(8).also { db.recordsQueries.setMeta("device_id", it) }

  private val clock = HybridClock(deviceId) { Clock.System.now().toEpochMilliseconds() }

  val store = LocalStore(db, clock, SearchIndex(driver))
  val data: DataAccess = StoreDataAccess(store)
  val homePreferences = LocalPreferences(store, "home.preferences", HomePreferences.serializer(), HomePreferences())
  val displayPreferences =
    LocalPreferences(store, "display.preferences", DisplayPreferences.serializer(), DisplayPreferences())
  val notesView = LocalPreferences(store, "notes.view", NotesViewPreferences.serializer(), NotesViewPreferences())
  val editorPreferences =
    LocalPreferences(store, "editor.preferences", EditorPreferences.serializer(), EditorPreferences())
  val notificationPreferences =
    LocalPreferences(
      store,
      "notifications.preferences",
      NotificationPreferences.serializer(),
      NotificationPreferences(),
    )
  val notifications = NotificationCenter(store) { notificationPreferences.state.value }
  val focusedNote = MutableStateFlow<String?>(null)
  val nav = AppNavigator(newNoteId = data::newId)
  val editorSessions = EditorSessions()
  val notes = NotesRepository(data) { Clock.System.now().toEpochMilliseconds() }
  val dailyNotes = DailyNotes(notes, store)
  val http: HttpAccess = KtorHttpAccess()

  val encryption = SyncEncryption(store, vault)
  val attachments = Attachments(attachmentCache, store, vault, encryption)
  val archive = LocalArchiveService(store, attachments)
  val autoExport = AutoExport(store, archive, files)
  private val pluginFiles = object : FileAccess by files {
    override suspend fun storeAttachment(bytes: ByteArray): String = attachments.put(bytes)
    override suspend fun loadAttachment(hash: String): ByteArray? = attachments.get(hash)
  }

  val reminders = ReminderCenter(store, reminderScheduler, notificationPreferences) { error ->
    connections.errors.report(FailureOperation.REMINDERS, error)
  }.also { center ->
    center.onDaily = { notifications.reminders("daily", it) }
    center.onTimer =
      { notifications.reminders("timer", listOf(it)) }
    center.onCancel = notifications::cancelReminder
  }

  val external: ExternalPlugins = loadExternalPlugins(externalPlatform, plugins, scope)
  val collections = CollectionRegistry(plugins + external.loaded)
  val plugins =
    PluginHost(
      plugins + external.loaded, store, data, http, nav, scope, pluginFiles, vault, oauth, reminders,
      RepositoryNoteDirectory(notes) {
        data.newId()
      },
    )
  val appearance = AppearanceStore(store, scope)

  val widgets: WidgetHub = WidgetHub(
    plugins = this.plugins,
    nav = nav,
    store = store,
    coreProviders = coreWidgets(notes, { except -> widgets.summaries(except) }, dailyNotes),
    now = { Clock.System.now().toEpochMilliseconds() },
    ownerOf = { name -> collections.owner(name)?.id },
  )

  val sync =
    SyncEngine(store, deviceId, scope, encryption, vault, beforeUpload = {
      attachments.uploadPending()
      attachments.trimCache()
    })

  var healthImport: HealthImport? = null

  val shortcuts = ShortcutSettings(store)
  val connections = Connections(this)
  val todayFeed = TodayFeed(this)

  val updates = AppUpdates(store, updateInstaller, scope) { editorSessions.prepareMutation() }

  val mcp: McpAccess? = mcpFactory?.invoke(this)

  private val _onboarded = MutableStateFlow(store.meta(ONBOARDING_KEY) == "1")

  val onboarded: StateFlow<Boolean> = _onboarded

  fun finishOnboarding() {
    store.setMeta(ONBOARDING_KEY, "1")
    _onboarded.value = true
  }

  fun onEscapeKey(): Boolean {
    for (dialog in listOf(
      notifications.conflictsOpen,
      notifications.open,
      connections.searchOpen,
      connections.dayOpen,
      connections.trashOpen,
    )) {
      if (dialog.value) {
        dialog.value = false
        return true
      }
    }
    if (HotKeys.runEscape())
      return true
    if (focusedNote.value != null) {
      focusedNote.value = null
      return true
    }
    if (!_onboarded.value)
      return false
    if (nav.stack.value == listOf(Destination.Home))
      return false
    nav.selectTab(Tab.Home)
    return true
  }

  fun onEnterKey(): Boolean = HotKeys.runPrimary()

  fun replayOnboarding() {
    store.setMeta(ONBOARDING_KEY, "0")
    _onboarded.value = false
  }

  private companion object {
    const val ONBOARDING_KEY = "onboarding_done"
  }

  init {
    scope.launch { store.conflicts.state.collect { notifications.conflicts(it) } }
    scope.launch {
      updates.state.collect { state ->
        if (state is UpdateCheck.Available)
          notifications.publish(
            Notice(
              "update:${state.update.version}",
              NoticeKind.UPDATE,
              at = Clock.System.now().toEpochMilliseconds(),
              detail = state.update.version,
            ),
          )
      }
    }
    I18n.language = appearance.state.value.appLanguage
    scope.launch {
      appearance.state.collect {
        I18n.language = it.appLanguage
        appearanceCache?.let { cache -> runCatching { cache.write(it) } }
      }
    }
  }

  private val dataStarted = atomic(false)
  private val servicesStarted = atomic(false)

  /**
   * Starts what keeps the data consistent (reminders follow every change). Enough for widgets, tiles and
   * workers, which run in a short-lived process and must not pay for sync, update checks or MCP.
   */
  fun startData() {
    if (!dataStarted.compareAndSet(false, true))
      return
    reminders.start(this.plugins, scope)
  }

  /** Starts everything the open app needs; safe to call more than once. */
  fun start() {
    startData()
    if (!servicesStarted.compareAndSet(false, true))
      return
    scope.launch {
      while (true) {
        for (plugin in this@BerillCore.plugins.enabled.value) {
          for (source in tolerateSource(plugin.id, {
          }) {
            plugin.provides(this@BerillCore.plugins.context(plugin))
          }.orEmpty().filterIsInstance<MaintenanceSource>()) {
            try {
              source.update()
            } catch (
              e: CancellationException,
            ) {
              throw e
            } catch (e: Exception) {
              AppLog.error("maintenance", plugin.id, e)
            }
          }
        }
        delay(60000)
      }
    }
    scope.launch {
      delay(60_000) // let startup and the first sync finish first
      while (true) {
        try {
          store.purgeExpired(Clock.System.now().toEpochMilliseconds())
        } catch (
          e: CancellationException,
        ) {
          throw e
        } catch (e: Exception) {
          AppLog.error("trash", "purge", e)
        }
        autoExport.runIfDue()
        delay(60L * 60 * 1000)
      }
    }
    sync.start()
    updates.start(scope)
    desktop?.start()
  }

  private val mcpStarted = atomic(false)

  /**
   * Starts the embedded MCP server if the user turned it on; safe to call more than once. It is not part of
   * [start]: building the server takes most of a second on a cold start, so the app starts it once its first
   * screen is drawn.
   */
  fun startMcp() {
    if (mcpStarted.compareAndSet(false, true))
      mcp?.start()
  }
}
