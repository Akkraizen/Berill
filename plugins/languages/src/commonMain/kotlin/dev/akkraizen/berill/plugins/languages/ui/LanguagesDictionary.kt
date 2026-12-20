package dev.akkraizen.berill.plugins.languages.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.Item
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.ui.BerillIcons
import dev.akkraizen.berill.api.ui.dialogs.ConfirmDialog
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.feedback.EmptyHint
import dev.akkraizen.berill.api.ui.feedback.EmptyState
import dev.akkraizen.berill.api.ui.fields.SearchField
import dev.akkraizen.berill.api.ui.interaction.BerillTextField
import dev.akkraizen.berill.api.ui.interaction.DialogKeys
import dev.akkraizen.berill.api.ui.layout.CardGrid
import dev.akkraizen.berill.api.ui.layout.DetailHeader
import dev.akkraizen.berill.api.ui.layout.ListLayout
import dev.akkraizen.berill.api.ui.layout.ListLayoutKey
import dev.akkraizen.berill.api.ui.layout.ListLayoutSwitcher
import dev.akkraizen.berill.api.ui.layout.PluginList
import dev.akkraizen.berill.api.ui.layout.rememberListLayout
import dev.akkraizen.berill.api.ui.selection.BerillTabs
import dev.akkraizen.berill.api.ui.selection.ChoiceChips
import dev.akkraizen.berill.api.ui.state.rememberDraft
import dev.akkraizen.berill.plugins.languages.data.LanguageSelection
import dev.akkraizen.berill.plugins.languages.data.PHRASES_SECTION
import dev.akkraizen.berill.plugins.languages.data.WORDS_SECTION
import dev.akkraizen.berill.plugins.languages.data.Word
import dev.akkraizen.berill.plugins.languages.data.WordSection
import dev.akkraizen.berill.plugins.languages.data.byCode
import dev.akkraizen.berill.plugins.languages.data.rememberLanguages
import dev.akkraizen.berill.plugins.languages.data.selected
import dev.akkraizen.berill.plugins.languages.data.words
import dev.akkraizen.berill.plugins.languages.i18n.LanguagesText

internal val DICTIONARY_LAYOUT =
  ListLayoutKey("dictionaryLayout", listOf(ListLayout.ROWS, ListLayout.CARDS), ListLayout.ROWS)

@Composable
internal fun DictionaryScreen(ctx: PluginContext) {
  val languages = rememberLanguages(ctx)
  val lang = languages.selected()
  if (lang == null) {
    PluginList { item { EmptyHint(LanguagesText.emptyLanguages()) } }
    return
  }
  val collection = remember(ctx) { words(ctx) }
  val all by remember(collection) { collection.observe() }.collectAsState(emptyList())
  var query by rememberDraft("languages/dictionary/$lang/query")
  var section by rememberSaveable { mutableStateOf(WORDS_SECTION) }
  var editing by remember { mutableStateOf<Item<Word>?>(null) }
  var adding by remember { mutableStateOf(false) }
  val layout = rememberListLayout(ctx, DICTIONARY_LAYOUT)
  val l = languages.byCode(lang)
  val q = query.trim().lowercase()
  val shown = all.filter { it.value.language == lang && it.value.section == section }
    .filter {
      q.isEmpty() ||
        it.value.word.lowercase().contains(q) ||
        it.value.translation.lowercase().contains(q)
    }
    .sortedBy { it.value.word.lowercase() }

  PluginList {
    item {
      DetailHeader(LanguagesText.dictionaryOf(l.name)(), DICT_ICON) {
        ListLayoutSwitcher(ctx, DICTIONARY_LAYOUT)
        FilledTonalButton(onClick = { adding = true }) {
          Ic(BerillIcons.Add, size = 18.dp)
          Spacer(Modifier.width(8.dp))
          Text(LanguagesText.add())
        }
      }
    }
    if (languages.size > 1)
      item {
        ChoiceChips(
          languages.map { it.code },
          lang,
          { languages.byCode(it).let { x -> "${x.flag} ${x.name}" } },
          { LanguageSelection.code = it },
        )
      }
    item { SearchField(query, { query = it }, LanguagesText.searchPlaceholder()) }
    item {
      SectionTabs(section) { section = it }
    }
    if (shown.isEmpty())
      item { EmptyState(Icons.Outlined.SearchOff, LanguagesText.nothingFound()) }
    if (layout == ListLayout.CARDS && shown.isNotEmpty())
      item {
        CardGrid(shown, minCardWidth = 190.dp) { entry, modifier ->
          WordCard(entry.value, onClick = { editing = entry }, modifier)
        }
      }
    if (layout == ListLayout.ROWS)
      shown.forEach { entry ->
        item(key = entry.id) {
          WordRow(entry.value, onClick = { editing = entry }, Modifier.animateItem())
        }
      }
  }

  editing?.let { item ->
    WordDialog(
      initial = item.value,
      languageName = l.name,
      onDismiss = { editing = null },
      onSave = {
        collection.save(item.id, it)
        editing = null
      },
      onDelete = {
        collection.delete(item.id)
        editing = null
      },
    )
  }
  if (adding)
    WordDialog(
      initial = Word(language = lang, section = section),
      languageName = l.name,
      onDismiss = { adding = false },
      onSave = {
        collection.save(ctx.data.newId(), it)
        adding = false
      },
      onDelete = null,
    )
}

@Composable
private fun WordDialog(
  initial: Word,
  languageName: String,
  onDismiss: () -> Unit,
  onSave: (Word) -> Unit,
  onDelete: (() -> Unit)?,
) {
  var word by remember { mutableStateOf(initial.word) }
  var pron by remember { mutableStateOf(initial.pron ?: "") }
  var translation by remember { mutableStateOf(initial.translation) }
  var pos by remember { mutableStateOf(initial.pos ?: "") }
  var lesson by remember { mutableStateOf(initial.lesson ?: "") }
  var section by remember { mutableStateOf(initial.section) }
  var askDelete by remember { mutableStateOf(false) }
  val confirm: () -> Unit = {
    onSave(
      initial.copy(
        section = section,
        word = word.trim(),
        pron = pron.trim().ifEmpty { null },
        translation = translation.trim(),
        pos = pos.trim().ifEmpty { null }.takeIf { section == WORDS_SECTION },
        lesson = lesson.trim().ifEmpty { null },
      ),
    )
  }
  DialogKeys(
    onConfirm = confirm,
    confirmEnabled = word.isNotBlank() && translation.isNotBlank(),
    onDismiss = onDismiss,
  )
  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(if (onDelete == null) LanguagesText.newEntry() else LanguagesText.dictionaryEntry())
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTabs(section) { section = it }
        BerillTextField(word, {
          word = it
        }, label = { Text(languageName, maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true)
        BerillTextField(
          pron,
          { pron = it },
          label = { Text(LanguagesText.pronunciation(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          singleLine = true,
        )
        BerillTextField(
          translation,
          { translation = it },
          label = { Text(LanguagesText.translation(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          singleLine = true,
        )
        if (section == WORDS_SECTION)
          BerillTextField(
            pos,
            { pos = it },
            label = { Text(LanguagesText.partOfSpeech(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            singleLine = true,
          )
        BerillTextField(
          lesson,
          { lesson = it },
          label = { Text(LanguagesText.lesson(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
          singleLine = true,
        )
        if (onDelete != null)
          TextButton(onClick = { askDelete = true }) {
            Ic(BerillIcons.Delete, tint = MaterialTheme.colorScheme.error)
            Spacer(Modifier.width(6.dp))
            Text(LanguagesText.delete(), color = MaterialTheme.colorScheme.error)
          }
      }
    },
    confirmButton = {
      TextButton(enabled = word.isNotBlank() && translation.isNotBlank(), onClick = confirm) {
        Text(LanguagesText.save())
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(LanguagesText.cancel()) } },
  )
  if (askDelete && onDelete != null)
    ConfirmDialog(
      LanguagesText.deleteEntryTitle(),
      LanguagesText.deleteEntryText(),
      confirm = LanguagesText.delete(),
      onConfirm = onDelete,
      onDismiss = { askDelete = false },
    )
}

private val DICTIONARY_SECTIONS = listOf(WORDS_SECTION, PHRASES_SECTION)

/** Words / phrases switch, styled like the section page tabs. */
@Composable
private fun SectionTabs(section: WordSection, onSelect: (WordSection) -> Unit) {
  BerillTabs(
    DICTIONARY_SECTIONS.map { LanguagesText.sectionLabel(it) },
    DICTIONARY_SECTIONS.indexOf(section).coerceAtLeast(0),
    { onSelect(DICTIONARY_SECTIONS[it]) },
    contentPadding = PaddingValues(0.dp),
  )
}

/** Part of speech and lesson of a word, or an empty string. */
private fun wordMeta(word: Word): String = listOfNotNull(word.pos, word.lesson).joinToString(" · ")

@Composable
private fun WordCard(word: Word, onClick: () -> Unit, modifier: Modifier) {
  val colors = MaterialTheme.colorScheme
  Surface(
    onClick = onClick,
    shape = MaterialTheme.shapes.large,
    color = colors.surfaceContainerHigh,
    modifier = modifier,
  ) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(word.word, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
      word.pron?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1)
      }
      Text(
        word.translation,
        style = MaterialTheme.typography.bodyLarge,
        color = colors.primary,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
      )
      val meta = wordMeta(word)
      if (meta.isNotEmpty())
        Text(
          meta,
          style = MaterialTheme.typography.labelSmall,
          color = colors.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
    }
  }
}

@Composable
private fun WordRow(word: Word, onClick: () -> Unit, modifier: Modifier) {
  val colors = MaterialTheme.colorScheme
  Surface(
    onClick = onClick,
    shape = MaterialTheme.shapes.large,
    color = colors.surfaceContainerHigh,
    modifier = modifier.fillMaxWidth(),
  ) {
    Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      Column(Modifier.weight(1f)) {
        Text(word.word, style = MaterialTheme.typography.titleMedium)
        word.pron?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
      }
      Column(Modifier.weight(1f)) {
        Text(word.translation)
        val meta = wordMeta(word)
        if (meta.isNotEmpty())
          Text(meta, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
      }
    }
  }
}
