package dev.akkraizen.berill

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import dev.akkraizen.berill.api.ui.cards.SectionCard
import dev.akkraizen.berill.api.ui.cards.sectionCardItems
import dev.akkraizen.berill.api.ui.layout.PluginList
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A card built from lazy items must look like a SectionCard holding the same rows. */
@OptIn(ExperimentalComposeUiApi::class)
class SectionCardItemsRenderTest {
  private val rows = (1..5).map { "Row $it" }

  private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)

  private fun bounds(scene: ImageComposeScene, text: String) = scene.semanticsOwners
    .flatMap { nodes(it.rootSemanticsNode) }
    .first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } }
    .boundsInRoot

  @Test fun lazyCardRowsSitWhereSectionCardRowsSit() {
    val scene = ImageComposeScene(820, 560, density = androidx.compose.ui.unit.Density(1f)) {
      MaterialTheme(lightColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
          Row {
            PluginList(Modifier.width(400.dp)) {
              item { SectionCard("Column") { rows.forEach { Text("A $it") } } }
            }
            PluginList(Modifier.width(400.dp)) {
              sectionCardItems("lazy", "Lazy", rows, itemKey = { it }) { Text("B $it", Modifier.fillMaxWidth()) }
            }
          }
        }
      }
    }
    try {
      repeat(3) { scene.render(it * 16_000_000L).close() }
      for (row in rows) {
        val column = bounds(scene, "A $row")
        val lazy = bounds(scene, "B $row")
        assertTrue(abs(column.top - lazy.top) < 1f, "$row: Column at ${column.top}, lazy at ${lazy.top}")
      }
      assertEquals(bounds(scene, "Column").top, bounds(scene, "Lazy").top)
      val image = scene.render(64_000_000L)
      try {
        val data = image.encodeToData()!!
        File(System.getProperty("berill.uiEvidenceDir"), "section-card-items.png").apply {
          parentFile.mkdirs()
          writeBytes(data.bytes)
        }
        data.close()
      } finally {
        image.close()
      }
    } finally {
      scene.close()
    }
  }
}
