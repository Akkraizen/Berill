package dev.akkraizen.berill.core.ui.onboarding

import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.nativePaint

internal actual fun Paint.dither() {
  nativePaint.isDither = true
}
