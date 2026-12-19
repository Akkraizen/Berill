package dev.akkraizen.berill.plugins.nutrition.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.ui.animation.BerillMotion
import dev.akkraizen.berill.api.ui.cards.SectionCard
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.feedback.ProgressLine
import dev.akkraizen.berill.api.ui.formatInt
import dev.akkraizen.berill.plugins.nutrition.data.Norm
import dev.akkraizen.berill.plugins.nutrition.data.Totals
import dev.akkraizen.berill.plugins.nutrition.data.formatNum
import dev.akkraizen.berill.plugins.nutrition.data.kcalText
import dev.akkraizen.berill.plugins.nutrition.data.totals
import dev.akkraizen.berill.plugins.nutrition.i18n.NutritionText
import kotlin.math.abs

@Composable
internal fun SummaryCard(totals: Totals, norm: Norm) {
  val left = norm.kcal - totals.kcal
  SectionCard(NutritionText.eaten(), Icons.Outlined.LocalFireDepartment) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
      KcalRing(
        fraction = if (norm.kcal > 0) (totals.kcal / norm.kcal).toFloat() else 0f,
        over = left < 0,
        modifier = Modifier.size(132.dp),
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(
            totals.kcal.kcalText(),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            NutritionText.kcal(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          if (left >= 0) NutritionText.left() else NutritionText.over(),
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          NutritionText.kcalValue(abs(left).kcalText())(),
          style = MaterialTheme.typography.titleLarge,
          color = if (left >= 0)
            MaterialTheme.colorScheme.primary
          else
            MaterialTheme.colorScheme.error,
        )
        Text(
          "${NutritionText.target()}: ${NutritionText.kcalValue(formatInt(norm.kcal))()}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    MacroLine(NutritionText.protein(), totals.protein, norm.protein, MaterialTheme.colorScheme.primary)
    MacroLine(NutritionText.fat(), totals.fat, norm.fat, MaterialTheme.colorScheme.tertiary)
    MacroLine(NutritionText.carbs(), totals.carbs, norm.carbs, MaterialTheme.colorScheme.secondary)
  }
}

@Composable
internal fun MacroLine(label: String, value: Double, target: Int, color: Color) {
  val over = target > 0 && value > target * 1.1
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row {
      Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
      Text(
        NutritionText.ofTarget(formatNum(value, 0), NutritionText.gramsValue(target.toString())())(),
        style = MaterialTheme.typography.labelLarge,
        color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    ProgressLine(if (target > 0) (value / target).toFloat() else 0f, color = color)
    // Red alone is easy to miss: an overrun is also said in words, with an icon.
    if (over)
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Ic(Icons.Outlined.WarningAmber, size = 14.dp, tint = MaterialTheme.colorScheme.error)
        Text(
          NutritionText.overBy(formatNum(value - target, 0))(),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.error,
        )
      }
  }
}

@Composable
private fun KcalRing(fraction: Float, over: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val animated by
    animateFloatAsState(fraction.coerceIn(0f, 1f), BerillMotion.slowSpatial(), label = "kcal-ring")
  val track = colors.surfaceContainerHighest
  val arc = if (over) colors.error else colors.primary
  Box(modifier, contentAlignment = Alignment.Center) {
    Canvas(Modifier.fillMaxSize()) {
      val stroke = 12.dp.toPx()
      val inset = stroke / 2
      val arcSize = Size(size.width - stroke, size.height - stroke)
      drawArc(
        track,
        0f,
        360f,
        useCenter = false,
        topLeft = Offset(inset, inset),
        size = arcSize,
        style = Stroke(stroke),
      )
      if (animated > 0f) {
        drawArc(
          arc,
          -90f,
          360f * animated,
          useCenter = false,
          topLeft = Offset(inset, inset),
          size = arcSize,
          style = Stroke(stroke, cap = StrokeCap.Round),
        )
      }
    }
    content()
  }
}

/** Protein, fat and carbs written out with grams: "Б 8 Ж 4 У 38" asks the reader to decode it. */
internal fun macroText(p: Double, f: Double, c: Double): String =
  NutritionText.macros(formatNum(p, 0), formatNum(f, 0), formatNum(c, 0))()
