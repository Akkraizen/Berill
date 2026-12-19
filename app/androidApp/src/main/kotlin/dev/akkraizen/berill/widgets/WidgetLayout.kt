package dev.akkraizen.berill.widgets

import dev.akkraizen.berill.api.widgets.WidgetBlock
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Size decisions for the widget frame, kept apart from the composables so they can be tested. All values are dp.
 * Glance cannot measure, so heights are estimates, deliberately on the high side: an overestimate only switches
 * a widget to a scrolling list, an underestimate would cut its last lines off.
 */
internal object WidgetLayout {
  const val PADDING_H = 12f
  const val PADDING_V = 10f
  const val COMPACT_PADDING_V = 4f
  const val HEADER = 40f
  const val HEADER_GAP = 6f
  const val BLOCK_GAP = 6f

  /** Below this height only the header fits: the widget shrinks to a strip. */
  const val COMPACT_HEIGHT = 100f

  /** Below this height the header drops its subtitle: title and buttons alone fill a one-row strip. */
  const val SUBTITLE_MIN_HEIGHT = 56f

  /** Below this width the header keeps one button and grids use small cells. */
  const val NARROW_WIDTH = 220f

  /** Month cells are never shorter than this, whatever the widget height. */
  const val MONTH_MIN_CELL = 26f

  private const val TEXT_LINE = 18f
  private const val LARGE_LINE = 26f
  private const val CHAR_WIDTH = 7f

  fun compact(height: Float): Boolean = height < COMPACT_HEIGHT

  fun narrow(width: Float): Boolean = width < NARROW_WIDTH

  fun headerButtons(width: Float): Int = if (width < 150f) 1 else 2

  /** Height left for the blocks under the header. */
  fun bodyHeight(height: Float): Float = height - PADDING_V * 2 - HEADER - HEADER_GAP

  fun contentWidth(width: Float): Float = width - PADDING_H * 2

  /** Whether [blocks] fit without scrolling; when they do, a plain column is drawn instead of a list. */
  fun fits(blocks: List<WidgetBlock>, width: Float, height: Float): Boolean {
    val total = blocks.sumOf { estimate(it, contentWidth(width)).toDouble() } + BLOCK_GAP * (blocks.size - 1)
    return total <= bodyHeight(height)
  }

  fun estimate(block: WidgetBlock, width: Float): Float = when (block) {
    is WidgetBlock.Text -> if (block.large)
      lines(block.text, width, 2, CHAR_WIDTH * 1.4f) * LARGE_LINE
    else
      lines(block.text, width, 6, CHAR_WIDTH) * TEXT_LINE

    is WidgetBlock.Rows -> block.items.sumOf { (if (it.subtitle != null) 54.0 else 40.0) + BLOCK_GAP }.toFloat()

    is WidgetBlock.Checks -> block.items.size * (44f + BLOCK_GAP)

    is WidgetBlock.Buttons -> ceil(block.items.size / buttonsPerRow(block.items.map { it.label }, width).toFloat()) *
      48f

    is WidgetBlock.Bar -> 30f

    is WidgetBlock.Metrics -> if (block.items.any { it.subtitle != null }) 74f else 58f

    is WidgetBlock.Ring -> 76f

    is WidgetBlock.Sparkline -> 84f

    is WidgetBlock.Grid -> (if (block.header.isEmpty()) 0f else 16f) + block.rows.size * 24f

    is WidgetBlock.Month -> 16f + weeks(block) * MONTH_MIN_CELL

    is WidgetBlock.Countdown -> 44f

    is WidgetBlock.Card -> 110f
  }

  fun weeks(block: WidgetBlock.Month): Int = block.days.chunked(7).count { week -> week.any { it.inMonth } }

  fun buttonsPerRow(labels: List<String>, width: Float): Int = when {
    labels.all { it.length <= 3 } -> if (narrow(width)) 3 else 5
    narrow(width) -> 2
    else -> 3
  }

  private fun lines(text: String, width: Float, max: Int, charWidth: Float): Int {
    val perLine = floor(width / charWidth).toInt().coerceAtLeast(1)
    val wrapped = text.split('\n').sumOf { ceil(it.length.coerceAtLeast(1) / perLine.toDouble()).toInt() }
    return wrapped.coerceIn(1, max)
  }

  /** Widths of a habit grid row, so that the header and every row line up and never overflow. */
  class Grid(val label: Float, val slot: Float, val cell: Float, val trailing: Float)

  fun grid(width: Float, hasTrailing: Boolean): Grid {
    val available = contentWidth(width)
    val trailing = if (hasTrailing) 40f else 0f
    val slot = ((available - trailing - MIN_GRID_LABEL) / 7f).coerceIn(12f, 24f)
    val label = (available - trailing - slot * 7f).coerceAtLeast(0f)
    return Grid(label = label, slot = slot, cell = (slot - 4f).coerceAtLeast(8f), trailing = trailing)
  }

  private const val MIN_GRID_LABEL = 56f
}
