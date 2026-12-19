package dev.akkraizen.berill.widgets

import dev.akkraizen.berill.api.widgets.WidgetAction
import dev.akkraizen.berill.api.widgets.WidgetBlock
import dev.akkraizen.berill.api.widgets.WidgetCheck
import dev.akkraizen.berill.api.widgets.WidgetDay
import dev.akkraizen.berill.api.widgets.WidgetRow
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WidgetLayoutTest {
  private fun rows(n: Int) = WidgetBlock.Rows((1..n).map { WidgetRow("Задача $it", action = WidgetAction.OpenHome) })

  @Test fun shortListIsAPlainColumnAndLongOneScrolls() {
    assertTrue(WidgetLayout.fits(listOf(rows(3)), 250f, 250f))
    assertFalse(WidgetLayout.fits(listOf(rows(12)), 250f, 250f))
  }

  @Test fun moreHeightFitsMore() {
    val checks = WidgetBlock.Checks((1..5).map { WidgetCheck("Привычка $it", false, WidgetAction.Run("t$it")) })
    assertFalse(WidgetLayout.fits(listOf(checks), 180f, 180f))
    assertTrue(WidgetLayout.fits(listOf(checks), 180f, 400f))
  }

  @Test fun shortWidgetIsCompact() {
    assertTrue(WidgetLayout.compact(40f))
    assertTrue(WidgetLayout.compact(90f))
    assertFalse(WidgetLayout.compact(110f))
  }

  @Test fun gridNeverOverflowsAndKeepsItsColumns() {
    for (width in listOf(110f, 180f, 220f, 250f, 320f, 400f)) {
      for (trailing in listOf(true, false)) {
        val grid = WidgetLayout.grid(width, trailing)
        val used = grid.label + grid.slot * 7 + grid.trailing
        assertTrue(
          used <= WidgetLayout.contentWidth(width) + 0.01f || grid.label == 0f,
          "width $width overflows: $used",
        )
        assertTrue(grid.cell in 8f..grid.slot, "width $width: cell ${grid.cell} slot ${grid.slot}")
      }
    }
  }

  @Test fun gridLabelGrowsWithWidth() {
    assertTrue(WidgetLayout.grid(320f, true).label > WidgetLayout.grid(180f, true).label)
  }

  @Test fun monthCountsOnlyWeeksOfTheMonth() {
    val days = (1..42).map { WidgetDay(it.toString(), inMonth = it in 3..33) }
    assertEquals(5, WidgetLayout.weeks(WidgetBlock.Month(emptyList(), days)))
  }

  @Test fun longTextTakesMoreLines() {
    val short = WidgetLayout.estimate(WidgetBlock.Text("Коротко"), 200f)
    val long = WidgetLayout.estimate(WidgetBlock.Text("Очень длинный текст ".repeat(10)), 200f)
    assertTrue(long > short)
  }
}
