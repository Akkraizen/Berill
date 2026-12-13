package dev.akkraizen.berill.plugins.watching.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.ui.cards.SectionCard
import dev.akkraizen.berill.api.ui.fields.CommitTextField
import dev.akkraizen.berill.api.ui.layout.ListLayoutSetting
import dev.akkraizen.berill.plugins.watching.data.ANIME
import dev.akkraizen.berill.plugins.watching.data.KINOPOISK_KEY
import dev.akkraizen.berill.plugins.watching.data.kinopoiskKey
import dev.akkraizen.berill.plugins.watching.i18n.WatchingText

@Composable
internal fun WatchingSettings(ctx: PluginContext) {
  val key by
    remember(ctx) {
      kinopoiskKey(ctx)
      ctx.secrets.observe(KINOPOISK_KEY)
    }
      .collectAsState(ctx.secrets.get(KINOPOISK_KEY))
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionCard(WatchingText.view()) { ListLayoutSetting(ctx, WATCHING_LAYOUT, WatchingText.listView()) }
    SectionCard(WatchingText.kinopoisk(), Icons.Outlined.Key) {
      Text(
        WatchingText.kinopoiskHint(),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      CommitTextField(key ?: "", { ctx.secrets.set(KINOPOISK_KEY, it.trim()) }, WatchingText.apiKey())
      Text(
        WatchingText.keyLocalHint(),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    SectionCard("Shikimori", mediaIcon(ANIME)) {
      Text(
        WatchingText.shikimoriHint(),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Text(
      WatchingText.keysStorageHint(),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}
