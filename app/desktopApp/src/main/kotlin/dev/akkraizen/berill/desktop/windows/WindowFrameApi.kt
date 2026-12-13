package dev.akkraizen.berill.desktop.windows

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinUser
import com.sun.jna.win32.StdCallLibrary

@Suppress("FunctionName")
internal interface WindowFrameApi : StdCallLibrary {
  fun SetWindowLongPtrW(hWnd: WinDef.HWND, index: Int, procedure: WinUser.WindowProc): Pointer?

  fun SetWindowLongPtrW(hWnd: WinDef.HWND, index: Int, procedure: Pointer?): Pointer?

  fun CallWindowProcW(
    procedure: Pointer,
    hWnd: WinDef.HWND,
    message: Int,
    wParam: WinDef.WPARAM,
    lParam: WinDef.LPARAM,
  ): WinDef.LRESULT

  fun GetDpiForWindow(hWnd: WinDef.HWND): Int

  fun GetSystemMetricsForDpi(index: Int, dpi: Int): Int

  fun ScreenToClient(hWnd: WinDef.HWND, point: WinDef.POINT): Boolean

  fun GetClientRect(hWnd: WinDef.HWND, rect: WinDef.RECT): Boolean

  fun IsZoomed(hWnd: WinDef.HWND): Boolean

  fun EnumChildWindows(parent: WinDef.HWND, callback: WinUser.WNDENUMPROC, data: Pointer?): Boolean

  fun SetWindowPos(
    hWnd: WinDef.HWND,
    insertAfter: WinDef.HWND?,
    x: Int,
    y: Int,
    width: Int,
    height: Int,
    flags: Int,
  ): Boolean

  companion object {
    val INSTANCE: WindowFrameApi by lazy { Native.load("user32", WindowFrameApi::class.java) }
  }
}
