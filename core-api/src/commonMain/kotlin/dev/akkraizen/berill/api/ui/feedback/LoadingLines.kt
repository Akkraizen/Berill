package dev.akkraizen.berill.api.ui.feedback

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Grey lines where content is still loading, so that a card does not say "nothing yet" before its data is in.
 * They fade in only after a moment: data that arrives at once replaces them before they ever show.
 */
@Composable
fun LoadingLines(lines: Int = 2, modifier: Modifier = Modifier) {
  var shown by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    delay(SHOW_AFTER_MS)
    shown = true
  }
  val appear by animateFloatAsState(if (shown) 1f else 0f, tween(FADE_MS))
  val pulse by rememberInfiniteTransition().animateFloat(
    initialValue = LOW,
    targetValue = HIGH,
    animationSpec = infiniteRepeatable(tween(PULSE_MS, easing = FastOutSlowInEasing), RepeatMode.Reverse),
  )
  val color = MaterialTheme.colorScheme.onSurface.copy(alpha = pulse)
  Column(
    modifier.fillMaxWidth().padding(vertical = 6.dp).alpha(appear),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    repeat(lines) { index ->
      Box(
        Modifier
          .fillMaxWidth(WIDTHS[index % WIDTHS.size])
          .height(14.dp)
          .background(color, RoundedCornerShape(7.dp)),
      )
    }
  }
}

private val WIDTHS = listOf(0.9f, 0.65f, 0.8f)
private const val SHOW_AFTER_MS = 150L
private const val FADE_MS = 200
private const val PULSE_MS = 900
private const val LOW = 0.06f
private const val HIGH = 0.12f
