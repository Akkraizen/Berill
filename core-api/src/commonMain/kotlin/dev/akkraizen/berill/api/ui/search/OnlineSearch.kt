package dev.akkraizen.berill.api.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.HttpException
import dev.akkraizen.berill.api.HttpFailureKind
import dev.akkraizen.berill.api.NetworkNotAllowedException
import dev.akkraizen.berill.api.i18n.I18n
import dev.akkraizen.berill.api.ui.*
import dev.akkraizen.berill.api.ui.animation.AppearAnimated
import dev.akkraizen.berill.api.ui.cards.SectionCard
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.feedback.color
import dev.akkraizen.berill.api.ui.interaction.BerillTextField
import dev.akkraizen.berill.api.ui.interaction.interactive
import dev.akkraizen.berill.api.ui.layout.FieldWithActions
import dev.akkraizen.berill.api.ui.media.Cover
import dev.akkraizen.berill.api.ui.state.rememberDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException

fun networkErrorText(e: Throwable): String {
  if (e is CancellationException)
    throw e
  val key = when (e) {
    is NetworkNotAllowedException -> return UiText.networkNotAllowed(e.host)()

    is HttpException -> when (e.kind) {
      HttpFailureKind.NETWORK -> "ui.apiNetwork"

      HttpFailureKind.TIMEOUT -> "ui.apiTimeout"

      HttpFailureKind.INVALID_RESPONSE -> "ui.apiInvalidResponse"

      HttpFailureKind.INVALID_REQUEST -> "ui.apiInvalidRequest"

      HttpFailureKind.STATUS -> when (e.status) {
        0 -> "ui.apiFailed"
        401 -> "ui.apiAuth"
        403 -> "ui.apiForbidden"
        404 -> "ui.apiNotFound"
        408 -> "ui.apiTimeout"
        429 -> return UiText.tooManyRequests()
        in 500..599 -> "ui.apiUnavailable"
        else -> return UiText.serverResponded(e.status)()
      }
    }

    is SerializationException -> "ui.apiInvalidResponse"

    else -> "ui.apiFailed"
  }
  return I18n.text(key)
}

@Composable
fun OnlineSearchPanel(
  title: String,
  icon: ImageVector,
  placeholder: String,
  fallbackIcon: ImageVector,
  onClose: () -> Unit,
  search: suspend (String) -> List<SearchHit>,
  onPick: suspend (SearchHit) -> String?,
  errorText: (Throwable) -> String = ::networkErrorText,
  extra: (@Composable () -> Unit)? = null,
  draftKey: String? = null,
) {
  val scope = rememberCoroutineScope()
  var query by (if (draftKey != null) rememberDraft(draftKey) else remember { mutableStateOf("") })
  var loading by remember { mutableStateOf(false) }
  var results by remember { mutableStateOf<List<SearchHit>>(emptyList()) }
  var message by remember { mutableStateOf<String?>(null) }
  var picking by remember { mutableStateOf<String?>(null) }

  fun runSearch() {
    val q = query.trim()
    if (q.isEmpty() || loading)
      return
    loading = true
    message = null
    scope.launch {
      try {
        results = search(q)
        if (results.isEmpty())
          message = UiText.nothingFound()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        results = emptyList()
        message = errorText(e)
      } finally {
        loading = false
      }
    }
  }

  fun pick(hit: SearchHit) {
    if (picking != null)
      return
    picking = hit.ref
    scope.launch {
      try {
        message = onPick(hit)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        message = errorText(e)
      } finally {
        picking = null
      }
    }
  }

  AppearAnimated {
    SectionCard(title, icon, trailing = { CloseSearchButton(onClose) }) {
      SearchField(query, { query = it }, placeholder, loading, ::runSearch)
      extra?.invoke()
      message?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
      SearchResultsGrid(results, fallbackIcon, picking, ::pick)
    }
  }
}

private val RESULT_MIN_WIDTH = 300.dp
private const val MAX_RESULT_COLUMNS = 3

@Composable
private fun CloseSearchButton(onClose: () -> Unit) {
  IconButton(onClick = onClose) {
    Icon(BerillIcons.Close, contentDescription = UiText.closeSearch())
  }
}

@Composable
private fun SearchField(
  query: String,
  onQueryChange: (String) -> Unit,
  placeholder: String,
  loading: Boolean,
  onSearch: () -> Unit,
) {
  FieldWithActions(
    field = {
      BerillTextField(
        query,
        onQueryChange,
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = Modifier.fillMaxWidth(),
        onSubmit = onSearch,
      )
    },
    actions = {
      Button(onClick = onSearch, enabled = !loading && query.isNotBlank()) {
        if (loading)
          CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        else
          Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(UiText.find(), modifier = Modifier.padding(start = 8.dp))
      }
    },
  )
}

/** Lays results out in up to three equal columns, depending on the available width. */
@Composable
private fun SearchResultsGrid(
  results: List<SearchHit>,
  fallbackIcon: ImageVector,
  picking: String?,
  onPick: (SearchHit) -> Unit,
) {
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    val columns = (maxWidth / RESULT_MIN_WIDTH).toInt().coerceIn(1, MAX_RESULT_COLUMNS)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      results.chunked(columns).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          row.forEach { hit ->
            key(hit.ref) {
              AppearAnimated(Modifier.weight(1f)) {
                SearchHitCard(
                  hit = hit,
                  fallbackIcon = fallbackIcon,
                  busy = picking == hit.ref,
                  modifier = Modifier.fillMaxWidth(),
                  onClick = { onPick(hit) },
                )
              }
            }
          }
          repeat(columns - row.size) { Box(Modifier.weight(1f)) }
        }
      }
    }
  }
}

@Composable
private fun SearchHitCard(
  hit: SearchHit,
  fallbackIcon: ImageVector,
  busy: Boolean,
  modifier: Modifier,
  onClick: () -> Unit,
) {
  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerHighest,
    modifier = modifier.interactive(MaterialTheme.shapes.large, onClick = onClick),
  ) {
    Row(
      Modifier.padding(10.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Cover(hit.cover, fallbackIcon, Modifier.size(48.dp, 72.dp))
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          hit.title,
          style = MaterialTheme.typography.titleSmall,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        hit.subtitle?.let {
          Text(
            it,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        hit.meta?.let {
          Text(
            it,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
          )
        }
      }
      if (busy)
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
      else
        Ic(BerillIcons.Add, tint = MaterialTheme.colorScheme.primary)
    }
  }
}
