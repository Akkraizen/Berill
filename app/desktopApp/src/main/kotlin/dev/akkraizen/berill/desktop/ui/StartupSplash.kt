package dev.akkraizen.berill.desktop.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import com.sun.jna.Native
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinReg
import dev.akkraizen.berill.api.i18n.I18n
import dev.akkraizen.berill.core.ui.theme.Appearance
import dev.akkraizen.berill.core.ui.theme.ThemeMode
import dev.akkraizen.berill.core.ui.theme.accentColorScheme
import dev.akkraizen.berill.desktop.DesktopOs
import dev.akkraizen.berill.desktop.ui.window.SavedWindow
import dev.akkraizen.berill.desktop.ui.window.WindowPersistence
import dev.akkraizen.berill.desktop.ui.window.screenWorkAreas
import dev.akkraizen.berill.desktop.ui.window.setRoundedCorners
import dev.akkraizen.berill.desktop.windows.WindowFrameApi
import dev.akkraizen.berill.desktop.windows.WindowsFrame
import org.jetbrains.skiko.SystemTheme
import org.jetbrains.skiko.currentSystemTheme
import java.awt.AWTEvent
import java.awt.BasicStroke
import java.awt.Color
import java.awt.EventQueue
import java.awt.Font
import java.awt.Frame
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GraphicsDevice
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.Toolkit
import java.awt.Window
import java.awt.event.AWTEventListener
import java.awt.event.HierarchyEvent
import java.awt.geom.Arc2D
import java.awt.geom.Ellipse2D
import java.awt.geom.RoundRectangle2D
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * The startup screen drawn with plain AWT where the main window will open. Compose needs about a second and a half
 * of class loading before its first frame, while this shows up as soon as AWT is ready; the Compose window takes its
 * place once it is on screen.
 *
 * Plain AWT rather than Swing: AWT components may be created and hidden off the event thread, so the screen neither
 * holds up Compose, which works on that thread, nor waits for it to go away.
 */
internal object StartupSplash {
  @Volatile
  private var window: Window? = null

  /** The app's window, once Windows has created it; it is not on screen yet at that moment. */
  @Volatile
  private var mainWindow: Frame? = null
  private val owned = AtomicBoolean(false)

  /**
   * On Windows the screen becomes an owned window of the app's one as soon as that is created, before it shows: an
   * owned window always stays above its owner and above nothing else, so the screen covers Berill without being on
   * top of other apps, and the app's window can never come up over it half-built.
   */
  private val mainWatcher = AWTEventListener { event ->
    val change = event as? HierarchyEvent
    val frame = change?.component as? Frame
    if (frame != null && change.changeFlags and HierarchyEvent.DISPLAYABILITY_CHANGED.toLong() != 0L &&
      frame.isDisplayable
    ) {
      mainWindow = frame
      window?.let { own(it, frame) }
    }
  }

  /** Opens the screen from a thread of its own, so the caller goes on starting Compose. */
  fun show(appearance: Appearance) {
    val loading = I18n.text("startup.loading")
    thread(isDaemon = true, name = "berill-startup-screen") {
      runCatching {
        if (DesktopOs.isWindows)
          Toolkit.getDefaultToolkit().addAWTEventListener(mainWatcher, AWTEvent.HIERARCHY_EVENT_MASK)
        // Reading the saved window measures the screens, which starts AWT: that belongs here, not on the caller.
        val bounds = boundsFor(WindowPersistence().read())
        val colors = SplashColors(accentColorScheme(appearance, dark(appearance)))
        val splash = SplashWindow(colors, "Berill", loading).apply {
          this.bounds = bounds
          // On top of everything until the app's window exists and owns it (see mainWatcher); elsewhere than on
          // Windows until it is gone. The app's window shows and is activated while still half-built, and
          // anything less would let it come up over the screen.
          isAlwaysOnTop = true
          // The app's window has the system's rounded corners on Windows 11; the startup screen gets them too,
          // before it first shows, so that its square ones do not stand out as it dissolves into the window.
          addNotify()
          setRoundedCorners(true)
          isVisible = true
        }
        window = splash
        mainWindow?.let { own(splash, it) }
        // AWT would paint on the event thread, which Compose keeps busy for the whole start: draw from here instead.
        var full = true
        while (window === splash) {
          splash.drawNow(full)
          full = false
          Thread.sleep(FRAME_MS)
        }
      }
    }
  }

  /**
   * Watches [main] until [close]: if the user switches to another app while Berill starts, the screen stops covering
   * it. A time limit closes the screen in any case.
   */
  fun stayAbove(main: Window) {
    thread(isDaemon = true, name = "berill-startup-above") {
      val deadline = System.nanoTime() + COVER_TIMEOUT_NS
      var active = false
      while (window != null && System.nanoTime() < deadline) {
        if (main.isActive)
          active = true
        else if (active)
          window?.let { runCatching { it.isAlwaysOnTop = false } }
        Thread.sleep(ABOVE_POLL_MS)
      }
      if (!failed)
        close()
    }
  }

  /** Turns the screen into an error that stays until the app is closed: the start hung (see StartupWatchdog). */
  fun fail(title: String, detail: String) {
    failed = true
    window?.let { (it as? SplashWindow)?.failure = title to detail }
  }

  @Volatile
  private var failed = false

  /**
   * Closes the screen. With [fade] it dissolves into the window beneath: slowly at first, so that the app's
   * last layout changes after its first frame happen while the screen still mostly covers them.
   */
  fun close(fade: Boolean = false) {
    if (DesktopOs.isWindows && owned.compareAndSet(false, true))
      runCatching { Toolkit.getDefaultToolkit().removeAWTEventListener(mainWatcher) }
    val current = window ?: return
    window = null
    if (fade && translucent(current)) {
      thread(isDaemon = true, name = "berill-startup-fade") {
        val start = System.nanoTime()
        var progress = 0.0
        while (progress < 1.0) {
          runCatching { current.opacity = (1.0 - progress * progress).toFloat() }
          Thread.sleep(FRAME_MS)
          progress = (System.nanoTime() - start).toDouble() / FADE_NS
        }
        hide(current)
      }
    } else {
      hide(current)
    }
  }

  private fun own(splash: Window, main: Frame) {
    if (!owned.compareAndSet(false, true))
      return
    runCatching { Toolkit.getDefaultToolkit().removeAWTEventListener(mainWatcher) }
    runCatching {
      val owner = Native.getComponentPointer(main) ?: error("The app's window has no handle yet")
      User32.INSTANCE.SetWindowLongPtr(WinDef.HWND(Native.getComponentPointer(splash)), GWLP_HWNDPARENT, owner)
      splash.isAlwaysOnTop = false
    }
  }

  private fun hide(window: Window) {
    runCatching { window.isVisible = false }
    EventQueue.invokeLater { window.dispose() }
  }

  private fun translucent(window: Window): Boolean = runCatching {
    window.graphicsConfiguration.device.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.TRANSLUCENT)
  }.getOrDefault(false)

  private fun dark(appearance: Appearance): Boolean = when (appearance.mode) {
    ThemeMode.Light -> false
    ThemeMode.Dark -> true
    ThemeMode.System -> runCatching { systemDark() }.getOrDefault(false)
  }

  /**
   * On Windows read from the registry, not through Skiko: the main window loads Skiko on the UI thread at the same
   * time, and in the native build loading it from two threads at once hangs both.
   */
  private fun systemDark(): Boolean = if (DesktopOs.isWindows)
    Advapi32Util.registryGetIntValue(WinReg.HKEY_CURRENT_USER, PERSONALIZE_KEY, "AppsUseLightTheme") == 0
  else
    currentSystemTheme == SystemTheme.DARK

  private const val PERSONALIZE_KEY = "Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize"

  /** The visible part of the main window: on Windows its frame keeps invisible resize borders on three sides. */
  private fun boundsFor(saved: SavedWindow?): Rectangle {
    val screens = screenWorkAreas()
    val primary = screens.firstOrNull() ?: Rectangle(0, 0, DEFAULT_WIDTH, DEFAULT_HEIGHT)
    if (saved == null)
      return Rectangle(
        primary.x + (primary.width - DEFAULT_WIDTH) / 2,
        primary.y + (primary.height - DEFAULT_HEIGHT) / 2,
        DEFAULT_WIDTH,
        DEFAULT_HEIGHT,
      ).visibleFrame()
    if (saved.maximized)
      return screens.maxByOrNull { area ->
        val overlap = area.intersection(saved.bounds)
        if (overlap.isEmpty) 0L else overlap.width.toLong() * overlap.height
      } ?: primary
    return saved.bounds.visibleFrame()
  }

  private fun Rectangle.visibleFrame(): Rectangle {
    if (!WindowsFrame.supported)
      return this
    val border = runCatching {
      val api = WindowFrameApi.INSTANCE
      api.GetSystemMetricsForDpi(SM_CXFRAME, BASE_DPI) + api.GetSystemMetricsForDpi(SM_CXPADDEDBORDER, BASE_DPI)
    }.getOrDefault(DEFAULT_BORDER)
    // The frame's outermost pixel is its visible one-pixel border; only the rest of the resize border is invisible.
    val hidden = border - 1
    return Rectangle(x + hidden, y, width - hidden * 2, height - hidden)
  }

  private const val DEFAULT_WIDTH = 1100
  private const val DEFAULT_HEIGHT = 800
  private const val SM_CXFRAME = 32
  private const val SM_CXPADDEDBORDER = 92
  private const val BASE_DPI = 96
  private const val DEFAULT_BORDER = 8
  private const val ABOVE_POLL_MS = 10L
  private const val GWLP_HWNDPARENT = -8
  private const val COVER_TIMEOUT_NS = 30_000_000_000L
  private const val FRAME_MS = 16L
  private const val FADE_NS = 200_000_000L
}

private class SplashColors(scheme: ColorScheme) {
  val surface = Color(scheme.surface.toArgb(), true)
  val onSurface = Color(scheme.onSurface.toArgb(), true)
  val onSurfaceVariant = Color(scheme.onSurfaceVariant.toArgb(), true)
  val primary = Color(scheme.primary.toArgb(), true)
  val mosaic = listOf(
    scheme.primary,
    scheme.tertiary,
    scheme.secondary,
    scheme.tertiaryContainer,
    scheme.primary,
    scheme.secondaryContainer,
    scheme.primaryContainer,
    scheme.secondary,
    scheme.tertiary,
  ).map { Color(it.toArgb(), true) }
}

/** Lays out what the Compose startup screen shows below its title bar, so the swap does not move anything. */
private class SplashWindow(private val colors: SplashColors, private val title: String, private val loading: String) :
  Window(null as Window?) {
  init {
    background = colors.surface
    // It never takes the keyboard: raising it above the main window must not take focus from that window.
    focusableWindowState = false
  }

  override fun update(graphics: Graphics) = paint(graphics)

  @Volatile
  private var spinnerAngle = 90.0
  private var spinnerArea = Rectangle()

  /** A title and a detail shown instead of the loading status and spinner. */
  @Volatile
  var failure: Pair<String, String>? = null
  private var drawnFailure: Pair<String, String>? = null

  /** Draws straight onto the window from the calling thread: everything, or only the turning spinner. */
  fun drawNow(full: Boolean) {
    val graphics = runCatching { getGraphics() }.getOrNull() ?: return
    try {
      val failure = failure
      if (failure != null && failure === drawnFailure)
        return
      drawnFailure = failure
      if (full || failure != null)
        paint(graphics)
      else
        spinner(graphics as Graphics2D)
    } finally {
      graphics.dispose()
    }
    spinnerAngle = (spinnerAngle - SPINNER_STEP) % 360.0
  }

  private val titleFont = Font(Font.SANS_SERIF, Font.PLAIN, 32)
  private val bodyFont = Font(Font.SANS_SERIF, Font.PLAIN, 16)

  override fun paint(graphics: Graphics) {
    val g = graphics.create() as Graphics2D
    try {
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
      g.color = colors.surface
      g.fillRect(0, 0, width, height)
      val centerX = width / 2.0
      var y = TITLE_BAR + (height - TITLE_BAR - CONTENT_HEIGHT) / 2.0
      mosaic(g, centerX - LOGO / 2.0, y)
      y += LOGO + GAP
      val failure = failure
      if (failure != null) {
        spinnerArea = Rectangle()
        text(g, failure.first, titleFont, colors.onSurface, centerX, y, TITLE_LINE)
        y += TITLE_LINE + GAP
        failure.second.lines().forEach { line ->
          text(g, line, bodyFont, colors.onSurfaceVariant, centerX, y, BODY_LINE)
          y += BODY_LINE
        }
        return
      }
      text(g, title, titleFont, colors.onSurface, centerX, y, TITLE_LINE)
      y += TITLE_LINE + GAP
      text(g, loading, bodyFont, colors.onSurfaceVariant, centerX, y, BODY_LINE)
      y += BODY_LINE + GAP
      spinnerArea =
        Rectangle((centerX - SPINNER / 2.0).toInt() - 1, y.toInt() - 1, SPINNER.toInt() + 3, SPINNER.toInt() + 3)
      spinner(g)
    } finally {
      g.dispose()
    }
  }

  private fun spinner(graphics: Graphics2D) {
    val g = graphics.create() as Graphics2D
    try {
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
      val area = spinnerArea
      if (area.isEmpty)
        return
      g.color = colors.surface
      g.fill(area)
      g.color = colors.primary
      g.stroke = BasicStroke(SPINNER_STROKE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
      val inset = SPINNER_STROKE / 2.0
      val size = SPINNER - inset * 2
      g.draw(Arc2D.Double(area.x + 1 + inset, area.y + 1 + inset, size, size, spinnerAngle, SPINNER_SWEEP, Arc2D.OPEN))
    } finally {
      g.dispose()
    }
  }

  private fun mosaic(g: Graphics2D, left: Double, top: Double) {
    val gap = LOGO / 18.0
    val tile = (LOGO - gap * 2) / 3
    for (i in 0 until 9) {
      val x = left + (i % 3) * (tile + gap)
      val y = top + (i / 3) * (tile + gap)
      g.color = colors.mosaic[i]
      g.fill(
        if (i ==
          4
        ) Ellipse2D.Double(x, y, tile, tile) else RoundRectangle2D.Double(x, y, tile, tile, tile / 2, tile / 2),
      )
    }
  }

  private fun text(g: Graphics2D, value: String, font: Font, color: Color, centerX: Double, top: Double, line: Double) {
    g.font = font
    g.color = color
    val metrics = g.fontMetrics
    val baseline = top + (line - metrics.height) / 2 + metrics.ascent
    g.drawString(value, (centerX - metrics.stringWidth(value) / 2.0).toFloat(), baseline.toFloat())
  }

  private companion object {
    // Mirrors BerillStartup and WindowToolbar: a 64 dp title bar, then a column of logo, title, status and spinner.
    const val TITLE_BAR = 64.0
    const val LOGO = 108.0
    const val GAP = 20.0
    const val TITLE_LINE = 40.0
    const val BODY_LINE = 24.0
    const val SPINNER = 28.0
    const val SPINNER_STROKE = 3f
    const val SPINNER_SWEEP = 270.0
    const val SPINNER_STEP = 6.0
    const val CONTENT_HEIGHT = LOGO + GAP + TITLE_LINE + GAP + BODY_LINE + GAP + SPINNER
  }
}
