package dev.akkraizen.berill.desktop.windows

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinUser
import dev.akkraizen.berill.desktop.DesktopOs
import dev.akkraizen.berill.desktop.ui.window.CaptionArea
import java.awt.Window
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent

/**
 * Keeps the native Windows frame (shadow, snap layouts, resize borders) but hides its title bar,
 * so the Compose toolbar acts as the caption.
 */
internal class WindowsFrame private constructor(
  private val handle: WinDef.HWND,
  private val caption: CaptionArea,
) : WinUser.WindowProc {
  private val api = WindowFrameApi.INSTANCE
  private var previous: Pointer? = null
  private val children = mutableMapOf<Pointer, ChildProcedure>()

  override fun callback(hwnd: WinDef.HWND, message: Int, wParam: WinDef.WPARAM, lParam: WinDef.LPARAM): WinDef.LRESULT {
    val original = previous ?: return WinDef.LRESULT(0)
    return try {
      when {
        message == WM_NCCALCSIZE && wParam.toLong() != 0L -> calculateSize(original, hwnd, message, wParam, lParam)
        message == WM_NCHITTEST -> hitTest(original, hwnd, message, wParam, lParam)
        message == WM_SIZE -> api.CallWindowProcW(original, hwnd, message, wParam, lParam).also { attachChildren() }
        else -> api.CallWindowProcW(original, hwnd, message, wParam, lParam)
      }
    } catch (_: RuntimeException) {
      api.CallWindowProcW(original, hwnd, message, wParam, lParam)
    }
  }

  private fun calculateSize(
    original: Pointer,
    hwnd: WinDef.HWND,
    message: Int,
    wParam: WinDef.WPARAM,
    lParam: WinDef.LPARAM,
  ): WinDef.LRESULT {
    val proposed = Pointer(lParam.toLong())
    val top = proposed.getInt(RECT_TOP_OFFSET)
    val result = api.CallWindowProcW(original, hwnd, message, wParam, lParam)
    // A maximized window overhangs the screen by the frame thickness, which would otherwise clip the toolbar.
    proposed.setInt(RECT_TOP_OFFSET, if (api.IsZoomed(hwnd)) top + frameThickness() else top)
    return result
  }

  private fun hitTest(
    original: Pointer,
    hwnd: WinDef.HWND,
    message: Int,
    wParam: WinDef.WPARAM,
    lParam: WinDef.LPARAM,
  ): WinDef.LRESULT {
    val standard = api.CallWindowProcW(original, hwnd, message, wParam, lParam)
    if (standard.toInt() != HTCLIENT)
      return standard
    return WinDef.LRESULT(region(lParam).toLong())
  }

  private fun region(lParam: WinDef.LPARAM): Int {
    val packed = lParam.toLong()
    val point = WinDef.POINT(
      (packed and WORD).toInt().toShort().toInt(),
      ((packed shr WORD_BITS) and WORD).toInt().toShort().toInt(),
    )
    api.ScreenToClient(handle, point)
    if (!api.IsZoomed(handle)) {
      val border = frameThickness()
      if (point.y < border)
        return topEdge(point.x, border)
    }
    return if (caption.isCaption(point.x, point.y)) HTCAPTION else HTCLIENT
  }

  private fun topEdge(x: Int, border: Int): Int {
    val client = WinDef.RECT()
    api.GetClientRect(handle, client)
    return when {
      x < border * 2 -> HTTOPLEFT
      x >= client.right - border * 2 -> HTTOPRIGHT
      else -> HTTOP
    }
  }

  private fun frameThickness(): Int {
    val dpi = api.GetDpiForWindow(handle)
    return api.GetSystemMetricsForDpi(SM_CYFRAME, dpi) + api.GetSystemMetricsForDpi(SM_CXPADDEDBORDER, dpi)
  }

  private fun attach() {
    previous = api.SetWindowLongPtrW(handle, GWLP_WNDPROC, this)
    attachChildren()
    refresh()
  }

  /** The Compose canvas is a child window: it must pass caption and border hits through to the frame. */
  private fun attachChildren() {
    api.EnumChildWindows(handle, { child, _ ->
      val key = child.pointer
      if (key != null && key !in children) {
        val procedure = ChildProcedure(child)
        procedure.previous = api.SetWindowLongPtrW(child, GWLP_WNDPROC, procedure)
        if (procedure.previous != null)
          children[key] = procedure
      }
      true
    }, null)
  }

  fun detach() {
    val original = previous ?: return
    children.values.forEach { child -> child.previous?.let { api.SetWindowLongPtrW(child.handle, GWLP_WNDPROC, it) } }
    children.clear()
    api.SetWindowLongPtrW(handle, GWLP_WNDPROC, original)
    previous = null
    refresh()
  }

  private fun refresh() {
    api.SetWindowPos(
      handle,
      null,
      0,
      0,
      0,
      0,
      SWP_NOSIZE or SWP_NOMOVE or SWP_NOZORDER or SWP_NOACTIVATE or SWP_FRAMECHANGED,
    )
  }

  private inner class ChildProcedure(val handle: WinDef.HWND) : WinUser.WindowProc {
    var previous: Pointer? = null

    override fun callback(
      hwnd: WinDef.HWND,
      message: Int,
      wParam: WinDef.WPARAM,
      lParam: WinDef.LPARAM,
    ): WinDef.LRESULT {
      val original = previous ?: return WinDef.LRESULT(0)
      if (message == WM_NCHITTEST) {
        val passThrough = try {
          region(lParam) != HTCLIENT
        } catch (_: RuntimeException) {
          false
        }
        if (passThrough)
          return WinDef.LRESULT(HTTRANSPARENT.toLong())
      }
      return api.CallWindowProcW(original, hwnd, message, wParam, lParam)
    }
  }

  /** Installs the frame once the window has a native handle, and removes it again on [detach]. */
  class Decoration(private val window: Window, private val caption: CaptionArea) {
    private var frame: WindowsFrame? = null
    private val openListener = object : WindowAdapter() {
      override fun windowOpened(event: WindowEvent) = install()
    }

    fun attach() {
      window.addWindowListener(openListener)
      if (window.isShowing)
        install()
    }

    fun detach() {
      window.removeWindowListener(openListener)
      frame?.detach()
      frame = null
    }

    private fun install() {
      if (frame == null)
        frame = WindowsFrame.install(window, caption)
    }
  }

  companion object {
    val supported: Boolean = DesktopOs.isWindows

    fun install(window: Window, caption: CaptionArea): WindowsFrame? {
      if (!supported || !window.isDisplayable)
        return null
      val frame = WindowsFrame(WinDef.HWND(Native.getComponentPointer(window)), caption)
      frame.attach()
      return frame.takeIf { it.previous != null }
    }

    private const val GWLP_WNDPROC = -4
    private const val WM_SIZE = 0x0005
    private const val WM_NCCALCSIZE = 0x0083
    private const val WM_NCHITTEST = 0x0084
    private const val HTTRANSPARENT = -1
    private const val HTCLIENT = 1
    private const val HTCAPTION = 2
    private const val HTTOP = 12
    private const val HTTOPLEFT = 13
    private const val HTTOPRIGHT = 14
    private const val SM_CYFRAME = 33
    private const val SM_CXPADDEDBORDER = 92
    private const val RECT_TOP_OFFSET = 4L
    private const val WORD = 0xFFFFL
    private const val WORD_BITS = 16
    private const val SWP_NOSIZE = 0x0001
    private const val SWP_NOMOVE = 0x0002
    private const val SWP_NOZORDER = 0x0004
    private const val SWP_NOACTIVATE = 0x0010
    private const val SWP_FRAMECHANGED = 0x0020
  }
}
