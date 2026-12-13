package dev.akkraizen.berill.api.ui.interaction

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.ui.animation.BerillMotion
import dev.akkraizen.berill.api.ui.display.Ic
import kotlinx.coroutines.launch
import kotlin.math.abs

class RowSwipeAction(
  val label: String,
  val icon: ImageVector,
  val color: Color? = null,
  val destructive: Boolean = false,
  val run: () -> Unit,
)

/** Swiping a row right runs [start], swiping it left runs [end]; the action is shown behind the row while dragging. */
@Composable
fun SwipeActions(
  start: RowSwipeAction? = null,
  end: RowSwipeAction? = null,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  shape: Shape = MaterialTheme.shapes.medium,
  surface: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
  content: @Composable () -> Unit,
) {
  if (!enabled || (start == null && end == null)) {
    Box(modifier) { content() }
    return
  }
  val offset = remember { Animatable(0f) }
  val scope = rememberCoroutineScope()
  var width by remember { mutableIntStateOf(0) }
  val toStart by rememberUpdatedState(start)
  val toEnd by rememberUpdatedState(end)
  val shown = when {
    offset.value > 0 -> start
    offset.value < 0 -> end
    else -> null
  }
  Box(modifier.onSizeChanged { width = it.width }) {
    if (shown != null)
      SwipeBackground(shown, offset.value, shape)
    Box(
      Modifier
        .graphicsLayer { translationX = offset.value }
        .then(if (offset.value != 0f) Modifier.clip(shape).background(surface) else Modifier)
        .pointerInput(Unit) {
          val limit = SWIPE_THRESHOLD.toPx()
          detectHorizontalDragGestures(
            onDragEnd = {
              val value = offset.value
              scope.launch { finishSwipe(offset, value, if (value > 0) toStart else toEnd, limit, width) }
            },
            onDragCancel = { scope.launch { offset.animateTo(0f, BerillMotion.spatial()) } },
          ) { change, amount ->
            val next = offset.value + amount
            val allowed = (next > 0 && toStart != null) || (next < 0 && toEnd != null) || next == 0f
            if (!allowed)
              return@detectHorizontalDragGestures
            change.consume()
            val maxDrag = width * MAX_DRAG_FRACTION
            scope.launch { offset.snapTo(next.coerceIn(-maxDrag, maxDrag)) }
          }
        },
    ) { content() }
  }
}

private val SWIPE_THRESHOLD = 96.dp
private const val MAX_DRAG_FRACTION = 0.6f

/** Runs the action when the row went past [limit]; a destructive one first slides the row away. */
private suspend fun finishSwipe(
  offset: Animatable<Float, AnimationVector1D>,
  value: Float,
  action: RowSwipeAction?,
  limit: Float,
  width: Int,
) {
  if (action != null && abs(value) >= limit) {
    if (action.destructive)
      offset.animateTo(if (value > 0) width.toFloat() else -width.toFloat(), BerillMotion.effects())
    action.run()
  }
  offset.animateTo(0f, BerillMotion.spatial())
}

/** The action behind a dragged row; it brightens once letting go would run it. */
@Composable
private fun BoxScope.SwipeBackground(action: RowSwipeAction, offset: Float, shape: Shape) {
  val colors = MaterialTheme.colorScheme
  val tint = action.color ?: if (action.destructive) colors.error else colors.primary
  val armed = abs(offset) >= with(LocalDensity.current) { SWIPE_THRESHOLD.toPx() }
  Row(
    Modifier.matchParentSize()
      .clip(shape)
      .background(tint.copy(alpha = if (armed) 0.28f else 0.14f))
      .padding(horizontal = 18.dp),
    horizontalArrangement = if (offset > 0) Arrangement.Start else Arrangement.End,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (offset < 0)
      SwipeLabel(action.label, tint, Modifier.padding(end = 8.dp))
    Ic(action.icon, size = 22.dp, tint = tint)
    if (offset > 0)
      SwipeLabel(action.label, tint, Modifier.padding(start = 8.dp))
  }
}

@Composable
private fun SwipeLabel(label: String, color: Color, modifier: Modifier) {
  Text(label, style = MaterialTheme.typography.labelLarge, color = color, modifier = modifier)
}
