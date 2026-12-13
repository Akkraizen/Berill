package dev.akkraizen.berill.desktop.ui.window

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import java.util.concurrent.ConcurrentHashMap

/**
 * Where the native frame treats the title bar as a caption: the bar's bounds minus its interactive controls.
 * Read from the window procedure thread, written from the Compose thread.
 */
class CaptionArea {
  @Volatile
  private var bar = Rect.Zero
  private val controls = ConcurrentHashMap<Any, Rect>()

  fun isCaption(x: Int, y: Int): Boolean {
    val point = Offset(x.toFloat(), y.toFloat())
    if (!bar.contains(point))
      return false
    return controls.values.none { it.contains(point) }
  }

  internal fun placeBar(bounds: Rect) {
    bar = bounds
  }

  internal fun placeControl(key: Any, bounds: Rect) {
    controls[key] = bounds
  }

  internal fun removeControl(key: Any) {
    controls.remove(key)
  }
}

internal fun Modifier.captionBar(area: CaptionArea?): Modifier =
  if (area == null)
    this
  else
    onGloballyPositioned { area.placeBar(it.boundsInWindow()) }

/** Excludes this element from the draggable caption while it is composed. */
@Composable
internal fun Modifier.captionControl(area: CaptionArea?): Modifier {
  if (area == null)
    return this
  val key = remember { Any() }
  DisposableEffect(area, key) {
    onDispose { area.removeControl(key) }
  }
  return onGloballyPositioned { area.placeControl(key, it.boundsInWindow()) }
}
