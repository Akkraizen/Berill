package dev.akkraizen.berill.plugins.watching.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.DataCollection
import dev.akkraizen.berill.api.Item
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.ui.BerillIcons
import dev.akkraizen.berill.api.ui.UiText
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.display.Stars
import dev.akkraizen.berill.api.ui.feedback.ProgressLine
import dev.akkraizen.berill.api.ui.interaction.BerillTextField
import dev.akkraizen.berill.api.ui.interaction.DialogKeys
import dev.akkraizen.berill.api.ui.interaction.interactive
import dev.akkraizen.berill.api.ui.layout.BulkAction
import dev.akkraizen.berill.api.ui.layout.CollectionGroup
import dev.akkraizen.berill.api.ui.layout.CollectionModeBar
import dev.akkraizen.berill.api.ui.layout.FieldsRow
import dev.akkraizen.berill.api.ui.layout.GroupedCollection
import dev.akkraizen.berill.api.ui.layout.KanbanBoard
import dev.akkraizen.berill.api.ui.layout.KanbanColumn
import dev.akkraizen.berill.api.ui.layout.ListLayout
import dev.akkraizen.berill.api.ui.layout.ListLayoutKey
import dev.akkraizen.berill.api.ui.layout.ListLayoutSwitcher
import dev.akkraizen.berill.api.ui.layout.ManualOrder
import dev.akkraizen.berill.api.ui.layout.PluginList
import dev.akkraizen.berill.api.ui.layout.TAB_STATISTICS
import dev.akkraizen.berill.api.ui.layout.TabbedPluginList
import dev.akkraizen.berill.api.ui.layout.applyManualOrder
import dev.akkraizen.berill.api.ui.layout.rememberCollectionModes
import dev.akkraizen.berill.api.ui.layout.rememberListLayout
import dev.akkraizen.berill.api.ui.layout.rememberManualOrder
import dev.akkraizen.berill.api.ui.media.Cover
import dev.akkraizen.berill.api.ui.selection.ChoiceChips
import dev.akkraizen.berill.plugins.watching.WatchingPlugin
import dev.akkraizen.berill.plugins.watching.data.ANIME
import dev.akkraizen.berill.plugins.watching.data.MEDIA
import dev.akkraizen.berill.plugins.watching.data.MOVIE
import dev.akkraizen.berill.plugins.watching.data.MediaKind
import dev.akkraizen.berill.plugins.watching.data.PLANNED
import dev.akkraizen.berill.plugins.watching.data.SERIES
import dev.akkraizen.berill.plugins.watching.data.STATUSES
import dev.akkraizen.berill.plugins.watching.data.Title
import dev.akkraizen.berill.plugins.watching.data.WATCHED
import dev.akkraizen.berill.plugins.watching.data.WATCHING
import dev.akkraizen.berill.plugins.watching.data.WatchStatus
import dev.akkraizen.berill.plugins.watching.data.titles
import dev.akkraizen.berill.plugins.watching.i18n.WatchingText

internal val ICONS: Map<WatchStatus, ImageVector> =
  mapOf(
    PLANNED to Icons.Outlined.WatchLater,
    WATCHING to Icons.Outlined.PlayCircle,
    WATCHED to Icons.Outlined.TaskAlt,
  )
private enum class WatchingFilter(val media: MediaKind?) {
  ALL(null),
  ANIME(MediaKind.ANIME),
  MOVIE(MediaKind.MOVIE),
  SERIES(MediaKind.SERIES),
}
private val FILTERS = WatchingFilter.entries
private fun filterLabel(f: WatchingFilter) = f.media?.let(WatchingText::mediaLabel) ?: WatchingText.filterAll()
private fun filterIcon(f: WatchingFilter): ImageVector = f.media?.let(::mediaIcon) ?: Icons.Outlined.AutoAwesome

internal val WATCHING_LAYOUT =
  ListLayoutKey("listLayout", listOf(ListLayout.BOARD, ListLayout.CARDS, ListLayout.ROWS), ListLayout.BOARD)
internal val WATCHING_ORDER = ManualOrder("listOrder")

@Composable
internal fun WatchBoard(ctx: PluginContext) {
  val collection = remember(ctx) { titles(ctx) }
  val all by remember(collection) { collection.observe() }.collectAsState(emptyList())
  var filter by rememberSaveable { mutableStateOf(WatchingFilter.ALL) }
  var adding by remember { mutableStateOf(false) }
  var searching by rememberSaveable { mutableStateOf<String?>(null) }
  val layout = rememberListLayout(ctx, WATCHING_LAYOUT)
  val modes = rememberCollectionModes()
  val manual = rememberManualOrder(ctx, WATCHING_ORDER)
  fun arrange(list: List<Item<Title>>) = if (layout ==
    ListLayout.BOARD
  ) list else applyManualOrder(list, manual) { it.id }

  val shown = if (filter == WatchingFilter.ALL) all else all.filter { it.value.media == filter.media }
  val byStatus = shown.groupBy { it.value.normalizedStatus }
  val planned = arrange(byStatus[PLANNED].orEmpty().sortedBy { it.value.title.lowercase() })
  val watching = arrange(byStatus[WATCHING].orEmpty().sortedByDescending { it.value.started ?: "" })
  val watched = arrange(byStatus[WATCHED].orEmpty().sortedByDescending { it.value.finished ?: "" })

  TabbedPluginList { tab ->
    if (tab == TAB_STATISTICS) {
      item { WatchingStatistics(shown.map { it.value }) }
      return@TabbedPluginList
    }
    item { ChoiceChips(FILTERS, filter, ::filterLabel, { filter = it }, icon = ::filterIcon) }
    item {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // One button for every way to add a title keeps the list a row closer to the top.
        Box(Modifier.weight(1f)) {
          var menu by remember { mutableStateOf(false) }
          FilledTonalButton(onClick = { menu = true }) {
            Ic(BerillIcons.Add, size = 18.dp)
            Spacer(Modifier.width(8.dp))
            Text(WatchingText.add())
          }
          DropdownMenu(menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
              text = { Text(WatchingText.findAnime()) },
              leadingIcon = { Ic(mediaIcon(ANIME)) },
              onClick = {
                menu = false
                searching = "anime"
              },
            )
            DropdownMenuItem(
              text = { Text(WatchingText.findMovieOrSeries()) },
              leadingIcon = { Ic(mediaIcon(MOVIE)) },
              onClick = {
                menu = false
                searching = "kp"
              },
            )
            DropdownMenuItem(
              text = { Text(WatchingText.manually()) },
              leadingIcon = { Ic(Icons.Outlined.Edit) },
              onClick = {
                menu = false
                adding = true
              },
            )
          }
        }
        ListLayoutSwitcher(ctx, WATCHING_LAYOUT, modes.takeIf { layout != ListLayout.BOARD })
        IconButton(onClick = { ctx.nav.openSettings() }) {
          Icon(Icons.Outlined.Settings, contentDescription = WatchingText.sectionSettings())
        }
      }
    }
    if (layout != ListLayout.BOARD && !modes.idle) {
      item {
        CollectionModeBar(modes, statusBulkActions(collection), (watching + planned + watched).map { it.id })
      }
    }
    when (searching) {
      "anime" ->
        item(key = "search-anime") { TitleSearch(ctx, kinopoisk = false) { searching = null } }

      "kp" -> item(key = "search-kp") { TitleSearch(ctx, kinopoisk = true) { searching = null } }
    }
    val plusOne: (String) -> Unit = { id -> collection.get(id)?.let { collection.save(id, it.plusEpisode()) } }
    if (layout != ListLayout.BOARD) {
      item {
        GroupedCollection(
          listOf(
            CollectionGroup(WatchingText.statusLabel(WATCHING), ICONS[WATCHING], watching),
            CollectionGroup(WatchingText.statusLabel(PLANNED), ICONS[PLANNED], planned),
            CollectionGroup(WatchingText.statusLabel(WATCHED), ICONS[WATCHED], watched),
          ),
          layout,
          minCardWidth = 112.dp,
          maxColumns = 12,
          emptyText = WatchingText.empty(),
          id = { it.id },
          modes = modes,
          onReorder = { ids -> WATCHING_ORDER.save(ctx, ids) },
          row = { item ->
            TitleCard(item, onOpen = {
              ctx.nav.open(WatchingPlugin.TITLE_ROUTE + item.id)
            }, onPlusOne = { plusOne(item.id) })
          },
          card = { item, modifier ->
            TitleTile(item, modifier, onOpen = {
              ctx.nav.open(WatchingPlugin.TITLE_ROUTE + item.id)
            }, onPlusOne = { plusOne(item.id) })
          },
        )
      }
    }
    if (layout == ListLayout.BOARD) {
      item {
        KanbanBoard(
          columns = listOf(
            KanbanColumn(
              PLANNED.name,
              WatchingText.statusLabel(PLANNED),
              planned,
              WatchingText.empty(),
              ICONS[PLANNED],
            ),
            KanbanColumn(
              WATCHING.name,
              WatchingText.statusLabel(WATCHING),
              watching,
              WatchingText.empty(),
              ICONS[WATCHING],
            ),
            KanbanColumn(
              WATCHED.name,
              WatchingText.statusLabel(WATCHED),
              watched,
              WatchingText.empty(),
              ICONS[WATCHED],
            ),
          ),
          itemKey = { it.id },
          onMove = { item, statusKey ->
            val status = WatchStatus.entries.first { it.name == statusKey }
            collection
              .get(item.id)
              ?.takeIf { it.normalizedStatus != status }
              ?.let { collection.save(item.id, it.moveTo(status)) }
          },
          card = { item ->
            TitleCard(
              item,
              onOpen = { ctx.nav.open(WatchingPlugin.TITLE_ROUTE + item.id) },
              onPlusOne = {
                collection.get(item.id)?.let { collection.save(item.id, it.plusEpisode()) }
              },
            )
          },
        )
      }
    }
  }

  if (adding)
    AddTitleDialog(
      initialMedia = filter.media ?: ANIME,
      onDismiss = { adding = false },
      onAdd = { t ->
        collection.save(ctx.data.newId(), t.moveTo(t.status))
        adding = false
      },
    )
}

@Composable
private fun TitleTile(item: Item<Title>, modifier: Modifier, onOpen: () -> Unit, onPlusOne: () -> Unit) {
  val t = item.value
  Column(
    modifier.interactive(MaterialTheme.shapes.large, onClick = onOpen),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Box {
      Cover(t.cover, mediaIcon(t.media), Modifier.fillMaxWidth().aspectRatio(2f / 3f), MaterialTheme.shapes.large)
      if (t.isSeries && t.normalizedStatus == WATCHING)
        FilledTonalButton(
          onClick = onPlusOne,
          modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp),
          contentPadding = PaddingValues(horizontal = 10.dp),
        ) {
          Text("+1")
        }
    }
    Text(t.title, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Text(
      listOfNotNull(WatchingText.mediaLabel(t.media), t.year?.toString()).joinToString(" · "),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
    )
    Stars(t.rating)
    if (t.isSeries && t.normalizedStatus != PLANNED) {
      ProgressLine((t.watched ?: 0) / t.episodes!!.toFloat())
      Text("${t.watched ?: 0}/${t.episodes}", style = MaterialTheme.typography.labelSmall)
    }
  }
}

@Composable
private fun TitleCard(item: Item<Title>, onOpen: () -> Unit, onPlusOne: () -> Unit) {
  val t = item.value
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Cover(t.cover, mediaIcon(t.media), Modifier.size(48.dp, 72.dp))
    Column(
      Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        t.title,
        style = MaterialTheme.typography.titleSmall,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.interactive(bleed = 6.dp, onClick = onOpen),
      )
      Text(
        listOfNotNull(WatchingText.mediaLabel(t.media), t.year?.toString())
          .joinToString(" · "),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Stars(t.rating)
      if (t.isSeries && t.normalizedStatus != PLANNED) {
        ProgressLine((t.watched ?: 0) / t.episodes!!.toFloat())
        Text("${t.watched ?: 0}/${t.episodes}", style = MaterialTheme.typography.labelSmall)
      }
    }
    if (t.isSeries && t.normalizedStatus == WATCHING)
      FilledTonalButton(onClick = onPlusOne) { Text("+1") }
  }
}

@Composable
private fun AddTitleDialog(initialMedia: MediaKind, onDismiss: () -> Unit, onAdd: (Title) -> Unit) {
  var name by remember { mutableStateOf("") }
  var media by remember { mutableStateOf(initialMedia) }
  var status by remember { mutableStateOf(PLANNED) }
  var episodes by remember { mutableStateOf("") }
  var year by remember { mutableStateOf("") }
  val confirm: () -> Unit = {
    val eps = if (media == MOVIE) 1 else episodes.toIntOrNull()
    onAdd(
      Title(
        title = name.trim(),
        media = media,
        status = status,
        year = year.toIntOrNull(),
        episodes = eps,
        watched = 0,
      ),
    )
  }
  DialogKeys(onConfirm = confirm, confirmEnabled = name.isNotBlank(), onDismiss = onDismiss)
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(WatchingText.newTitle()) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BerillTextField(
          name,
          { name = it },
          label = { Text(WatchingText.name(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          singleLine = true,
        )
        ChoiceChips(
          MEDIA,
          media,
          { WatchingText.mediaLabel(it) },
          { media = it },
          icon = ::mediaIcon,
        )
        ChoiceChips(
          STATUSES,
          status,
          { WatchingText.statusLabel(it) },
          { status = it },
          icon = { ICONS[it] },
        )
        FieldsRow {
          BerillTextField(
            year,
            { year = it.filter(Char::isDigit).take(4) },
            label = { Text(WatchingText.year(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
          )
          if (media != MOVIE)
            BerillTextField(
              episodes,
              { episodes = it.filter(Char::isDigit) },
              label = { Text(WatchingText.episodes(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              modifier = Modifier.fillMaxWidth(),
            )
        }
      }
    },
    confirmButton = {
      TextButton(enabled = name.isNotBlank(), onClick = confirm) { Text(WatchingText.add()) }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(WatchingText.cancel()) } },
  )
}

/** Bulk actions for the selected items: move them to another status or delete them. */
private fun statusBulkActions(collection: DataCollection<Title>): List<BulkAction> {
  val statusChoices = STATUSES.map { status ->
    WatchingText.statusLabel(status) to { ids: List<String> ->
      ids.forEach { id -> collection.get(id)?.let { collection.save(id, it.moveTo(status)) } }
    }
  }
  return listOf(
    BulkAction(UiText.bulkStatus(), Icons.Outlined.SwapHoriz, choices = statusChoices),
    BulkAction(UiText.bulkDelete(), BerillIcons.Delete, destructive = true) { ids -> ids.forEach(collection::delete) },
  )
}
