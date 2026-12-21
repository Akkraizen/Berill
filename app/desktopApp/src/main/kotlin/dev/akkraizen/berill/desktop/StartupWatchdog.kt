package dev.akkraizen.berill.desktop

import com.sun.jna.WString
import dev.akkraizen.berill.api.i18n.I18n
import dev.akkraizen.berill.core.log.AppLog
import dev.akkraizen.berill.core.log.installFileLog
import dev.akkraizen.berill.desktop.ui.StartupSplash
import dev.akkraizen.berill.desktop.windows.User32
import java.io.File
import kotlin.concurrent.thread

/**
 * Notices a start that never reaches the first frame. A hang there leaves a process with no window and nothing to
 * tell the user, so after [TIMEOUT_MS] this writes every thread's stack to the log, turns the startup screen into an
 * error and, on Windows, offers to open the log and close Berill.
 */
internal object StartupWatchdog {
  @Volatile
  private var done = false

  /** Starts watching; [logs] is where the report goes if the app's own log is not set up yet. */
  fun watch(logs: File) {
    val timeout = System.getProperty(TIMEOUT_PROPERTY)?.toLongOrNull() ?: TIMEOUT_MS
    thread(isDaemon = true, name = "berill-startup-watchdog") {
      val deadline = System.currentTimeMillis() + timeout
      while (!done && System.currentTimeMillis() < deadline) {
        Thread.sleep(POLL_MS)
      }
      if (!done)
        report(logs, timeout)
    }
  }

  /**
   * Ends the process [afterMs] milliseconds after the first screen, for the build's AOT cache training run: the JVM
   * writes the cache when it exits normally.
   */
  fun exitAfterStart(afterMs: Long) {
    thread(isDaemon = true, name = "berill-training-exit") {
      while (!done) {
        Thread.sleep(POLL_MS)
      }
      Thread.sleep(afterMs)
      System.exit(0)
    }
  }

  /** The first frame is on screen, or the retry screen shows: the start did not hang. */
  fun ready() {
    done = true
  }

  private fun report(logs: File, timeout: Long) {
    // The core installs the file log; when it is what hangs, the log is still the console one.
    if (AppLog.sink.location == null)
      runCatching { installFileLog(logs) }
    AppLog.error("startup", "no first frame after ${timeout / 1000.0} s; threads:\n${threadDump()}")
    StartupSplash.fail(I18n.text("startup.hangTitle"), I18n.text("startup.hangDetail"))
    if (DesktopOs.isWindows)
      askToClose(logs)
  }

  /** A system message box: it needs neither the UI thread nor Compose, either of which may be what hangs. */
  private fun askToClose(logs: File) {
    val text = I18n.text("startup.hangDetail") + "\n\n" + I18n.text("startup.hangPrompt")
    val answer = runCatching {
      User32.INSTANCE.MessageBoxW(
        null,
        WString(text),
        WString(I18n.text("startup.hangTitle")),
        MB_YESNO or MB_ICONERROR or MB_SETFOREGROUND,
      )
    }.getOrDefault(0)
    if (done || answer != ID_YES)
      return
    runCatching { ProcessBuilder("explorer.exe", logs.absolutePath).start() }
    Runtime.getRuntime().halt(1)
  }

  internal fun threadDump(): String = Thread.getAllStackTraces().entries
    .sortedBy { (thread, _) -> thread.name }
    .joinToString("\n") { (thread, stack) ->
      buildString {
        append("  \"").append(thread.name).append("\" ").append(thread.state)
        stack.take(MAX_FRAMES).forEach { append("\n      at ").append(it) }
        if (stack.size > MAX_FRAMES)
          append("\n      … ").append(stack.size - MAX_FRAMES).append(" more")
      }
    }

  /** Overrides [TIMEOUT_MS] in milliseconds, to try the report without a real hang. */
  private const val TIMEOUT_PROPERTY = "berill.startupTimeoutMs"
  private const val TIMEOUT_MS = 15_000L
  private const val POLL_MS = 100L
  private const val MAX_FRAMES = 40
  private const val MB_YESNO = 0x4
  private const val MB_ICONERROR = 0x10
  private const val MB_SETFOREGROUND = 0x10000
  private const val ID_YES = 6
}
