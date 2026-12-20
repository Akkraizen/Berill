package dev.akkraizen.berill.api.ui.feedback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * A list with nothing in it yet: an icon saying what the list holds, a line of explanation and,
 * where there is one, the action that fills it. For a whole screen or section; a short gap inside
 * a card stays an [EmptyHint].
 */
@Composable
fun EmptyState(
  icon: ImageVector,
  text: String,
  modifier: Modifier = Modifier,
  actionLabel: String? = null,
  onAction: (() -> Unit)? = null,
) {
  val colors = MaterialTheme.colorScheme
  Column(
    modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Surface(shape = CircleShape, color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
      Icon(icon, contentDescription = null, modifier = Modifier.padding(14.dp).size(28.dp))
    }
    Text(
      text,
      modifier = Modifier.widthIn(max = 420.dp),
      style = MaterialTheme.typography.bodyMedium,
      color = colors.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
    if (actionLabel != null && onAction != null)
      FilledTonalButton(onClick = onAction) { Text(actionLabel) }
  }
}
