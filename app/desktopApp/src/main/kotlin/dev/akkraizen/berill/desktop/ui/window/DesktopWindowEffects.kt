package dev.akkraizen.berill.desktop.ui.window

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.WindowPlacement
import dev.akkraizen.berill.desktop.DesktopOs
import dev.akkraizen.berill.desktop.windows.WindowsFrame
import java.awt.Dimension

@Composable
internal fun FrameWindowScope.DesktopWindowEffects(visible: Boolean, placement: WindowPlacement, caption: CaptionArea) {
  LaunchedEffect(Unit) {
    window.minimumSize = Dimension(480, 360)
    if (DesktopOs.isMac) {
      window.rootPane.putClientProperty("apple.awt.fullWindowContent", true)
      window.rootPane.putClientProperty("apple.awt.transparentTitleBar", true)
      window.rootPane.putClientProperty("apple.awt.windowTitleVisible", false)
    }
  }
  if (WindowsFrame.supported) {
    DisposableEffect(window) {
      val decoration = WindowsFrame.Decoration(window, caption)
      decoration.attach()
      onDispose { decoration.detach() }
    }
  }
  LaunchedEffect(visible, placement) {
    window.setRoundedCorners(rounded = placement == WindowPlacement.Floating)
  }
  LaunchedEffect(visible) {
    if (visible) {
      window.toFront()
      window.requestFocus()
    }
  }
}
