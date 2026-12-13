package dev.akkraizen.berill.api.ui.selection

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selectableGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.ui.display.Ic

/**
 * Picks one value with a Material 3 Expressive connected button group that fills the row. Buttons get
 * equal widths when the widest label allows it, otherwise widths follow the labels; when even that
 * doesn't fit, the group scrolls sideways, so labels are never cut off.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> ChoiceButtons(
  options: List<T>,
  selected: T,
  label: (T) -> String,
  onSelect: (T) -> Unit,
  modifier: Modifier = Modifier,
  icon: ((T) -> ImageVector?)? = null,
  border: ((T) -> BorderStroke?)? = null,
) {
  val focus = LocalFocusManager.current
  val colors = MaterialTheme.colorScheme
  val gap = ButtonGroupDefaults.ConnectedSpaceBetween
  BoxWithConstraints(modifier) {
    val available = constraints.maxWidth
    Layout(
      content = {
        options.forEachIndexed { index, option ->
          val vector = icon?.invoke(option)
          ToggleButton(
            checked = option == selected,
            onCheckedChange = {
              focus.clearFocus(force = true)
              onSelect(option)
            },
            modifier = Modifier.semantics { role = Role.RadioButton },
            shapes = when {
              options.size == 1 -> ToggleButtonDefaults.shapes()
              index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
              index == options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
              else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            },
            colors = ToggleButtonDefaults.toggleButtonColors(
              containerColor = colors.surfaceContainerHigh,
              contentColor = colors.onSurfaceVariant,
              checkedContainerColor = colors.secondaryContainer,
              checkedContentColor = colors.onSecondaryContainer,
            ),
            border = border?.invoke(option),
          ) {
            if (vector != null) {
              Ic(vector, size = 18.dp)
              Spacer(Modifier.width(ToggleButtonDefaults.IconSpacing))
            }
            Text(label(option), style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
          }
        }
      },
      modifier = Modifier.semantics { selectableGroup() }.horizontalScroll(rememberScrollState()),
    ) { measurables, _ ->
      val spacing = gap.roundToPx()
      val natural = measurables.map { it.maxIntrinsicWidth(Constraints.Infinity) }
      val gaps = spacing * (measurables.size - 1).coerceAtLeast(0)
      val count = natural.size
      val free = if (available == Constraints.Infinity) 0 else available - gaps
      val widths = when {
        count == 0 -> natural

        // Equal widths whenever the widest label still fits in an equal share of the row.
        natural.max() * count <= free -> List(count) { i -> free / count + if (i < free % count) 1 else 0 }

        // Otherwise fill the row, giving every button the same extra room on top of its own width.
        natural.sum() < free -> {
          val extra = free - natural.sum()
          natural.mapIndexed { i, w -> w + extra / count + if (i < extra % count) 1 else 0 }
        }

        else -> natural
      }
      val placeables = measurables.mapIndexed { i, m -> m.measure(Constraints.fixedWidth(widths[i])) }
      val rowHeight = placeables.maxOfOrNull { it.height } ?: 0
      val total = widths.sum() + gaps
      layout(total, rowHeight) {
        var x = 0
        placeables.forEach {
          it.placeRelative(x, (rowHeight - it.height) / 2)
          x += it.width + spacing
        }
      }
    }
  }
}
