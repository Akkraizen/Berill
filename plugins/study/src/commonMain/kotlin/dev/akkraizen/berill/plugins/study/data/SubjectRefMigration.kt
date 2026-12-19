package dev.akkraizen.berill.plugins.study.data

import dev.akkraizen.berill.api.MaintenanceSource
import dev.akkraizen.berill.api.PluginContext

/**
 * Tasks name their subject by title. Older MCP calls and demo data stored the subject's id instead,
 * which leaked into deadline titles; this rewrites such ids to the subject's title.
 */
internal class SubjectRefMigration(private val ctx: PluginContext) : MaintenanceSource {
  override suspend fun update() {
    val titles = subjects(ctx).all().associate { it.id to it.value.title }
    tasks(ctx).all().forEach { item ->
      val title = item.value.subject?.let(titles::get)
      if (title != null)
        tasks(ctx).save(item.id, item.value.copy(subject = title))
    }
  }
}
