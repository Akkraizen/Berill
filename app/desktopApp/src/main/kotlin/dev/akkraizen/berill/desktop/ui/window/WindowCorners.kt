package dev.akkraizen.berill.desktop.ui.window

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import java.awt.Window

internal interface DwmApi : Library {
  fun DwmSetWindowAttribute(hwnd: Pointer, attribute: Int, value: Pointer, size: Int): Int

  companion object {
    val INSTANCE: DwmApi by lazy { Native.load("dwmapi", DwmApi::class.java) }
  }
}

private const val DWMWA_WINDOW_CORNER_PREFERENCE = 33
private const val DWMWA_CAPTION_COLOR = 35

private const val DWMWCP_DONOTROUND = 1
private const val DWMWCP_ROUND = 2

internal fun Window.setRoundedCorners(rounded: Boolean) {
  if (!System.getProperty("os.name").orEmpty().startsWith("Windows"))
    return
  runCatching {
    val hwnd = Native.getComponentPointer(this) ?: return
    val preference = IntByReference(if (rounded) DWMWCP_ROUND else DWMWCP_DONOTROUND)
    DwmApi.INSTANCE.DwmSetWindowAttribute(hwnd, DWMWA_WINDOW_CORNER_PREFERENCE, preference.pointer, 4)
  }
}

/**
 * Colours the native title bar that the app's toolbar covers. Windows still lets it through where the rounded top
 * corners begin, a light dot in each, unless it has the toolbar's own colour.
 */
internal fun Window.setCaptionColor(argb: Int) {
  if (!System.getProperty("os.name").orEmpty().startsWith("Windows"))
    return
  runCatching {
    val hwnd = Native.getComponentPointer(this) ?: return
    // COLORREF is 0x00BBGGRR.
    val colorRef = (argb and 0xFF shl 16) or (argb and 0xFF00) or (argb shr 16 and 0xFF)
    DwmApi.INSTANCE.DwmSetWindowAttribute(hwnd, DWMWA_CAPTION_COLOR, IntByReference(colorRef).pointer, 4)
  }
}
