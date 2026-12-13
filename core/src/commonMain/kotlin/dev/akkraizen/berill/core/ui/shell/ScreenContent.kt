package dev.akkraizen.berill.core.ui.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.BerillPlugin
import dev.akkraizen.berill.api.ui.animation.BerillMotion
import dev.akkraizen.berill.api.ui.interaction.SwipeDirection
import dev.akkraizen.berill.api.ui.interaction.swipeArea
import dev.akkraizen.berill.core.BerillCore
import dev.akkraizen.berill.core.nav.Destination
import dev.akkraizen.berill.core.plugin.PluginScope
import dev.akkraizen.berill.core.plugin.RouteScopedContext
import dev.akkraizen.berill.core.plugin.resolvePage
import dev.akkraizen.berill.core.ui.CoreText
import dev.akkraizen.berill.core.ui.home.HomeScreen
import dev.akkraizen.berill.core.ui.notes.NotesScreen
import dev.akkraizen.berill.core.ui.settings.PluginSettingsScreen
import dev.akkraizen.berill.core.ui.settings.SettingsPage
import dev.akkraizen.berill.core.ui.settings.SettingsScreen
import kotlinx.coroutines.flow.MutableStateFlow

@Composable
private fun ContentHeader(title: String, icon: ImageVector?, showBack: Boolean, onBack: () -> Unit) {
  Row(
    Modifier.fillMaxWidth()
      .padding(start = if (showBack) 8.dp else 24.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    if (showBack)
      IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, CoreText.back()) }
    if (icon != null)
      Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    Text(title, style = MaterialTheme.typography.titleLarge)
  }
}

private fun screenKey(d: Destination): String = when (d) {
  Destination.Home -> "home"
  Destination.Notes, is Destination.Note -> "notes"
  is Destination.Plugin -> "plugin:${d.id}:${d.page.orEmpty()}"
  Destination.Settings -> "settings"
  is Destination.SettingsSection -> "settings:${d.id}"
  is Destination.PluginSettings -> "plugin-settings:${d.id}"
}

@Composable
internal fun Content(
  core: BerillCore,
  stack: List<Destination>,
  plugins: List<BerillPlugin>,
  showHeader: Boolean,
  modifier: Modifier,
) {
  AnimatedContent(
    targetState = stack,
    modifier = modifier.fillMaxSize(),
    contentKey = { screenKey(it.last()) },
    transitionSpec = { screenTransition(initialState, targetState, plugins) },
    label = "screen",
  ) { targetStack ->
    Column(Modifier.fillMaxSize()) {
      if (showHeader)
        ScreenHeader(core, targetStack)
      ScreenBody(core, targetStack.last(), plugins, Modifier.weight(1f))
    }
  }
}

/** Pages of one plugin slide sideways, top-level switches fade, deeper screens slide in and out. */
private fun screenTransition(
  initial: List<Destination>,
  target: List<Destination>,
  plugins: List<BerillPlugin>,
): ContentTransform {
  val from = initial.last() as? Destination.Plugin
  val to = target.last() as? Destination.Plugin
  if (from != null && to != null && isPageSwitch(from, to)) {
    val pages = plugins.firstOrNull { it.id == to.id }?.pages.orEmpty().map { it.id }
    val firstPage = pages.firstOrNull()
    val forward = pages.indexOf(to.page ?: firstPage) > pages.indexOf(from.page ?: firstPage)
    return BerillMotion.slide(forward = forward)
  }
  if (target.size <= 2 && initial.size <= 2)
    return BerillMotion.fadeThrough()
  return BerillMotion.slide(forward = target.size > initial.size)
}

private fun isPageSwitch(from: Destination.Plugin, to: Destination.Plugin): Boolean =
  from.id == to.id && from.route == null && to.route == null && from.page != to.page

@Composable
private fun ScreenHeader(core: BerillCore, stack: List<Destination>) {
  when (val current = stack.last()) {
    is Destination.Plugin -> {
      val showBack = current.route != null || stack.size > 2
      ContentHeader(titleOf(current, core.plugins.all), core.plugins.byId(current.id)?.icon, showBack) {
        core.nav.back()
      }
    }

    is Destination.PluginSettings ->
      ContentHeader(titleOf(current, core.plugins.all), core.plugins.byId(current.id)?.icon, showBack = true) {
        core.nav.back()
      }

    is Destination.SettingsSection -> {
      val page = SettingsPage.byId(current.id)
      ContentHeader(page?.title ?: CoreText.settings(), page?.icon, showBack = true) { core.nav.back() }
    }

    else -> Unit
  }
}

private val TWO_PANE_MIN_WIDTH = 900.dp
private val SCREEN_MAX_WIDTH = 1200.dp

@Composable
private fun ScreenBody(core: BerillCore, current: Destination, plugins: List<BerillPlugin>, modifier: Modifier) {
  BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    val twoPane = maxWidth >= TWO_PANE_MIN_WIDTH
    Box(Modifier.widthIn(max = SCREEN_MAX_WIDTH).fillMaxSize()) {
      when (current) {
        Destination.Home -> HomeScreen(core)

        Destination.Notes, is Destination.Note ->
          NotesScreen(core, openedId = (current as? Destination.Note)?.id, twoPane = twoPane)

        is Destination.Plugin -> {
          val plugin = plugins.firstOrNull { it.id == current.id }
          if (plugin == null)
            SectionUnavailable()
          else
            PluginScreen(core, plugin, current)
        }

        Destination.Settings -> SettingsScreen(core)

        is Destination.SettingsSection -> SettingsScreen(core, current.id)

        is Destination.PluginSettings -> PluginSettingsScreen(core, current.id)
      }
    }
  }
}

@Composable
private fun SectionUnavailable() {
  Text(
    CoreText.sectionUnavailable(),
    modifier = Modifier.padding(16.dp),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

@Composable
private fun PluginScreen(core: BerillCore, plugin: BerillPlugin, destination: Destination.Plugin) {
  val pageId = resolvePage(plugin, destination.page)
  key(plugin.id, pageId) {
    val route = remember { MutableStateFlow(destination.route) }
    SideEffect { route.value = destination.route }
    val page = remember { MutableStateFlow(pageId) }
    val ctx = remember { RouteScopedContext(core.plugins.context(plugin), route, page) }
    val pluginPage = plugin.pages.firstOrNull { it.id == pageId }
    val swipeModifier =
      if (destination.route == null)
        Modifier.pageSwipe(plugin.pages.map { it.id }, pageId) { core.nav.openSection(plugin.id, it) }
      else
        Modifier
    Box(Modifier.fillMaxSize().then(swipeModifier)) {
      PluginScope(plugin) {
        if (pluginPage == null)
          plugin.Screen(ctx)
        else
          pluginPage.content(ctx)
      }
    }
  }
}

/** Swiping switches to the neighbouring page of a plugin with several pages. */
@Composable
private fun Modifier.pageSwipe(pageIds: List<String>, current: String?, open: (String) -> Unit): Modifier {
  val index = pageIds.indexOf(current)
  if (pageIds.size <= 1 || index < 0)
    return this
  fun step(direction: SwipeDirection) = if (direction == SwipeDirection.NEXT) 1 else -1
  return swipeArea(canSwipe = { (index + step(it)) in pageIds.indices }) { direction ->
    open(pageIds[(index + step(direction)).coerceIn(0, pageIds.lastIndex)])
  }
}
