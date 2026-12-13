package dev.akkraizen.berill.api.ui.charts

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.i18n.I18n
import dev.akkraizen.berill.api.ui.animation.BerillMotion
import dev.akkraizen.berill.api.ui.feedback.EmptyHint
import dev.akkraizen.berill.api.ui.feedback.ProgressLine
import dev.akkraizen.berill.api.ui.feedback.color
import dev.akkraizen.berill.api.ui.selection.ChoiceChips
import kotlinx.datetime.LocalDate
import kotlin.math.abs

@Composable
fun StatisticsPeriod(days: Int, onChange: (Int) -> Unit) {
  ChoiceChips(listOf(7, 30, 90), days, { I18n.plural("charts.days", it, "count" to it) }, onChange)
}

private val CHART_HEIGHT = 180.dp
private val VALUE_AXIS_WIDTH = 64.dp
private val CHART_INSET = 8.dp
private const val GRID_LINES = 4

/** Above this many points a line chart draws only the selected dot. */
private const val MAX_DOTTED_POINTS = 31

@Composable
fun StatisticsChart(
  labels: List<String>,
  series: List<ChartSeries>,
  modifier: Modifier = Modifier,
  kind: ChartKind = ChartKind.Bars,
  target: Double? = null,
  positions: List<Double>? = null,
  valueLabel: (Double) -> String = ::chartNumber,
) {
  if (labels.isEmpty() || series.none { line -> line.values.any { it?.isFinite() == true } }) {
    EmptyHint(I18n.text("charts.empty"))
    return
  }
  require(series.all { it.values.size == labels.size })
  val colors = MaterialTheme.colorScheme
  val palette = listOf(colors.primary, colors.tertiary, colors.secondary, colors.error)
  val xValues = positions?.takeIf { it.size == labels.size && it.all(Double::isFinite) }
    ?: labels.indices.map(Int::toDouble)
  val plot = remember(labels, series, kind, target, xValues) {
    val bounds = chartBounds(series.flatMap { it.values }, target, includeZero = kind == ChartKind.Bars)
    Plot(labels, series, kind, xValues, bounds)
  }
  var selected by remember(labels, series) { mutableIntStateOf(lastFilledIndex(labels, series)) }
  var table by rememberSaveable { mutableStateOf(false) }
  val reveal = remember { Animatable(0f) }
  LaunchedEffect(labels, series) {
    reveal.snapTo(0f)
    reveal.animateTo(1f, BerillMotion.slowSpatial())
  }
  val goal = target?.takeIf { it.isFinite() }

  Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    ChartLegend(series, palette, goal?.let { "${I18n.text("charts.target")}: ${valueLabel(it)}" })
    Row(Modifier.fillMaxWidth()) {
      ValueAxis(plot.bounds, valueLabel)
      ChartCanvas(plot, palette, selected, { reveal.value }, goal, { selected = it }, Modifier.weight(1f))
    }
    LabelAxis(labels)
    SelectedPoint(plot, palette, selected, valueLabel, onSelect = { selected = it })
    TextButton(onClick = { table = !table }) {
      Text(I18n.text(if (table) "charts.hideTable" else "charts.table"))
    }
    if (table)
      ChartTable(labels, series, valueLabel)
  }
}

private fun lastFilledIndex(labels: List<String>, series: List<ChartSeries>): Int =
  labels.indices.lastOrNull { i -> series.any { it.values[i]?.isFinite() == true } } ?: labels.lastIndex

private fun valueText(value: Double?, valueLabel: (Double) -> String): String =
  value?.takeIf { it.isFinite() }?.let(valueLabel) ?: I18n.text("charts.missing")

/** The chart's data with the horizontal range its points span. */
private class Plot(
  val labels: List<String>,
  val series: List<ChartSeries>,
  val kind: ChartKind,
  val xValues: List<Double>,
  val bounds: ChartBounds,
) {
  val xLow = xValues.min()
  val xSpan = (xValues.max() - xLow).coerceAtLeast(1.0)

  /** Index of the label nearest to a tap at [x] on a canvas [width] wide. */
  fun indexAt(x: Float, width: Float, inset: Float): Int {
    if (kind == ChartKind.Bars)
      return (x / width.coerceAtLeast(1f) * labels.size).toInt().coerceIn(labels.indices)
    val fraction = ((x - inset) / (width - inset * 2).coerceAtLeast(1f)).coerceIn(0f, 1f)
    return labels.indices.minBy { abs((xValues[it] - xLow) / xSpan - fraction) }
  }
}

/** Maps chart values to canvas coordinates. */
private class PlotArea(private val plot: Plot, private val size: Size, val inset: Float) {
  val height = size.height - inset * 2
  val bottom = size.height - inset

  fun y(value: Double): Float = inset + (1 - plot.bounds.fraction(value)) * height

  fun x(index: Int): Float = when {
    plot.kind == ChartKind.Bars -> (index + 0.5f) * size.width / plot.labels.size
    plot.labels.size == 1 -> size.width / 2
    else -> inset + ((plot.xValues[index] - plot.xLow) / plot.xSpan * (size.width - inset * 2)).toFloat()
  }
}

@Composable
private fun ChartLegend(series: List<ChartSeries>, palette: List<Color>, goal: String?) {
  FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    series.forEachIndexed { i, line ->
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(palette[i % palette.size]))
        Text(line.label, style = MaterialTheme.typography.labelMedium)
      }
    }
    if (goal != null)
      Text(goal, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

@Composable
private fun ValueAxis(bounds: ChartBounds, valueLabel: (Double) -> String) {
  Column(
    Modifier.width(VALUE_AXIS_WIDTH).height(CHART_HEIGHT).padding(vertical = CHART_INSET),
    verticalArrangement = Arrangement.SpaceBetween,
  ) {
    AxisText(valueLabel(bounds.high))
    AxisText(valueLabel(bounds.low))
  }
}

@Composable
private fun LabelAxis(labels: List<String>) {
  Row(Modifier.fillMaxWidth().padding(start = VALUE_AXIS_WIDTH), horizontalArrangement = Arrangement.SpaceBetween) {
    AxisText(labels.first(), Modifier.weight(1f))
    if (labels.size > 1)
      AxisText(labels.last(), Modifier.weight(1f), TextAlign.End)
  }
}

@Composable
private fun AxisText(text: String, modifier: Modifier = Modifier, align: TextAlign? = null) {
  Text(
    text,
    modifier,
    style = MaterialTheme.typography.labelSmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = align,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
  )
}

@Composable
private fun ChartCanvas(
  plot: Plot,
  palette: List<Color>,
  selected: Int,
  reveal: () -> Float,
  goal: Double?,
  onSelect: (Int) -> Unit,
  modifier: Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val description = I18n.text("charts.description")
  val select by rememberUpdatedState(onSelect)
  Canvas(
    modifier.height(CHART_HEIGHT).semantics { contentDescription = description }.pointerInput(plot) {
      detectTapGestures { point -> select(plot.indexAt(point.x, size.width.toFloat(), CHART_INSET.toPx())) }
    },
  ) {
    val area = PlotArea(plot, size, CHART_INSET.toPx())
    drawGrid(area, colors.outlineVariant)
    val selectedX = area.x(selected)
    drawLine(colors.outlineVariant, Offset(selectedX, area.inset), Offset(selectedX, area.bottom), 1.dp.toPx())
    plot.series.forEachIndexed { lineIndex, line ->
      val color = palette[lineIndex % palette.size]
      if (plot.kind == ChartKind.Bars)
        drawBars(area, plot, lineIndex, color, selected, reveal())
      else
        clipRect(right = size.width * reveal()) {
          drawLineSeries(area, line, color, selected, dotted = plot.labels.size <= MAX_DOTTED_POINTS)
        }
    }
    if (goal != null)
      drawLine(
        colors.onSurfaceVariant,
        Offset(0f, area.y(goal)),
        Offset(size.width, area.y(goal)),
        1.5.dp.toPx(),
        pathEffect = dashes(6.dp.toPx(), 4.dp.toPx()),
      )
  }
}

private fun dashes(dash: Float, gap: Float) = PathEffect.dashPathEffect(floatArrayOf(dash, gap))

private fun DrawScope.drawGrid(area: PlotArea, color: Color) {
  repeat(GRID_LINES) { i ->
    val gridY = area.inset + area.height * i / (GRID_LINES - 1)
    drawLine(
      color,
      Offset(0f, gridY),
      Offset(size.width, gridY),
      1.dp.toPx(),
      pathEffect = dashes(4.dp.toPx(), 4.dp.toPx()),
    )
  }
}

/** Bars of one series; several series stand side by side within a label's slot and grow from zero. */
private fun DrawScope.drawBars(area: PlotArea, plot: Plot, lineIndex: Int, color: Color, selected: Int, reveal: Float) {
  val seriesCount = plot.series.size
  val slot = size.width / plot.labels.size
  val barWidth = (slot * 0.72f / seriesCount).coerceAtMost(28.dp.toPx())
  val baseline = area.y(0.0)
  plot.series[lineIndex].values.forEachIndexed { i, value ->
    if (value == null || !value.isFinite())
      return@forEachIndexed
    val top = baseline + (area.y(value) - baseline) * reveal
    val left = area.x(i) + (lineIndex - (seriesCount - 1) / 2f) * barWidth - barWidth * 0.42f
    val height = abs(top - baseline)
    drawRoundRect(
      color.copy(alpha = if (i == selected) 1f else 0.72f),
      Offset(left, minOf(top, baseline)),
      Size(barWidth * 0.84f, height),
      CornerRadius(minOf(4.dp.toPx(), height / 2)),
    )
  }
}

private fun DrawScope.drawLineSeries(area: PlotArea, line: ChartSeries, color: Color, selected: Int, dotted: Boolean) {
  line.values.forEachIndexed { i, value ->
    if (value == null || !value.isFinite())
      return@forEachIndexed
    val point = Offset(area.x(i), area.y(value))
    val from = (i - 1 downTo 0).firstOrNull { line.values[it]?.isFinite() == true }
    val previous = from?.let { line.values[it] }
    if (from != null && previous != null)
      drawSegment(area, Offset(area.x(from), area.y(previous)), point, color, gap = from < i - 1)
    if (dotted || i == selected)
      drawCircle(color, if (i == selected) 5.dp.toPx() else 3.dp.toPx(), point)
  }
}

/** A line between two points with a soft fill below; a fainter dashed one bridges missing values. */
private fun DrawScope.drawSegment(area: PlotArea, from: Offset, to: Offset, color: Color, gap: Boolean) {
  val fill = Path().apply {
    moveTo(from.x, from.y)
    lineTo(to.x, to.y)
    lineTo(to.x, area.bottom)
    lineTo(from.x, area.bottom)
    close()
  }
  val fillAlpha = if (gap) 0.08f else 0.16f
  drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = fillAlpha), Color.Transparent)))
  drawLine(
    if (gap) color.copy(alpha = 0.6f) else color,
    from,
    to,
    if (gap) 2.dp.toPx() else 3.dp.toPx(),
    StrokeCap.Round,
    pathEffect = if (gap) dashes(6.dp.toPx(), 5.dp.toPx()) else null,
  )
}

/** The selected label with every series' value, and arrows to step between labels. */
@Composable
private fun SelectedPoint(
  plot: Plot,
  palette: List<Color>,
  selected: Int,
  valueLabel: (Double) -> String,
  onSelect: (Int) -> Unit,
) {
  Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
      IconButton(onClick = { onSelect(selected - 1) }, enabled = selected > 0) {
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, I18n.text("charts.previous"))
      }
      Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(plot.labels[selected], style = MaterialTheme.typography.labelLarge)
        plot.series.forEachIndexed { i, line ->
          Text(
            "${line.label}: ${valueText(line.values[selected], valueLabel)}",
            style = MaterialTheme.typography.bodySmall,
            color = palette[i % palette.size],
          )
        }
      }
      IconButton(onClick = { onSelect(selected + 1) }, enabled = selected < plot.labels.lastIndex) {
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, I18n.text("charts.next"))
      }
    }
  }
}

@Composable
private fun ChartTable(labels: List<String>, series: List<ChartSeries>, valueLabel: (Double) -> String) {
  labels.forEachIndexed { index, label ->
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
      Column(horizontalAlignment = Alignment.End) {
        series.forEach { line ->
          Text(
            "${line.label}: ${valueText(line.values[index], valueLabel)}",
            style = MaterialTheme.typography.bodySmall,
          )
        }
      }
    }
  }
}

@Composable
fun CategoryChart(values: List<Pair<String, Double>>, valueLabel: (Double) -> String = ::chartNumber) {
  val valid = values.filter { it.second.isFinite() && it.second >= 0 }
  if (valid.none { it.second > 0 }) {
    EmptyHint(I18n.text("charts.empty"))
    return
  }
  val max = valid.maxOf { it.second }
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    valid.forEach { (label, value) ->
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Text(
            label,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Text(valueLabel(value), style = MaterialTheme.typography.labelLarge)
        }
        ProgressLine((value / max).toFloat())
      }
    }
  }
}

@Composable
fun MonthlyActivityChart(dates: List<LocalDate>, label: String) {
  val values = monthlyActivity(dates)
  StatisticsChart(
    values.map { it.first.title },
    listOf(ChartSeries(label, values.map { it.second })),
  )
}
