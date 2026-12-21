package dev.akkraizen.berill.desktop.ui.tray

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.unit.IntOffset
import java.awt.EventQueue
import java.awt.MouseInfo
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.beans.PropertyChangeListener

/**
 * Mouse handling the AWT tray icon lacks on Windows. There its action fires only on a double click, while a
 * Windows tray icon is expected to open its app on a single click; the right button opens the app's own menu.
 * [tooltip] finds the icon among the tray's.
 */
@Composable
internal fun TrayPointerEvents(tooltip: String, onOpen: () -> Unit, onContextMenu: (IntOffset) -> Unit) {
  val currentOnOpen by rememberUpdatedState(onOpen)
  val currentOnContextMenu by rememberUpdatedState(onContextMenu)
  DisposableEffect(Unit) {
    val systemTray = SystemTray.getSystemTray()
    var attached: TrayIcon? = null
    var disposed = false
    val mouseListener = object : MouseAdapter() {
      override fun mouseClicked(event: MouseEvent) {
        if (event.button == MouseEvent.BUTTON1 && event.clickCount == 1)
          currentOnOpen()
      }

      override fun mouseReleased(event: MouseEvent) {
        if (event.button == MouseEvent.BUTTON3 || event.isPopupTrigger) {
          val pointer = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull()
          currentOnContextMenu(pointer?.let { IntOffset(it.x, it.y) } ?: IntOffset(event.x, event.y))
        }
      }
    }

    fun attach() {
      val icon = systemTray.trayIcons.singleOrNull { it.toolTip == tooltip }
      if (icon === attached)
        return
      attached?.removeMouseListener(mouseListener)
      attached = icon
      icon?.addMouseListener(mouseListener)
    }

    fun scheduleAttach() {
      EventQueue.invokeLater { if (!disposed) attach() }
    }

    val trayListener = PropertyChangeListener { scheduleAttach() }
    systemTray.addPropertyChangeListener("trayIcons", trayListener)
    scheduleAttach()
    onDispose {
      disposed = true
      systemTray.removePropertyChangeListener("trayIcons", trayListener)
      attached?.removeMouseListener(mouseListener)
    }
  }
}
