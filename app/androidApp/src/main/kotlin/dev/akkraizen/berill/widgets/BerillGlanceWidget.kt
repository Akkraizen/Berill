package dev.akkraizen.berill.widgets

import android.content.Context
import androidx.compose.runtime.remember
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.material3.ColorProviders
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import dev.akkraizen.berill.core.ui.theme.cachedAndroidAppearance
import dev.akkraizen.berill.core.ui.theme.widgetColorSchemes

class BerillGlanceWidget : GlanceAppWidget() {
  override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

  override val sizeMode: SizeMode = SizeMode.Exact

  /**
   * Draws the content [WidgetHost] stored last and never rebuilds it here: rebuilding needs the whole core and
   * the database, which made every redraw, resize and launcher restart slow. Content is kept fresh by
   * [WidgetHost.refreshChanged] and the refresh workers; only a widget that has none yet is built first.
   */
  override suspend fun provideGlance(context: Context, id: GlanceId) {
    if (!WidgetHost.hasContent(context, id))
      WidgetHost.prepare(context, id)
    provideContent {
      val schemes = remember(currentState<Preferences>()) { widgetColorSchemes(cachedAndroidAppearance(context)) }
      GlanceTheme(colors = schemes?.let { ColorProviders(light = it.first, dark = it.second) } ?: GlanceTheme.colors) {
        WidgetSurface(currentState<Preferences>())
      }
    }
  }
}
