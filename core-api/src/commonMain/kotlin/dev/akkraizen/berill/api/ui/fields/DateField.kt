package dev.akkraizen.berill.api.ui.fields

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import dev.akkraizen.berill.api.ui.UiText
import dev.akkraizen.berill.api.ui.dateInputText
import dev.akkraizen.berill.api.ui.interaction.BerillTextField
import dev.akkraizen.berill.api.ui.toDateOrNull

private fun validDate(text: String): Boolean = text.isBlank() || text.toDateOrNull() != null

@Composable
fun DateField(value: String?, onCommit: (String?) -> Unit, label: String, modifier: Modifier = Modifier) {
  val state =
    rememberCommitState(dateInputText(value), ::dateInputText) {
      if (validDate(it)) onCommit(it.toDateOrNull()?.toString())
    }
  BerillTextField(
    value = state.text,
    onValueChange = { state.text = it },
    label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    placeholder = { Text(UiText.datePlaceholder(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
    trailingIcon = { DatePickerButton(state.text) { state.text = dateInputText(it) } },
    singleLine = true,
    isError = !validDate(state.text),
    modifier = modifier.fillMaxWidth(),
  )
}

@Composable
fun TimeField(
  value: String,
  onChange: (String) -> Unit,
  label: String,
  modifier: Modifier = Modifier,
  isError: Boolean = parseClock(value) == null,
  supportingText: String? = null,
  onSubmit: (() -> Unit)? = null,
) {
  BerillTextField(
    value = value,
    onValueChange = onChange,
    label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    placeholder = { Text("09:00", maxLines = 1) },
    trailingIcon = { TimePickerButton(value, onPick = onChange) },
    singleLine = true,
    isError = isError,
    supportingText = supportingText?.let { { Text(it) } },
    modifier = modifier.fillMaxWidth(),
    onSubmit = onSubmit,
  )
}

/**
 * A date the caller keeps as text. The field shows and takes dates as "17.12.2026", but hands the caller an ISO date
 * ("2026-12-17") as soon as the text is a whole date, and the text as typed until then, so the caller stores ISO and
 * can still tell an unfinished date apart.
 */
@Composable
fun DateTextField(
  value: String,
  onChange: (String) -> Unit,
  label: String,
  modifier: Modifier = Modifier,
  isError: Boolean = value.isNotBlank() && value.toDateOrNull() == null,
  placeholder: String = UiText.datePlaceholder(),
  onSubmit: (() -> Unit)? = null,
) {
  var text by remember { mutableStateOf(dateInputText(value)) }
  var sent by remember { mutableStateOf(value) }
  // A value the caller set itself (a reset, another field) replaces the text; the field's own changes do not.
  if (value != sent) {
    sent = value
    if (value.toDateOrNull() != text.toDateOrNull() || value.isBlank())
      text = dateInputText(value)
  }
  val change: (String) -> Unit = { typed ->
    text = typed
    val out = typed.toDateOrNull()?.toString() ?: typed
    sent = out
    onChange(out)
  }
  BerillTextField(
    value = text,
    onValueChange = change,
    label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    trailingIcon = { DatePickerButton(text) { change(dateInputText(it)) } },
    singleLine = true,
    isError = isError,
    modifier = modifier.fillMaxWidth(),
    onSubmit = onSubmit,
  )
}
