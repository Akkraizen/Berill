package dev.akkraizen.berill.api.ui.layout

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalWindowInfo

private const val BATCH = 12

/**
 * How many items of a long list inside one lazy item are composed. It starts with one batch, so
 * opening the page does not build every card at once, and is saved so that the scroll position
 * still fits the content after coming back to the page.
 */
@Composable
internal fun rememberShownCount(): MutableIntState = rememberSaveable { mutableIntStateOf(BATCH) }

/** Placed after the shown items: adds the next batch once its place is less than a window below the visible area. */
@Composable
internal fun GrowOnApproach(shown: MutableIntState, total: Int) {
  if (shown.intValue >= total)
    return
  val window = LocalWindowInfo.current.containerSize.height
  Spacer(
    Modifier.fillMaxWidth().onGloballyPositioned {
      if (it.positionInRoot().y < window * 2)
        shown.intValue += BATCH
    },
  )
}
