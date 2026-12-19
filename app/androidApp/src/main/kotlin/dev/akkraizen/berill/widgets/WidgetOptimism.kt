package dev.akkraizen.berill.widgets

import dev.akkraizen.berill.api.widgets.WidgetAction
import dev.akkraizen.berill.api.widgets.WidgetBlock
import dev.akkraizen.berill.api.widgets.WidgetContent

/**
 * Predicts how a widget looks after a tap, so it can be redrawn at once instead of after the data is written
 * and the content rebuilt. Only results that are certain are predicted: a tapped checkbox flips. The real
 * rebuild that follows replaces the guess, and corrects it if the action failed.
 */
internal object WidgetOptimism {
  /** The content expected after [action], or null when it cannot be told in advance. */
  fun expected(content: WidgetContent, action: WidgetAction): WidgetContent? {
    if (action !is WidgetAction.Run || action.opensApp)
      return null
    var hit = false
    val blocks = content.blocks.map { block ->
      if (block !is WidgetBlock.Checks)
        return@map block
      WidgetBlock.Checks(
        block.items.map { check ->
          if (check.action == action) {
            hit = true
            check.copy(checked = !check.checked)
          } else {
            check
          }
        },
      )
    }
    return if (hit) content.copy(blocks = blocks) else null
  }
}
