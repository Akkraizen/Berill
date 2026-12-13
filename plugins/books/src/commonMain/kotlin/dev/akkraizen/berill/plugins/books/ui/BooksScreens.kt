package dev.akkraizen.berill.plugins.books.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.DataCollection
import dev.akkraizen.berill.api.Item
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.migrateSecretFromSettings
import dev.akkraizen.berill.api.ui.BerillIcons
import dev.akkraizen.berill.api.ui.UiText
import dev.akkraizen.berill.api.ui.cards.SectionCard
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.display.Stars
import dev.akkraizen.berill.api.ui.fields.CommitTextField
import dev.akkraizen.berill.api.ui.interaction.BerillTextField
import dev.akkraizen.berill.api.ui.interaction.DialogKeys
import dev.akkraizen.berill.api.ui.interaction.interactive
import dev.akkraizen.berill.api.ui.layout.BulkAction
import dev.akkraizen.berill.api.ui.layout.CollectionGroup
import dev.akkraizen.berill.api.ui.layout.CollectionModeBar
import dev.akkraizen.berill.api.ui.layout.GroupedCollection
import dev.akkraizen.berill.api.ui.layout.KanbanBoard
import dev.akkraizen.berill.api.ui.layout.KanbanColumn
import dev.akkraizen.berill.api.ui.layout.ListLayout
import dev.akkraizen.berill.api.ui.layout.ListLayoutKey
import dev.akkraizen.berill.api.ui.layout.ListLayoutSetting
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
import dev.akkraizen.berill.plugins.books.BooksPlugin
import dev.akkraizen.berill.plugins.books.data.Book
import dev.akkraizen.berill.plugins.books.data.BookStatus
import dev.akkraizen.berill.plugins.books.data.DONE
import dev.akkraizen.berill.plugins.books.data.GOOGLE_BOOKS_KEY
import dev.akkraizen.berill.plugins.books.data.NOT_STARTED
import dev.akkraizen.berill.plugins.books.data.READING
import dev.akkraizen.berill.plugins.books.data.STATUSES
import dev.akkraizen.berill.plugins.books.data.books
import dev.akkraizen.berill.plugins.books.i18n.BooksText

internal val ICONS: Map<BookStatus, ImageVector> = mapOf(
  NOT_STARTED to Icons.Outlined.BookmarkBorder,
  READING to Icons.Outlined.MenuBook,
  DONE to Icons.Outlined.TaskAlt,
)

internal val BOOKS_LAYOUT =
  ListLayoutKey("listLayout", listOf(ListLayout.BOARD, ListLayout.CARDS, ListLayout.ROWS), ListLayout.BOARD)
internal val BOOKS_ORDER = ManualOrder("listOrder")

@Composable
internal fun BooksBoard(ctx: PluginContext) {
  val collection = remember(ctx) { books(ctx) }
  val all by remember(collection) { collection.observe() }.collectAsState(emptyList())
  var adding by remember { mutableStateOf(false) }
  var searching by rememberSaveable { mutableStateOf(false) }
  val layout = rememberListLayout(ctx, BOOKS_LAYOUT)
  val modes = rememberCollectionModes()
  val manual = rememberManualOrder(ctx, BOOKS_ORDER)
  fun arrange(list: List<Item<Book>>) = if (layout ==
    ListLayout.BOARD
  ) list else applyManualOrder(list, manual) { it.id }

  val byStatus = all.groupBy { it.value.normalizedStatus }
  val notStarted = arrange(byStatus[NOT_STARTED].orEmpty().sortedBy { it.value.title.lowercase() })
  val reading = arrange(byStatus[READING].orEmpty().sortedByDescending { it.value.started ?: "" })
  val done = arrange(byStatus[DONE].orEmpty().sortedByDescending { it.value.finished ?: "" })

  TabbedPluginList { tab ->
    if (tab == TAB_STATISTICS) {
      item { BooksStatistics(all.map { it.value }) }
      return@TabbedPluginList
    }
    item {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        FlowRow(
          Modifier.weight(1f),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilledTonalButton(onClick = { searching = !searching }) {
            Ic(Icons.Outlined.Search, size = 18.dp)
            Spacer(Modifier.width(8.dp))
            Text(BooksText.findBook())
          }
          OutlinedButton(onClick = { adding = true }) {
            Ic(BerillIcons.Add, size = 18.dp)
            Spacer(Modifier.width(8.dp))
            Text(BooksText.manually())
          }
        }
        ListLayoutSwitcher(ctx, BOOKS_LAYOUT, modes.takeIf { layout != ListLayout.BOARD })
        IconButton(onClick = { ctx.nav.openSettings() }) {
          Icon(Icons.Outlined.Settings, contentDescription = BooksText.sectionSettings())
        }
      }
    }
    if (layout != ListLayout.BOARD && !modes.idle) {
      item {
        CollectionModeBar(modes, statusBulkActions(collection), (reading + notStarted + done).map { it.id })
      }
    }
    if (searching)
      item { BookSearch(ctx) { searching = false } }
    if (layout != ListLayout.BOARD) {
      item {
        GroupedCollection(
          listOf(
            CollectionGroup(BooksText.statusLabel(READING), ICONS[READING], reading),
            CollectionGroup(BooksText.statusLabel(NOT_STARTED), ICONS[NOT_STARTED], notStarted),
            CollectionGroup(BooksText.statusLabel(DONE), ICONS[DONE], done),
          ),
          layout,
          minCardWidth = 112.dp,
          maxColumns = 12,
          emptyText = BooksText.noBooks(),
          id = { it.id },
          modes = modes,
          onReorder = { ids -> BOOKS_ORDER.save(ctx, ids) },
          row = { item -> BookCard(item) { ctx.nav.open(BooksPlugin.BOOK_ROUTE + item.id) } },
          card = { item, modifier -> BookTile(item, modifier) { ctx.nav.open(BooksPlugin.BOOK_ROUTE + item.id) } },
        )
      }
    }
    if (layout == ListLayout.BOARD) {
      item {
        KanbanBoard(
          columns = listOf(
            KanbanColumn(
              NOT_STARTED.name,
              BooksText.statusLabel(NOT_STARTED),
              notStarted,
              BooksText.noBooks(),
              ICONS[NOT_STARTED],
            ),
            KanbanColumn(
              READING.name,
              BooksText.statusLabel(READING),
              reading,
              BooksText.noBooks(),
              ICONS[READING],
            ),
            KanbanColumn(
              DONE.name,
              BooksText.statusLabel(DONE),
              done,
              BooksText.noBooks(),
              ICONS[DONE],
            ),
          ),
          itemKey = { it.id },
          onMove = { item, statusKey ->
            val status = BookStatus.entries.first { it.name == statusKey }
            collection
              .get(item.id)
              ?.takeIf { it.normalizedStatus != status }
              ?.let { collection.save(item.id, it.moveTo(status)) }
          },
          card = { item -> BookCard(item) { ctx.nav.open(BooksPlugin.BOOK_ROUTE + item.id) } },
        )
      }
    }
  }

  if (adding)
    AddBookDialog(
      onDismiss = { adding = false },
      onAdd = { book ->
        val id = ctx.data.newId()
        collection.save(id, book.moveTo(book.status))
        adding = false
      },
    )
}

@Composable
private fun BookTile(item: Item<Book>, modifier: Modifier, onOpen: () -> Unit) {
  val b = item.value
  Column(
    modifier.interactive(MaterialTheme.shapes.large, onClick = onOpen),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Cover(b.cover, Icons.Outlined.MenuBook, Modifier.fillMaxWidth().aspectRatio(2f / 3f), MaterialTheme.shapes.large)
    Text(b.title, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (!b.author.isNullOrBlank())
      Text(
        b.author,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    Stars(b.rating)
  }
}

@Composable
private fun BookCard(item: Item<Book>, onOpen: () -> Unit) {
  val b = item.value
  Row(
    Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Cover(b.cover, Icons.Outlined.MenuBook, Modifier.size(48.dp, 72.dp))
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        b.title,
        style = MaterialTheme.typography.titleSmall,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.interactive(bleed = 6.dp, onClick = onOpen),
      )
      if (!b.author.isNullOrBlank())
        Text(
          b.author,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
        )
      Stars(b.rating)
    }
  }
}

@Composable
private fun AddBookDialog(onDismiss: () -> Unit, onAdd: (Book) -> Unit) {
  var title by remember { mutableStateOf("") }
  var author by remember { mutableStateOf("") }
  var status by remember { mutableStateOf(NOT_STARTED) }
  val confirm: () -> Unit = {
    onAdd(Book(title = title.trim(), author = author.trim().ifEmpty { null }, status = status))
  }
  DialogKeys(onConfirm = confirm, confirmEnabled = title.isNotBlank(), onDismiss = onDismiss)
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(BooksText.newBook()) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BerillTextField(
          title,
          { title = it },
          label = { Text(BooksText.name(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          singleLine = true,
        )
        BerillTextField(
          author,
          { author = it },
          label = { Text(BooksText.author(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          singleLine = true,
        )
        ChoiceChips(
          STATUSES,
          status,
          { BooksText.statusLabel(it) },
          { status = it },
          icon = { ICONS[it] },
        )
      }
    },
    confirmButton = {
      TextButton(enabled = title.isNotBlank(), onClick = confirm) { Text(BooksText.add()) }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(BooksText.cancel()) } },
  )
}

@Composable
internal fun BooksSettings(ctx: PluginContext) {
  val key by
    remember(ctx) {
      ctx.migrateSecretFromSettings(GOOGLE_BOOKS_KEY)
      ctx.secrets.observe(GOOGLE_BOOKS_KEY)
    }
      .collectAsState(ctx.secrets.get(GOOGLE_BOOKS_KEY))
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionCard(BooksText.view()) { ListLayoutSetting(ctx, BOOKS_LAYOUT, BooksText.listView()) }
    SectionCard("Google Books API", Icons.Outlined.Key) {
      Text(
        BooksText.settingsHint(),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      CommitTextField(
        key ?: "",
        { ctx.secrets.set(GOOGLE_BOOKS_KEY, it.trim()) },
        BooksText.apiKeyOptional(),
      )
      Text(
        BooksText.keyStorageHint(),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

/** Bulk actions for the selected items: move them to another status or delete them. */
private fun statusBulkActions(collection: DataCollection<Book>): List<BulkAction> {
  val statusChoices = STATUSES.map { status ->
    BooksText.statusLabel(status) to { ids: List<String> ->
      ids.forEach { id -> collection.get(id)?.let { collection.save(id, it.moveTo(status)) } }
    }
  }
  return listOf(
    BulkAction(UiText.bulkStatus(), Icons.Outlined.SwapHoriz, choices = statusChoices),
    BulkAction(UiText.bulkDelete(), BerillIcons.Delete, destructive = true) { ids -> ids.forEach(collection::delete) },
  )
}
