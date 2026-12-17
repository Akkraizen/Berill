package dev.akkraizen.berill.api.ui

import dev.akkraizen.berill.api.i18n.I18n
import kotlin.math.abs
import kotlin.math.roundToLong

/** Groups thousands; a no-break space, so a number never wraps across lines. */
private const val GROUP_SEPARATOR = '\u00A0'

/**
 * A number for reading, not for an input field: rounded to at most [decimals] places with trailing zeros dropped,
 * thousands grouped ("12 480") and the language's decimal separator ("107,5" in Russian, "107.5" in English).
 * Negative values use a true minus sign. Never parse the result back; fields keep plain digits.
 */
fun formatDecimal(value: Double, decimals: Int = 1): String {
  if (!value.isFinite())
    return value.toString()
  var factor = 1L
  repeat(decimals.coerceAtLeast(0)) { factor *= 10 }
  val scaled = (abs(value) * factor).roundToLong()
  val whole = groupThousands((scaled / factor).toString())
  val fraction = if (decimals > 0) (scaled % factor).toString().padStart(decimals, '0').trimEnd('0') else ""
  val sign = if (value < 0 && scaled != 0L) "−" else ""
  return sign + whole + if (fraction.isEmpty()) "" else I18n.text("numbers.decimalSeparator") + fraction
}

/** A whole number for reading, thousands grouped: "10 120". */
fun formatInt(value: Long): String = (if (value < 0) "−" else "") + groupThousands(abs(value).toString())

fun formatInt(value: Int): String = formatInt(value.toLong())

private fun groupThousands(digits: String): String =
  digits.reversed().chunked(3).joinToString(GROUP_SEPARATOR.toString()).reversed()
