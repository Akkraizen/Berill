package dev.akkraizen.berill.widgets

import dev.akkraizen.berill.api.widgets.WidgetAction
import dev.akkraizen.berill.api.widgets.WidgetBlock
import dev.akkraizen.berill.api.widgets.WidgetCheck
import dev.akkraizen.berill.api.widgets.WidgetContent
import dev.akkraizen.berill.core.widgets.WidgetHub
import kotlinx.serialization.json.Json
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WidgetOptimismTest {
  private val water = WidgetAction.Run("toggle", mapOf("id" to "water"))
  private val read = WidgetAction.Run("toggle", mapOf("id" to "read"))

  private val content = WidgetContent(
    title = "Привычки",
    blocks = listOf(
      WidgetBlock.Text("Сегодня"),
      WidgetBlock.Checks(listOf(WidgetCheck("Вода", false, water), WidgetCheck("Чтение", true, read))),
    ),
  )

  private fun checks(content: WidgetContent?) =
    content!!.blocks.filterIsInstance<WidgetBlock.Checks>().single().items.map { it.checked }

  @Test fun tappedCheckboxFlipsAndOthersStay() {
    assertEquals(listOf(true, true), checks(WidgetOptimism.expected(content, water)))
    assertEquals(listOf(false, false), checks(WidgetOptimism.expected(content, read)))
  }

  @Test fun actionDecodedFromJsonMatchesItsCheckbox() {
    val decoded = WidgetHub.parseAction(Json.encodeToString(WidgetAction.serializer(), water))!!
    assertEquals(listOf(true, true), checks(WidgetOptimism.expected(content, decoded)))
  }

  @Test fun unknownOrAppOpeningActionsAreNotGuessed() {
    assertNull(WidgetOptimism.expected(content, WidgetAction.Run("add_water")))
    assertNull(WidgetOptimism.expected(content, water.copy(opensApp = true)))
    assertNull(WidgetOptimism.expected(content, WidgetAction.OpenHome))
  }
}
