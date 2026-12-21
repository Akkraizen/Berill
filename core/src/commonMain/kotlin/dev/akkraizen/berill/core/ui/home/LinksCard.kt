package dev.akkraizen.berill.core.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.DailyMetric
import dev.akkraizen.berill.api.DailyMetricSource
import dev.akkraizen.berill.api.all
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.feedback.LoadingLines
import dev.akkraizen.berill.api.ui.today
import dev.akkraizen.berill.core.BerillCore
import dev.akkraizen.berill.core.insights.CrossInsight
import dev.akkraizen.berill.core.insights.INSIGHT_WINDOW_DAYS
import dev.akkraizen.berill.core.insights.LinkInsight
import dev.akkraizen.berill.core.insights.WeekdayInsight
import dev.akkraizen.berill.core.insights.crossInsights
import dev.akkraizen.berill.core.ui.CoreText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.minus
import kotlin.math.abs

/** What the sections' daily numbers say together: which activities go with better or worse days. */
@Composable
internal fun LinksCard(core: BerillCore, editing: Boolean) {
  val enabled by core.plugins.enabled.collectAsState()
  // Reading every section's records is storage work: off the UI thread, again when the sections in use change.
  val insights by produceState<List<CrossInsight>?>(null, enabled) {
    value = withContext(Dispatchers.Default) { findInsights(core) }
  }
  val found = insights
  HomeCardFrame(icon = Icons.Outlined.Insights, title = CoreText.insightsTitle(), editing = editing, onOpen = null) {
    when {
      found == null -> LoadingLines()

      found.isEmpty() -> Text(
        CoreText.insightsEmpty(),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      else -> {
        Text(
          CoreText.insightsHint(INSIGHT_WINDOW_DAYS)(),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        found.forEach { InsightRow(it) }
      }
    }
  }
}

private fun findInsights(core: BerillCore): List<CrossInsight> {
  val from = today().minus(INSIGHT_WINDOW_DAYS, DateTimeUnit.DAY)
  val metrics = core.plugins.capabilities.all<DailyMetricSource>()
    .flatMap { source -> runCatching { source.metrics() }.getOrDefault(emptyList()) }
  val series = metrics.associateWith { metric -> runCatching { metric.values(from) }.getOrDefault(emptyMap()) }
  return crossInsights(series)
}

@Composable
private fun InsightRow(insight: CrossInsight) {
  val colors = MaterialTheme.colorScheme
  val (icon, sentence, detail) = when (insight) {
    is LinkInsight -> Triple(
      if (insight.higher >=
        insight.lower
      ) Icons.AutoMirrored.Outlined.TrendingUp else Icons.AutoMirrored.Outlined.TrendingDown,
      linkSentence(insight),
      listOf(
        CoreText.insightDays(insight.days)(),
        if (abs(insight.correlation) >= STRONG) CoreText.insightStrong() else CoreText.insightModerate(),
      ).joinToString(" · "),
    )

    is WeekdayInsight -> Triple(
      Icons.Outlined.CalendarMonth,
      CoreText.insightWeekday(
        insight.metric.label().replaceFirstChar { it.uppercase() },
        onWeekday(insight.best),
        insight.metric.format(insight.bestValue),
        onWeekday(insight.worst),
        insight.metric.format(insight.worstValue),
      )(),
      CoreText.insightWeeks(insight.weeks)(),
    )
  }
  Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
    Row(
      Modifier.fillMaxWidth().padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Ic(icon, tint = colors.primary)
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(sentence, style = MaterialTheme.typography.bodyMedium)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
      }
    }
  }
}

private fun linkSentence(insight: LinkInsight): String {
  val feeling: DailyMetric = insight.feeling
  val higher = feeling.format(insight.higher)
  val lower = feeling.format(insight.lower)
  val threshold = insight.threshold
  return if (threshold == null)
    CoreText.insightLinkYesNo(insight.activity.label(), feeling.label(), higher, lower)()
  else
    CoreText.insightLink(insight.activity.label(), insight.activity.format(threshold), feeling.label(), higher, lower)()
}

private fun onWeekday(day: DayOfWeek): String = when (day) {
  DayOfWeek.MONDAY -> CoreText.onMondays()
  DayOfWeek.TUESDAY -> CoreText.onTuesdays()
  DayOfWeek.WEDNESDAY -> CoreText.onWednesdays()
  DayOfWeek.THURSDAY -> CoreText.onThursdays()
  DayOfWeek.FRIDAY -> CoreText.onFridays()
  DayOfWeek.SATURDAY -> CoreText.onSaturdays()
  DayOfWeek.SUNDAY -> CoreText.onSundays()
}

private const val STRONG = 0.6
