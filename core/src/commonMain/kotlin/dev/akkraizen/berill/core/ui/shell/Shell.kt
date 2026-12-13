package dev.akkraizen.berill.core.ui.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.BerillPlugin
import dev.akkraizen.berill.api.i18n.I18n
import dev.akkraizen.berill.api.ui.animation.BerillMotion
import dev.akkraizen.berill.api.ui.interaction.LocalShortcuts
import dev.akkraizen.berill.api.ui.layout.LocalCompactLayout
import dev.akkraizen.berill.api.ui.layout.LocalListLayout
import dev.akkraizen.berill.core.BerillCore
import dev.akkraizen.berill.core.PlatformBackHandler
import dev.akkraizen.berill.core.connections.ConnectionDialogs
import dev.akkraizen.berill.core.connections.ConnectionTools
import dev.akkraizen.berill.core.connections.handleShortcut
import dev.akkraizen.berill.core.nav.Destination
import dev.akkraizen.berill.core.ui.CoreText
import dev.akkraizen.berill.core.ui.feedback.UndoDeletions
import dev.akkraizen.berill.core.ui.notes.LocalNoteEditorSlot
import dev.akkraizen.berill.core.ui.notes.NoteEditor
import dev.akkraizen.berill.core.ui.notes.NoteEditorSlot
import dev.akkraizen.berill.core.ui.notes.NotesScreen
import dev.akkraizen.berill.core.ui.onboarding.Onboarding
import dev.akkraizen.berill.core.ui.theme.BerillTheme
import kotlinx.coroutines.launch

@Composable
fun BerillShell(
  core: BerillCore,
  windowChrome: (@Composable (title: String) -> Unit)? = null,
  overlay: @Composable () -> Unit = {},
) {
  val appearance by core.appearance.state.collectAsState()
  val shortcuts by core.shortcuts.state.collectAsState()
  val display by core.displayPreferences.state.collectAsState()
  CompositionLocalProvider(
    LocalShortcuts provides shortcuts,
    LocalListLayout provides display.lists,
    LocalCompactLayout provides display.compact,
  ) {
    key(I18n.language) {
      BerillTheme(appearance) { ShellFrame(core, windowChrome, overlay) }
    }
  }
}

/** Everything a layout of the shell needs to draw the current screen. */
private class ShellScreen(
  val core: BerillCore,
  val stack: List<Destination>,
  val plugins: List<BerillPlugin>,
  val model: NavModel,
  val title: String,
  val showsBack: Boolean,
  val windowChrome: (@Composable (title: String) -> Unit)?,
) {
  val current: Destination
    get() = stack.last()
}

@Composable
private fun ShellFrame(
  core: BerillCore,
  windowChrome: (@Composable (title: String) -> Unit)?,
  overlay: @Composable () -> Unit,
) {
  val stack by core.nav.stack.collectAsState()
  val plugins by core.plugins.enabled.collectAsState()
  val onboarded by core.onboarded.collectAsState()
  val current = stack.last()
  val focusMode = rememberNoteFocusMode(core, current)
  PlatformBackHandler(enabled = stack.size > 1 || focusMode) {
    if (focusMode)
      core.focusedNote.value = null
    else
      core.nav.back()
  }
  val screen =
    ShellScreen(
      core = core,
      stack = stack,
      plugins = plugins,
      model = rememberNavModel(core, current, plugins),
      title = titleOf(current, core.plugins.all),
      showsBack = isDeep(current, stack.size),
      windowChrome = windowChrome,
    )

  CompositionLocalProvider(LocalNoteEditorSlot provides rememberNoteEditorSlot(core, current)) {
    Box(Modifier.fillMaxSize().onPreviewKeyEvent { core.handleShortcut(it) }) {
      Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        val showsScreenTitle = onboarded && current is Destination.Home
        windowChrome?.invoke(if (showsScreenTitle) screen.title else "Berill")
        OnboardingTransition(onboarded, Modifier.fillMaxWidth().weight(1f)) { done ->
          if (done)
            AdaptiveLayout(screen, focusMode)
          else
            Onboarding(core, onFinish = core::finishOnboarding)
        }
      }
      UndoDeletions(core.store, Modifier.align(Alignment.BottomCenter))
    }
    ConnectionDialogs(core)
    overlay()
  }
}

/** True while the open note is shown alone, without navigation around it. */
@Composable
private fun rememberNoteFocusMode(core: BerillCore, current: Destination): Boolean {
  val focusedNote by core.focusedNote.collectAsState()
  LaunchedEffect(current) {
    if (current !is Destination.Note || focusedNote != current.id)
      core.focusedNote.value = null
  }
  return current is Destination.Note && focusedNote == current.id
}

@Composable
private fun rememberNoteEditorSlot(core: BerillCore, current: Destination): NoteEditorSlot {
  val noteId = (current as? Destination.Note)?.id
  val editorContent =
    remember(core, noteId) {
      movableContentOf<Boolean> { showBack -> noteId?.let { NoteEditor(core, it, showBack) } }
    }
  return remember(noteId, editorContent) { NoteEditorSlot(noteId, editorContent) }
}

/** Navigation model whose plugin sections stay expanded while the user is inside them. */
@Composable
private fun rememberNavModel(core: BerillCore, current: Destination, plugins: List<BerillPlugin>): NavModel {
  var expandedSections by rememberSaveable { mutableStateOf(emptyList<String>()) }
  val activeSection =
    (current as? Destination.Plugin)?.id ?: (current as? Destination.PluginSettings)?.id
  LaunchedEffect(activeSection) {
    val section = "plugin:$activeSection"
    if (activeSection != null && section !in expandedSections)
      expandedSections = expandedSections + section
  }
  return navModel(core, current, plugins, expandedSections.toSet()) { section ->
    expandedSections =
      if (section in expandedSections) expandedSections - section else expandedSections + section
  }
}

private fun isDeep(current: Destination, stackSize: Int): Boolean = when (current) {
  is Destination.Plugin -> current.route != null || stackSize > 2

  is Destination.PluginSettings,
  is Destination.SettingsSection,
  -> true

  else -> false
}

@Composable
private fun OnboardingTransition(
  onboarded: Boolean,
  modifier: Modifier,
  content: @Composable (onboarded: Boolean) -> Unit,
) {
  AnimatedContent(
    targetState = onboarded,
    transitionSpec = {
      val enter =
        fadeIn(BerillMotion.slowEffects()) +
          scaleIn(BerillMotion.spatial(), initialScale = 0.94f)
      val exit =
        fadeOut(BerillMotion.effects()) + scaleOut(BerillMotion.spatial(), targetScale = 1.04f)
      enter togetherWith exit
    },
    modifier = modifier,
    label = "onboarding",
  ) { done ->
    content(done)
  }
}

@Composable
private fun AdaptiveLayout(screen: ShellScreen, focusMode: Boolean) {
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val current = screen.current
    when {
      focusMode && current is Destination.Note -> FocusedNoteLayout(screen.core, current.id)
      maxWidth >= WIDE_LAYOUT_MIN_WIDTH -> WideLayout(screen)
      else -> CompactLayout(screen)
    }
  }
}

private val WIDE_LAYOUT_MIN_WIDTH = 840.dp
private val FOCUSED_NOTE_MAX_WIDTH = 800.dp
private val DRAWER_WIDTH = 300.dp

@Composable
private fun FocusedNoteLayout(core: BerillCore, noteId: String) {
  Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
    Surface(
      Modifier.widthIn(max = FOCUSED_NOTE_MAX_WIDTH).fillMaxSize(),
      color = MaterialTheme.colorScheme.surface,
    ) {
      NotesScreen(core, noteId, twoPane = false)
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WideLayout(screen: ShellScreen) {
  var sidebarExpanded by rememberSaveable { mutableStateOf(true) }
  Surface(color = MaterialTheme.colorScheme.surface) {
    Row(Modifier.fillMaxSize().safeDrawingPadding()) {
      AnimatedSidebar(
        screen.model,
        sidebarExpanded,
        onToggle = { sidebarExpanded = !sidebarExpanded },
      )
      Column(Modifier.weight(1f)) {
        if (screen.windowChrome == null) {
          TopAppBar(
            title = { CompactTitle(screen.title) },
            navigationIcon = { if (screen.showsBack) BackButton(screen.core) },
            actions = { ConnectionTools(screen.core) },
          )
        }
        Content(
          screen.core,
          screen.stack,
          screen.plugins,
          showHeader = screen.windowChrome != null,
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompactLayout(screen: ShellScreen) {
  val drawerState = rememberDrawerState(DrawerValue.Closed)
  val scope = rememberCoroutineScope()
  PlatformBackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
  ModalNavigationDrawer(
    drawerState = drawerState,
    drawerContent = {
      ModalDrawerSheet(Modifier.width(DRAWER_WIDTH)) {
        DrawerContent(
          screen.model,
          onCollapse = null,
          onPicked = { scope.launch { drawerState.close() } },
        )
      }
    },
  ) {
    Scaffold(
      topBar = {
        TopAppBar(
          title = { CompactTitle(screen.title) },
          actions = { if (screen.windowChrome == null) ConnectionTools(screen.core) },
          navigationIcon = {
            if (screen.showsBack)
              BackButton(screen.core)
            else
              MenuButton(onClick = { scope.launch { drawerState.open() } })
          },
        )
      },
    ) { padding ->
      Content(
        screen.core,
        screen.stack,
        screen.plugins,
        showHeader = false,
        modifier = Modifier.padding(padding),
      )
    }
  }
}

@Composable
private fun BackButton(core: BerillCore) {
  IconButton(onClick = { core.nav.back() }) {
    Icon(Icons.AutoMirrored.Filled.ArrowBack, CoreText.back())
  }
}

@Composable
private fun MenuButton(onClick: () -> Unit) {
  IconButton(onClick = onClick) { Icon(Icons.Filled.Menu, CoreText.menu()) }
}

@Composable
private fun CompactTitle(title: String) {
  val section = title.substringBefore(" · ", "")
  val page = title.substringAfter(" · ")
  if (section.isEmpty()) {
    Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
  } else {
    Column {
      Text(
        page,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.titleMedium,
      )
      Text(
        section,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
