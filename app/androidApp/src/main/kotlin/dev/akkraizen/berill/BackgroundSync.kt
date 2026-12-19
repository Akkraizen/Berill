package dev.akkraizen.berill

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.akkraizen.berill.core.BerillCore
import dev.akkraizen.berill.core.sync.SyncState
import dev.akkraizen.berill.widgets.WidgetHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Syncs while the app is closed. The in-app sync loop lives only as long as the process, so without this the
 * widgets, reminders and the next launch saw only what this device itself wrote.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result {
    val core = (applicationContext as BerillApplication).core
    if (!BackgroundSync.enabled(core))
      return Result.success()
    val changed = ConcurrentHashMap.newKeySet<String>()
    val everything = AtomicBoolean(false)
    val result = coroutineScope {
      // Unconfined: each change is recorded inside the emit itself, so none is still in flight when sync returns.
      val collector = launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
        core.store.changedCollections.collect { collections ->
          if (collections == null)
            everything.set(true)
          else
            changed += collections
        }
      }
      var passes = 0
      do {
        core.sync.syncNow()
        passes++
      } while (core.sync.state.value !is SyncState.Failed && passes < MAX_PASSES && core.store.dirty().isNotEmpty())
      collector.cancelAndJoin()
      core.sync.state.value
    }
    if (everything.get() || changed.isNotEmpty())
      WidgetHost.refreshChanged(applicationContext, if (everything.get()) null else changed.toSet())
    return if (result is SyncState.Failed && runAttemptCount < MAX_RETRIES && tags.contains(BackgroundSync.ONCE_TAG))
      Result.retry()
    else
      Result.success()
  }

  private companion object {
    /** Records written while a pass ran (a tap on a widget) are sent by one more pass. */
    const val MAX_PASSES = 3
    const val MAX_RETRIES = 3
  }
}

object BackgroundSync {
  private const val PERIODIC_WORK = "berill-sync-periodic"
  private const val ONCE_WORK = "berill-sync-once"
  internal const val ONCE_TAG = "berill-sync-once"

  /** The shortest period WorkManager allows. */
  private const val PERIOD_MINUTES = 15L

  private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

  fun enabled(core: BerillCore): Boolean = core.sync.serverUrl() != null && core.sync.options.value.auto

  /** Keeps the periodic sync scheduled exactly while auto-sync is on and a server is configured. */
  fun follow(context: Context, core: BerillCore, scope: CoroutineScope) {
    val app = context.applicationContext
    scope.launch {
      // The state changes whenever the server is configured or forgotten, the options when auto-sync is toggled.
      merge(core.sync.state, core.sync.options)
        .map { enabled(core) }
        .distinctUntilChanged()
        .collect { on -> if (on) schedulePeriodic(app) else cancelPeriodic(app) }
    }
  }

  private fun schedulePeriodic(context: Context) {
    val request = PeriodicWorkRequestBuilder<SyncWorker>(PERIOD_MINUTES, TimeUnit.MINUTES)
      .setConstraints(network)
      .build()
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
  }

  private fun cancelPeriodic(context: Context) {
    WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK)
  }

  /**
   * Syncs once as soon as there is a network, after [delaySeconds] so that a burst of changes goes in one
   * sync. A sync already waiting or running is kept: it sends what is written meanwhile too.
   */
  fun runOnce(context: Context, delaySeconds: Long = 0) {
    val request = OneTimeWorkRequestBuilder<SyncWorker>()
      .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
      .setConstraints(network)
      .addTag(ONCE_TAG)
      .build()
    WorkManager.getInstance(context).enqueueUniqueWork(ONCE_WORK, ExistingWorkPolicy.KEEP, request)
  }
}
