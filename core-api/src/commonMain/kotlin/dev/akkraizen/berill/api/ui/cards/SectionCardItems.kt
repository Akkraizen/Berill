package dev.akkraizen.berill.api.ui.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.ui.layout.LocalCompactLayout
import dev.akkraizen.berill.api.ui.layout.PluginList
import dev.akkraizen.berill.api.ui.layout.pluginListGap

/**
 * A [SectionCard] whose rows are items of the surrounding [PluginList] rather than one Column: only the
 * rows on screen are composed and laid out, and a change to one row recomposes that row alone. It looks
 * like a SectionCard holding the same rows. Use it for lists that grow with the user's data (operations
 * of a month, an exercise catalogue); a handful of fixed rows is simpler in a plain SectionCard.
 *
 * [key] tells this card's items apart from other items of the list; [itemKey] must be unique within
 * [items]. [empty] fills the card when [items] is empty. With [animated], rows that come, go or move
 * (when a filter changes) fade and slide instead of jumping.
 */
fun <T> LazyListScope.sectionCardItems(
  key: String,
  title: String?,
  items: List<T>,
  itemKey: (T) -> Any,
  icon: ImageVector? = null,
  trailing: (@Composable () -> Unit)? = null,
  empty: (@Composable ColumnScope.() -> Unit)? = null,
  animated: Boolean = false,
  row: @Composable (T) -> Unit,
) {
  val headerOnly = items.isEmpty()
  item(key = "$key:header", contentType = "sectionCardHeader") {
    CardSegment(first = true, last = headerOnly, if (animated) Modifier.animateItem() else Modifier) {
      if (title != null || trailing != null)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          SectionTitle(title, icon, trailing)
        }
      if (headerOnly)
        empty?.invoke(this)
    }
  }
  itemsIndexed(items, key = { _, item -> "$key:${itemKey(item)}" }, contentType = { _, _ -> "sectionCardRow" }) {
      index,
      item,
    ->
    CardSegment(first = false, last = index == items.lastIndex, if (animated) Modifier.animateItem() else Modifier) {
      row(item)
    }
  }
}

/**
 * One horizontal slice of a card. Every slice but the first reaches up over the list's gap above it, so
 * its top meets the bottom of the slice above and the slices join into one surface.
 */
@Composable
private fun CardSegment(
  first: Boolean,
  last: Boolean,
  modifier: Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  val compact = LocalCompactLayout.current
  val padding = if (compact) 12.dp else 18.dp
  val rowGap = if (compact) 6.dp else 10.dp
  val gap = pluginListGap()
  val corners = MaterialTheme.shapes.extraLarge
  val none = CornerSize(0)
  val shape: Shape = when {
    first && last -> corners
    first -> corners.copy(bottomStart = none, bottomEnd = none)
    last -> corners.copy(topStart = none, topEnd = none)
    else -> RectangleShape
  }
  Surface(
    modifier.fillMaxWidth().let { if (first) it else it.overlapAbove(gap) },
    shape = shape,
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
  ) {
    Column(
      Modifier.padding(
        start = padding,
        end = padding,
        top = if (first) padding else rowGap,
        bottom = if (last) padding else 0.dp,
      ),
      verticalArrangement = Arrangement.spacedBy(rowGap),
      content = content,
    )
  }
}

/** Draws the content [gap] higher than its slot and takes that much less height, covering the gap above. */
private fun Modifier.overlapAbove(gap: Dp) = layout { measurable, constraints ->
  val shift = gap.roundToPx()
  val placeable = measurable.measure(constraints)
  layout(placeable.width, (placeable.height - shift).coerceAtLeast(0)) { placeable.place(0, -shift) }
}
