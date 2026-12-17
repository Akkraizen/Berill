package dev.akkraizen.berill.core

import dev.akkraizen.berill.api.i18n.AppLanguage
import dev.akkraizen.berill.api.i18n.I18n
import dev.akkraizen.berill.api.ui.dateInputText
import dev.akkraizen.berill.api.ui.formatDecimal
import dev.akkraizen.berill.api.ui.formatInt
import dev.akkraizen.berill.api.ui.toDateOrNull
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DisplayFormatsTest {
  private fun <T> inLanguage(code: String, block: () -> T): T {
    val previous = I18n.language
    I18n.language = AppLanguage.fromCode(code)!!
    try {
      return block()
    } finally {
      I18n.language = previous
    }
  }

  @Test
  fun decimalsUseTheLanguageSeparatorAndGroupThousands() {
    inLanguage("ru") {
      assertEquals("107,5", formatDecimal(107.5))
      assertEquals("0,75", formatDecimal(0.75, 2))
      assertEquals("4\u00A0875", formatDecimal(4875.0))
      assertEquals("1\u00A0250\u00A0000,5", formatDecimal(1_250_000.5))
      assertEquals("−12\u00A0480", formatDecimal(-12_480.0))
      assertEquals("16", formatDecimal(16.0, 2))
      assertEquals("0", formatDecimal(-0.01))
    }
    inLanguage("en") {
      assertEquals("107.5", formatDecimal(107.5))
      assertEquals("2.25", formatDecimal(2.25, 2))
    }
  }

  @Test
  fun integersGroupThousands() {
    assertEquals("950", formatInt(950))
    assertEquals("10\u00A0120", formatInt(10_120))
    assertEquals("−2\u00A0370", formatInt(-2370))
  }

  @Test
  fun datesAreTypedAsDayMonthYearAndStoredAsIso() {
    assertEquals(LocalDate(2026, 12, 17), "17.12.2026".toDateOrNull())
    assertEquals(LocalDate(2026, 1, 5), "5.1.2026".toDateOrNull())
    assertEquals(LocalDate(2026, 12, 17), "2026-12-17".toDateOrNull())
    assertEquals(LocalDate(2026, 12, 17), "2026-12-17T08:30".toDateOrNull())
    assertNull("31.02.2026".toDateOrNull())
    assertNull("17.12.26".toDateOrNull())
    assertEquals("17.12.2026", dateInputText("2026-12-17"))
    assertEquals("17.12", dateInputText("17.12"))
    assertEquals("", dateInputText(null))
  }
}
