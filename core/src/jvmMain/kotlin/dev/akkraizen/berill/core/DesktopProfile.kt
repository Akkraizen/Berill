package dev.akkraizen.berill.core

import java.io.File

/**
 * Where the desktop app keeps its data. An installed copy (started by its jpackage launcher) uses `~/.berill`;
 * a run from the source tree (Gradle run, Compose Hot Reload) uses `~/.berill-dev`, so it gets its own
 * single-instance lock, database and settings and can run next to the installed copy instead of handing off to it.
 */
object DesktopProfile {
  const val STABLE_DIRECTORY = ".berill"
  const val DEVELOPMENT_DIRECTORY = ".berill-dev"

  val isDevelopment: Boolean = isDevelopmentRun(System.getProperty("jpackage.app-path"))

  val directoryName: String = if (isDevelopment) DEVELOPMENT_DIRECTORY else STABLE_DIRECTORY

  /** The profile folder; unlike [desktopDataDirectory] it does not create it or migrate older data. */
  fun directory(home: File = File(System.getProperty("user.home"))): File = File(home, directoryName)

  internal fun isDevelopmentRun(appPath: String?): Boolean = appPath.isNullOrBlank()
}
