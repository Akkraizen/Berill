package dev.akkraizen.berill.desktop

import java.io.File

/**
 * Sets, in the native build, what the jpackage launcher of the JVM build passes as system properties: where the
 * app and its files are. The native build has no such launcher; its executable sits in the installation folder with
 *
 * - `bin/` and `lib/`: the JDK libraries and font settings AWT loads from `java.home`;
 * - Skiko's library and ICU data next to the executable, the app's resources in `resources/`;
 * - `runtime/` and `app/`: a Java runtime and the app's jars, only for external plugins, which load code the
 *   native build cannot.
 *
 * It must run before anything reads these properties: AWT, Skiko, [dev.akkraizen.berill.core.DesktopProfile].
 * A value given on the command line wins, so a test can point the app elsewhere.
 *
 * `jpackage.app-path` marks an installed copy: it chooses the real profile over the development one, and lets the
 * copy own the sign-in entry and install updates. Only a copy the installer put in place gets it, one with the
 * installer's uninstaller beside it; a build in the source tree stays a development run, as the JVM one does.
 */
internal object NativeRuntime {
  /** Whether this is the native build. */
  val active: Boolean = System.getProperty("org.graalvm.nativeimage.imagecode") == "runtime"

  /** The running executable of the native build, installed or not; null on the JVM. */
  val executable: File? = if (active)
    ProcessHandle.current().info().command().map(::File).orElse(null)?.absoluteFile
  else
    null

  fun configure() {
    val executable = executable ?: return
    val dir = executable.parentFile
    setDefault("java.home", dir.path)
    if (installed(dir))
      setDefault("jpackage.app-path", executable.path)
    setDefault("skiko.library.path", dir.path)
    setDefault("compose.application.resources.dir", File(dir, "resources").path)
    val java = listOf("runtime/bin/java.exe", "runtime/bin/java").map { File(dir, it) }.firstOrNull { it.isFile }
    val jars = File(dir, "app").listFiles { file -> file.name.endsWith(".jar") }.orEmpty().sortedBy { it.name }
    if (java != null && jars.isNotEmpty()) {
      setDefault(PLUGINS_JAVA, java.path)
      setDefault(PLUGINS_CLASSPATH, jars.joinToString(File.pathSeparator) { it.path })
    }
  }

  /** Whether [dir] is a copy the installer put in place. */
  internal fun installed(dir: File): Boolean = File(dir, UNINSTALLER).isFile

  private fun setDefault(key: String, value: String) {
    if (System.getProperty(key).isNullOrBlank())
      System.setProperty(key, value)
  }

  /** The Java launcher and class path that external plugins run with; the same names are read in core. */
  const val PLUGINS_JAVA = "berill.plugins.java"
  const val PLUGINS_CLASSPATH = "berill.plugins.classpath"
  private const val UNINSTALLER = "unins000.exe"
}
