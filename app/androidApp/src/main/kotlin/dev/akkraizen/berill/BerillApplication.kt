package dev.akkraizen.berill

import android.app.Application
import android.os.Process
import dev.akkraizen.berill.core.BerillCore
import dev.akkraizen.berill.core.createAndroidCore
import dev.akkraizen.berill.widgets.WidgetHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class BerillApplication : Application() {
  override fun onCreate() {
    super.onCreate()
    // An external plugin runs in an isolated process with its own uid, where WorkManager is unavailable
    if (Process.myUid() == applicationInfo.uid)
      ConnectedMaintenanceWorker.register(this)
  }

  val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  val core: BerillCore by lazy {
    createAndroidCore(this, BerillPlugins).also {
      it.healthImport = HealthConnectBridge(this, it)
      WidgetHost.observe(this, it, scope)
      BackgroundSync.follow(this, it, scope)
    }
  }
}
