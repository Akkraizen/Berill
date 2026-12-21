package dev.akkraizen.berill.core.ui.onboarding

import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.skiaPaint

internal actual fun Paint.dither() {
  skiaPaint.isDither = true
}
