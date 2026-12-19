package dev.akkraizen.berill.api.ui.selection

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.ui.*
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.interaction.BerillTextField

@Composable
fun <T> DropdownField(
  label: String,
  options: List<T>,
  selected: T?,
  text: (T) -> String,
  onSelect: (T) -> Unit,
  modifier: Modifier = Modifier,
  icon: ((T) -> ImageVector?)? = null,
) {
  var open by remember { mutableStateOf(false) }
  var anchorWidth by remember { mutableIntStateOf(0) }
  val density = LocalDensity.current
  val selectedIcon = if (selected != null) icon?.invoke(selected) else null
  Box(modifier.onSizeChanged { anchorWidth = it.width }) {
    // Drawn as a read-only outlined field so it lines up with the text and date fields beside it;
    // the label sits in the border once a value is chosen.
    BerillTextField(
      if (selected == null) "" else text(selected),
      {},
      readOnly = true,
      label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
      leadingIcon = selectedIcon?.let { { Ic(it, size = 18.dp) } },
      trailingIcon = { Ic(BerillIcons.Dropdown) },
      // A narrow field wraps a long value onto a second line rather than cutting it off.
      maxLines = 2,
      modifier = Modifier.fillMaxWidth(),
    )
    // Covers the field so a click anywhere opens the menu instead of placing a text cursor.
    Box(
      Modifier
        .matchParentSize()
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          role = Role.DropdownList,
        ) { open = true },
    )
    DropdownMenu(
      expanded = open,
      onDismissRequest = { open = false },
      modifier = (
        if (anchorWidth >
          0
        ) Modifier.width(with(density) { anchorWidth.toDp() }) else Modifier
        ).heightIn(max = 280.dp),
    ) {
      options.forEach { option ->
        val optionIcon = icon?.invoke(option)
        DropdownMenuItem(
          text = { Text(text(option)) },
          onClick = {
            onSelect(option)
            open = false
          },
          leadingIcon = if (optionIcon != null) {
            { Ic(optionIcon) }
          } else
            null,
        )
      }
    }
  }
}
