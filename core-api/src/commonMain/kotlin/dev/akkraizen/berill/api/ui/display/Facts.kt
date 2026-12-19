package dev.akkraizen.berill.api.ui.display

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp

/**
 * One short fact of a list row: an icon that says what the value is, and the value.
 * [label] is read by screen readers in place of the icon, e.g. "Quality" for "4/5".
 */
class Fact(val icon: ImageVector, val text: String, val label: String? = null, val color: Color = Color.Unspecified)

/**
 * Secondary details of a list row as icon-and-value pairs instead of one long line joined with " · ".
 * Each pair stays whole and moves to the next line when the row runs out.
 */
@Composable
fun Facts(facts: List<Fact>, modifier: Modifier = Modifier) {
  FlowRow(
    modifier,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    facts.forEach { fact ->
      val color = fact.color.takeOrElse { MaterialTheme.colorScheme.onSurfaceVariant }
      Row(
        Modifier.clearAndSetSemantics {
          contentDescription = listOfNotNull(fact.label, fact.text).joinToString(": ")
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Ic(fact.icon, size = 14.dp, tint = color)
        Text(fact.text, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1)
      }
    }
  }
}

private inline fun Color.takeOrElse(block: () -> Color): Color = if (this == Color.Unspecified) block() else this
