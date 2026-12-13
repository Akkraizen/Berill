package dev.akkraizen.berill.api.ui.selection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.ui.display.Ic

/** Single-choice selector rendered as a row of buttons: the selected one is filled, the rest are outlined. */
@Composable
fun <T> ChoiceChips(
  options: List<T>,
  selected: T,
  label: (T) -> String,
  onSelect: (T) -> Unit,
  modifier: Modifier = Modifier,
  icon: ((T) -> ImageVector?)? = null,
  fill: Boolean = true,
) {
  // With fill, buttons share the full width; when they do not fit on one line they wrap and every line is stretched.
  FlowRow(
    if (fill) modifier.fillMaxWidth() else modifier,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    options.forEach { option ->
      ChoiceButton(
        text = label(option),
        selected = option == selected,
        icon = icon?.invoke(option),
        onClick = { onSelect(option) },
        modifier = if (fill) Modifier.weight(1f) else Modifier,
      )
    }
  }
}

private val ChoicePadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)

@Composable
fun ChoiceButton(
  text: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  icon: ImageVector? = null,
) {
  val content: @Composable () -> Unit = {
    if (icon != null) {
      Ic(icon, size = 18.dp)
      Spacer(Modifier.width(8.dp))
    }
    Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
  val shape = MaterialTheme.shapes.small
  if (selected)
    FilledTonalButton(onClick, modifier, shape = shape, contentPadding = ChoicePadding) { content() }
  else
    OutlinedButton(onClick, modifier, shape = shape, contentPadding = ChoicePadding) { content() }
}
