package dev.akkraizen.berill.core

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import dev.akkraizen.berill.api.BerillPlugin
import dev.akkraizen.berill.core.attachments.FileAttachmentCache
import dev.akkraizen.berill.core.connections.AndroidReminderScheduler
import dev.akkraizen.berill.core.db.BerillDatabase
import dev.akkraizen.berill.core.external.AndroidExternalPlugins
import dev.akkraizen.berill.core.files.AndroidFileAccess
import dev.akkraizen.berill.core.log.installFileLog
import dev.akkraizen.berill.core.secure.AndroidVault
import dev.akkraizen.berill.core.secure.LoopbackRedirects
import dev.akkraizen.berill.core.ui.theme.PreferencesAppearanceCache
import dev.akkraizen.berill.core.update.AndroidUpdateInstaller
import java.io.File

/**
 * With write-ahead logging a read does not wait for a write in progress: otherwise a sync page being saved
 * in the background holds the only connection, and a screen opened meanwhile freezes until it is done.
 *
 * With synchronous=NORMAL a save does not wait for the disk either. The database stays intact in any case;
 * only a power cut can lose the last moments, a crash or a killed app cannot.
 */
private fun openSqliteDriver(context: Context) = AndroidSqliteDriver(
  schema = BerillDatabase.Schema,
  context = context,
  name = "berill.db",
  callback = object : AndroidSqliteDriver.Callback(BerillDatabase.Schema) {
    override fun onConfigure(db: SupportSQLiteDatabase) {
      super.onConfigure(db)
      db.enableWriteAheadLogging()
      db.execSQL("PRAGMA synchronous=NORMAL")
    }
  },
)

fun createAndroidCore(context: Context, plugins: List<BerillPlugin>): BerillCore {
  installFileLog(File(context.applicationContext.filesDir, "logs")) { line ->
    runCatching { Log.println(if (line.contains(" ERROR ")) Log.ERROR else Log.INFO, "Berill", line) }
  }
  logStartup("Android ${Build.VERSION.RELEASE} (${Build.MODEL})")
  return BerillCore(
    driver = openSqliteDriver(context.applicationContext),
    plugins = plugins,
    scope = coreScope(),
    reminderScheduler = AndroidReminderScheduler(context.applicationContext),
    updateInstaller = AndroidUpdateInstaller(context.applicationContext),
    files = AndroidFileAccess(context.applicationContext),
    attachmentCache = FileAttachmentCache(File(context.applicationContext.filesDir, "attachments")),
    externalPlatform = runCatching {
      AndroidExternalPlugins(context, File(context.applicationContext.filesDir, "plugins"))
    }.getOrNull(),
    vault = AndroidVault(context.applicationContext),
    oauth = LoopbackRedirects(),
    appearanceCache = PreferencesAppearanceCache(context),
  )
    .also { it.startData() }
}

@Composable
internal actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = BackHandler(enabled, onBack)
