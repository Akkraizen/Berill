package dev.akkraizen.berill.core.connections

import dev.akkraizen.berill.api.*
import dev.akkraizen.berill.api.widgets.WidgetAction
import dev.akkraizen.berill.core.data.LocalStore
import dev.akkraizen.berill.core.log.AppLog
import dev.akkraizen.berill.core.notifications.*
import dev.akkraizen.berill.core.plugin.PluginHost
import dev.akkraizen.berill.core.preferences.LocalPreferences
import kotlin.time.Clock
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.datetime.*
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

interface ReminderScheduler {
  suspend fun requestPermission(): Boolean
  fun replace(group: String, reminders: List<Reminder>)
  fun cancel(id: String)
  fun configure(preferences: NotificationPreferences, activePlugins: Set<String>) {}
}
object NoReminderScheduler : ReminderScheduler {
  override suspend fun requestPermission() = false
  override fun replace(group: String, reminders: List<Reminder>) {}
  override fun cancel(id: String) {}
}

class ReminderCenter(private val store: LocalStore, private val scheduler: ReminderScheduler,
  private val preferences: LocalPreferences<NotificationPreferences> = LocalPreferences(store, "notifications.preferences", NotificationPreferences.serializer(), NotificationPreferences()),
  private val onFailure: (Throwable) -> Unit = { AppLog.error("reminders", "schedule", it) }
) : ReminderAccess {
  var onDaily: (List<Reminder>) -> Unit = {}
  var onTimer: (Reminder) -> Unit = {}
  var onCancel: (String) -> Unit = {}
  private val json = BerillJson.stored
  private val timers = try { store.meta("reminders.timers")?.let { json.decodeFromString<Map<String, Reminder>>(it) }.orEmpty().toMutableMap() } catch (e: Exception) { mutableMapOf<String, Reminder>() }
  private val timerLock = SynchronizedObject()
  private val activePlugins = MutableStateFlow<Set<String>?>(null)
  private fun allowed(reminder: Reminder): Boolean = preferences.state.value.allows(reminder) && (reminder.owner()?.let { activePlugins.value?.contains(it) } != false)
  private fun saveTimers() = store.setMeta("reminders.timers", json.encodeToString(timers.toMap()))
  val enabled = MutableStateFlow(store.meta("reminders.enabled") == "1")
  suspend fun setEnabled(on: Boolean) {
    if (on && !scheduler.requestPermission())
      throw FeatureException(FailureReason.ACCESS_DENIED)
    store.setMeta("reminders.enabled", if (on) "1" else "0")
    enabled.value = on
    if (!enabled.value) {
      scheduler.replace("daily", emptyList())
      onDaily(emptyList())
    }
  }
  override suspend fun schedule(reminder: Reminder) {
    runCatchingCancellable {
      if (allowed(reminder) && !scheduler.requestPermission())
        throw FeatureException(FailureReason.ACCESS_DENIED)
      synchronized(timerLock) {
        timers[reminder.id] = reminder; saveTimers()
        scheduler.replace("timer:${reminder.id}", listOf(reminder).filter(::allowed))
        onTimer(reminder)
      }
    }.onFailure(onFailure)
  }
  override fun cancel(id: String) {
    runCatchingCancellable { synchronized(timerLock) { timers.remove(id); saveTimers(); scheduler.cancel(id); onCancel(id) } }
      .onFailure(onFailure)
  }

  suspend fun refresh(plugins: PluginHost) {
    activePlugins.value = plugins.enabled.value.map { it.id }.toSet()
    scheduler.configure(preferences.state.value, activePlugins.value.orEmpty())
    val now = Clock.System.now().toEpochMilliseconds()
    synchronized(timerLock) {
      val expired = timers.values.filter { it.atMillis <= now }.map { it.id }
      expired.forEach { timers.remove(it); scheduler.cancel(it) }
      if (expired.isNotEmpty())
        saveTimers()
      timers.values.toList().forEach { value -> scheduler.replace("timer:${value.id}", listOf(value).filter(::allowed)); onTimer(value) }
    }
    if (!enabled.value) {
      scheduler.replace("daily", emptyList())
      onDaily(emptyList())
      return
    }
    val reminders = mutableListOf<Reminder>()
    for (plugin in plugins.enabled.value) {
      runCatchingCancellable {
        val sources = plugin.provides(plugins.context(plugin))
        sources.filterIsInstance<ReminderSource>().forEach { source -> reminders += source.reminders().map { it.copy(pluginId = plugin.id) } }
        sources.filterIsInstance<DeadlineSource>().forEach { source ->
          val deadlines = withTimeoutOrNull(5000) { source.deadlines().first() }.orEmpty()
          deadlines.forEach { deadline ->
            val at = LocalDateTime(deadline.date, LocalTime(9, 0)).toInstant(TimeZone.currentSystemDefault()).toEpochMilliseconds()
            if (at > Clock.System.now().toEpochMilliseconds())
              reminders += Reminder("deadline:${deadline.pluginId}:${deadline.route}:${deadline.date}", plugin.title, deadline.title, at, WidgetAction.Open(pluginId = deadline.pluginId, route = deadline.route), pluginId = plugin.id, event = ReminderEvent.DEADLINE)
          }
        }
      }.onFailure { AppLog.error("reminders", plugin.id, it) }
    }
    val unique = reminders.distinctBy { it.id }
    scheduler.replace("daily", unique.filter(::allowed))
    onDaily(unique)
  }

  fun start(plugins: PluginHost, scope: CoroutineScope) {
    scope.launch {
      combine(preferences.state, plugins.enabled) { policy, active -> policy to active.map { it.id }.toSet() }.collect { (policy, active) ->
        activePlugins.value = active
        runCatchingCancellable { scheduler.configure(policy, active) }.onFailure(onFailure)
      }
    }
    scope.launch {
      merge(store.changes, preferences.state.map { Unit }, enabled.map { Unit }, plugins.enabled.map { Unit }, flow { while (true) { emit(Unit); delay(60000) } })
        .collectLatest {
          // Every autosaved keystroke emits a change; reschedule once the burst is over.
          delay(REFRESH_DEBOUNCE_MILLIS)
          runCatchingCancellable { refresh(plugins) }.onFailure { AppLog.error("reminders", "refresh", it) }
        }
    }
  }

  private companion object {
    const val REFRESH_DEBOUNCE_MILLIS = 750L
  }
}
