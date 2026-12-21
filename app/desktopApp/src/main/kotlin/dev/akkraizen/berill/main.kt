package dev.akkraizen.berill

import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.background
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.isTraySupported
import dev.akkraizen.berill.api.i18n.I18n
import dev.akkraizen.berill.api.runCatchingCancellable
import dev.akkraizen.berill.api.ui.interaction.HotKeys
import dev.akkraizen.berill.api.ui.interaction.ShortcutCapture
import dev.akkraizen.berill.core.BerillCore
import dev.akkraizen.berill.core.BuildInfo
import dev.akkraizen.berill.core.DesktopProfile
import dev.akkraizen.berill.core.connections.ConnectionSearch
import dev.akkraizen.berill.core.connections.ConnectionSyncStatus
import dev.akkraizen.berill.core.connections.ConnectionTools
import dev.akkraizen.berill.core.connections.handleShortcut
import dev.akkraizen.berill.core.createDesktopCore
import dev.akkraizen.berill.core.external.PLUGIN_RUNNER_FLAG
import dev.akkraizen.berill.core.external.runPluginRunner
import dev.akkraizen.berill.core.files.DesktopImagePicker
import dev.akkraizen.berill.core.log.AppLog
import dev.akkraizen.berill.core.platform.DesktopIntegration
import dev.akkraizen.berill.core.secure.DesktopVault
import dev.akkraizen.berill.core.ui.startup.BerillStartup
import dev.akkraizen.berill.core.ui.theme.Appearance
import dev.akkraizen.berill.core.ui.theme.cachedDesktopAppearance
import dev.akkraizen.berill.desktop.DesktopOs
import dev.akkraizen.berill.desktop.SingleInstance
import dev.akkraizen.berill.desktop.createDesktopIntegration
import dev.akkraizen.berill.desktop.macos.MacAppHandlers
import dev.akkraizen.berill.desktop.ui.BerillIcon
import dev.akkraizen.berill.desktop.NativeRuntime
import dev.akkraizen.berill.desktop.StartupWatchdog
import dev.akkraizen.berill.desktop.ui.StartupSplash
import dev.akkraizen.berill.desktop.ui.tray.BerillTray
import dev.akkraizen.berill.desktop.ui.window.CaptionArea
import dev.akkraizen.berill.desktop.ui.window.DesktopWindowEffects
import dev.akkraizen.berill.desktop.ui.window.WindowResizeEdges
import dev.akkraizen.berill.desktop.ui.window.WindowTitleBar
import dev.akkraizen.berill.desktop.ui.window.captionControl
import dev.akkraizen.berill.desktop.ui.window.rememberPersistentWindowState
import dev.akkraizen.berill.desktop.ui.window.setCaptionColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.toArgb
import dev.akkraizen.berill.desktop.windows.BACKGROUND_FLAG
import dev.akkraizen.berill.desktop.windows.WindowsFrame
import dev.akkraizen.berill.mcp.EmbeddedMcp
import dev.akkraizen.berill.mcp.runMcpBridge
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext

fun main(args: Array<String>) {
  NativeRuntime.configure()
  if (args.firstOrNull() == PLUGIN_RUNNER_FLAG)
    return runPluginRunner()
  val dir = DesktopProfile.directory()
  if (args.firstOrNull() == EmbeddedMcp.BRIDGE_FLAG)
    return runMcpBridge(dir, DesktopVault(File(dir, "secrets")), appLauncher()?.let { launcher -> { startInBackground(launcher) } })
  val background = BACKGROUND_FLAG in args
  if (DesktopOs.isMac)
    System.setProperty("apple.awt.application.appearance", "system")
  val instance = SingleInstance.acquire(dir, notify = !background) ?: return
  val desktop = createDesktopIntegration(dir, onHotkey = instance::activate)
  val cached = cachedDesktopAppearance()
  I18n.language = cached.appLanguage
  // The core loads while AWT and Compose build the first frame, so the app is ready about when its window shows.
  val preload = CoroutineScope(Dispatchers.IO).async { createCore(desktop, dir) }
  if (!background) {
    StartupSplash.show(cached)
    StartupWatchdog.watch(File(dir, "logs"))
  }
  System.getProperty(TRAINING_EXIT_PROPERTY)?.toLongOrNull()?.let(StartupWatchdog::exitAfterStart)
  app(instance, desktop, dir, background, preload, cached)
}

private const val FIRST_FRAME_TIMEOUT_MS = 5_000L
private const val SETTLE_MS = 100L
private const val REVEAL_MS = 150

/** Set by the build's AOT cache training run: the app exits this many milliseconds after its first screen. */
private const val TRAINING_EXIT_PROPERTY = "berill.trainingExitMs"

/** What starts the app: the installed launcher, or the native build's own executable when it is not installed. */
private fun appLauncher(): String? =
  System.getProperty("jpackage.app-path")?.takeIf { File(it).isFile } ?: NativeRuntime.executable?.path

private fun startInBackground(launcher: String) {
  ProcessBuilder(launcher, BACKGROUND_FLAG)
    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
    .redirectError(ProcessBuilder.Redirect.DISCARD)
    .start()
    .outputStream
    .close()
}

private fun createCore(desktop: DesktopIntegration, dir: File): BerillCore =
  createDesktopCore(BerillPlugins, desktop) { core -> EmbeddedMcp(core, dir, appLauncher()) }.also { core ->
    // A fresh development profile starts filled with sample data instead of onboarding into an empty app.
    if (DesktopProfile.isDevelopment) {
      runCatching { DemoData.seedIfEmpty(core) }
        .onFailure { AppLog.error("demo", "seeding failed", it) }
    }
  }

private fun app(
  instance: SingleInstance,
  desktop: DesktopIntegration,
  dir: File,
  background: Boolean,
  preload: Deferred<BerillCore>,
  cached: Appearance
) =
  application {
    var core by remember { mutableStateOf<BerillCore?>(null) }
    val persistentWindow = rememberPersistentWindowState()
    val state = persistentWindow.state
    val trayAvailable = remember { isTraySupported }
    var windowVisible by remember { mutableStateOf(!(background && trayAvailable)) }
    val exit: () -> Unit = {
      StartupSplash.close()
      persistentWindow.save()
      core?.mcp?.stop()
      exitApplication()
    }
    LaunchedEffect(core) {
      core?.updates?.exitRequested?.collect { requested -> if (requested) exit() }
    }
    // The AWT startup screen covers the window until the app has drawn its first full frame, so a half-built one
    // (Compose's own loading screen, the native title bar before the custom frame) never shows; if loading fails
    // it goes at once to uncover the retry screen. The MCP server waits for that frame too, so that it does not
    // hold up the first screen; a hidden window may never draw, hence the time limit.
    LaunchedEffect(core) {
      val ready = core ?: return@LaunchedEffect
      if (windowVisible) {
        withTimeoutOrNull(FIRST_FRAME_TIMEOUT_MS) {
          withFrameNanos { }
          withFrameNanos { }
        }
        // The home cards fill in over the next few frames as their data arrives; they settle under the screen.
        delay(SETTLE_MS)
      }
      StartupWatchdog.ready()
      StartupSplash.close(fade = true)
      withContext(Dispatchers.IO) { ready.startMcp() }
    }
    LaunchedEffect(Unit) {
      if (runCatchingCancellable { preload.await() }.isFailure) {
        StartupWatchdog.ready()
        StartupSplash.close(fade = true)
      }
    }
    val closeWindow: () -> Unit = {
      persistentWindow.save()
      if (trayAvailable)
        windowVisible = false
      else
        exit()
    }
    val restoreWindow: () -> Unit = {
      state.isMinimized = false
      windowVisible = true
    }
    if (DesktopOs.isMac)
      MacAppHandlers(onReopen = restoreWindow, onQuit = { persistentWindow.save() })
    val activations by instance.activations.collectAsState()
    LaunchedEffect(activations) {
      if (activations > 0)
        restoreWindow()
    }
    val appearance = core?.appearance?.state?.collectAsState()?.value ?: cached
    // The tray waits for the window's first frame so that it does not delay it; a hidden start needs it at once.
    var firstFrame by remember { mutableStateOf(false) }
    if (firstFrame || !windowVisible)
      BerillTray(
        appearance = appearance,
        // Like a second launch: shows the window and also brings it forward when other windows cover it.
        onOpen = instance::activate,
        onExit = exit
      )
    Window(
      onCloseRequest = closeWindow,
      visible = windowVisible,
      title = "Berill ${BuildInfo.VERSION_NAME}" + if (DesktopProfile.isDevelopment) " (dev)" else "",
      icon = BerillIcon,
      state = state,
      undecorated = !DesktopOs.isMac && !WindowsFrame.supported,
      onPreviewKeyEvent = { e ->
        when {
          ShortcutCapture.active || e.type != KeyEventType.KeyDown -> false
          core?.handleShortcut(e) == true -> true
          e.key == Key.Escape -> core?.onEscapeKey() ?: false
          e.key == Key.Enter || e.key == Key.NumPadEnter -> core?.connections?.searchOpen?.value != true && !HotKeys.isTextInputFocused
          else -> false
        }
      }
    ) {
      val caption = remember { CaptionArea() }
      LaunchedEffect(Unit) {
        StartupSplash.stayAbove(window)
        withFrameNanos { }
        firstFrame = true
      }
      DesktopWindowEffects(visible = windowVisible, placement = state.placement, caption = caption)
      // Shown again from the tray, the window dissolves in from its background colour instead of appearing at
      // once: a cover of that colour goes over the content as the window hides, and fades away once it is back.
      // The first start has the startup screen for this.
      var surface by remember { mutableStateOf(Color.Unspecified) }
      val cover = remember { Animatable(0f) }
      LaunchedEffect(windowVisible) {
        if (!windowVisible)
          cover.snapTo(1f)
        else if (cover.value > 0f)
          cover.animateTo(0f, tween(REVEAL_MS))
      }
      LaunchedEffect(activations) {
        if (activations > 0) {
          window.toFront()
          window.requestFocus()
        }
      }
      Box(Modifier.fillMaxSize()) {
        BerillStartup(
          initialAppearance = cached,
          load = {
            runCatchingCancellable { preload.await() }.getOrNull()
              ?: withContext(Dispatchers.IO) { createCore(desktop, dir) }
          },
          onReady = { core = it },
          windowChrome = { title ->
            val toolbar = MaterialTheme.colorScheme.surface
            LaunchedEffect(toolbar) { window.setCaptionColor(toolbar.toArgb()) }
            SideEffect { surface = toolbar }
            WindowTitleBar(title = title, state = state, onClose = closeWindow, caption = caption, actions = {
              core?.let { ready ->
                val onboarded by ready.onboarded.collectAsState()
                val focusedNote by ready.focusedNote.collectAsState()
                if (onboarded && focusedNote == null)
                  ConnectionTools(ready, compact = true, showSearch = false)
              }
            }, search = { compact ->
              core?.let { ready ->
                val onboarded by ready.onboarded.collectAsState()
                val focusedNote by ready.focusedNote.collectAsState()
                if (onboarded && focusedNote == null)
                  Box(Modifier.captionControl(caption)) { ConnectionSearch(ready, compact) }
              }
            }, status = {
              core?.let { ready ->
                val onboarded by ready.onboarded.collectAsState()
                val focusedNote by ready.focusedNote.collectAsState()
                if (onboarded && focusedNote == null)
                  Box(Modifier.captionControl(caption)) { ConnectionSyncStatus(ready) }
              }
            })
          },
          overlay = { DesktopImagePicker.Content() }
        )
        if (!DesktopOs.isMac && !WindowsFrame.supported && state.placement == WindowPlacement.Floating)
          WindowResizeEdges()
        if (cover.value > 0f && surface.isSpecified)
          Box(Modifier.fillMaxSize().background(surface.copy(alpha = cover.value)))
      }
    }
  }
