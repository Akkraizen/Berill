package dev.akkraizen.berill.api.ui.selection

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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.ui.display.Ic

/**
 * Single-choice selector rendered as a row of buttons: the selected one is filled, the rest are outlined.
 *
 * Buttons keep the width their labels need and wrap onto the next line when the row runs out, so a
 * label is never cut off. With [fill], each line is stretched to the full width: buttons get equal
 * widths when the widest of the line fits an equal share, otherwise every button gets the same extra room.
 */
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
  Layout(
    content = {
      options.forEach { option ->
        ChoiceButton(
          text = label(option),
          selected = option == selected,
          icon = icon?.invoke(option),
          onClick = { onSelect(option) },
        )
      }
    },
    modifier = if (fill) modifier.fillMaxWidth() else modifier,
  ) { measurables, constraints ->
    val gap = ChoiceGap.roundToPx()
    val available = constraints.maxWidth
    val natural = measurables.map { it.maxIntrinsicWidth(Constraints.Infinity) }
    val lines = chipLines(natural, gap, available)
    val widths = IntArray(natural.size)
    lines.forEach { line ->
      val own = line.map { natural[it].coerceAtMost(available) }
      val free = if (!fill || available == Constraints.Infinity) 0 else available - gap * (line.size - 1)
      val sized = when {
        free <= 0 -> own

        own.max() * line.size <= free -> List(line.size) { i -> free / line.size + if (i < free % line.size) 1 else 0 }

        else -> {
          val extra = (free - own.sum()).coerceAtLeast(0)
          own.mapIndexed { i, w -> w + extra / line.size + if (i < extra % line.size) 1 else 0 }
        }
      }
      line.forEachIndexed { i, index -> widths[index] = sized[i] }
    }
    val placeables = measurables.mapIndexed { i, m -> m.measure(Constraints.fixedWidth(widths[i])) }
    val heights = lines.map { line -> line.maxOf { placeables[it].height } }
    val width = if (fill && available != Constraints.Infinity) {
      available
    } else {
      lines.maxOfOrNull { line -> line.sumOf { widths[it] } + gap * (line.size - 1) } ?: 0
    }
    val height = heights.sum() + gap * (lines.size - 1).coerceAtLeast(0)
    layout(width, height) {
      var y = 0
      lines.forEachIndexed { row, line ->
        var x = 0
        line.forEach { index ->
          val placeable = placeables[index]
          placeable.placeRelative(x, y + (heights[row] - placeable.height) / 2)
          x += placeable.width + gap
        }
        y += heights[row] + gap
      }
    }
  }
}

private val ChoiceGap = 8.dp

/** Splits buttons of the given widths into lines no wider than [available], in order. */
internal fun chipLines(widths: List<Int>, gap: Int, available: Int): List<List<Int>> {
  val lines = mutableListOf<MutableList<Int>>()
  var used = 0
  widths.forEachIndexed { index, width ->
    val line = lines.lastOrNull()
    if (line == null || used + gap + width > available) {
      lines += mutableListOf(index)
      used = width
    } else {
      line += index
      used += gap + width
    }
  }
  return lines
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
