package dev.akkraizen.berill.plugins.recipes.ui

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.akkraizen.berill.api.FileAccess
import dev.akkraizen.berill.api.Item
import dev.akkraizen.berill.api.NoFileAccess
import dev.akkraizen.berill.api.PickedFile
import dev.akkraizen.berill.api.PluginContext
import dev.akkraizen.berill.api.ui.display.Ic
import dev.akkraizen.berill.api.ui.interaction.interactive
import dev.akkraizen.berill.api.ui.media.Cover
import dev.akkraizen.berill.api.ui.media.LocalImageFailure
import dev.akkraizen.berill.api.ui.nowMillis
import dev.akkraizen.berill.plugins.recipes.data.Recipe
import dev.akkraizen.berill.plugins.recipes.data.RecipeImage
import dev.akkraizen.berill.plugins.recipes.data.moveRecipeImage
import dev.akkraizen.berill.plugins.recipes.data.recipeImages
import dev.akkraizen.berill.plugins.recipes.i18n.RecipesText
import dev.akkraizen.berill.plugins.recipes.i18n.pluginI18n
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.io.encoding.Base64
import kotlin.math.round

private enum class PhotoFailure(val key: String) { ADD("photos.addFailed"), LOAD("photos.loadFailed") }

internal val LocalRecipeFiles = staticCompositionLocalOf<FileAccess> { NoFileAccess }

@Composable
internal fun rememberImageBytes(data: String?, revision: Int = 0, onFailure: () -> Unit = {}): ByteArray? {
  val failed by rememberUpdatedState(onFailure)
  val files = LocalRecipeFiles.current
  val bytes by produceState<ByteArray?>(null, data, files, revision) {
    value = null
    if (data.isNullOrBlank())
      return@produceState
    for (attempt in 0..2) {
      try {
        val loaded = if (data.startsWith("blob:")) files.loadAttachment(data.removePrefix("blob:"))
        else withContext(Dispatchers.Default) { Base64.decode(data) }
        if (loaded != null) {
          value = loaded
          return@produceState
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) { /* Retry transient failures. */ }
      if (attempt < 2)
        delay((attempt + 1) * 1000L)
    }
    failed()
  }
  return bytes
}

@Composable
internal fun RecipePhotos(ctx: PluginContext, recipeId: String, recipe: Recipe, images: List<Item<RecipeImage>>) {
  val collection = remember(ctx) { recipeImages(ctx) }
  val scope = rememberCoroutineScope()
  var busy by remember { mutableStateOf(false) }
  var photoError by remember { mutableStateOf<PhotoFailure?>(null) }
  var imageRevision by remember { mutableStateOf(0) }
  var viewing by remember { mutableStateOf<String?>(null) }
  val currentImages by rememberUpdatedState(images)
  val drag = remember { ThumbnailDrag() }
  val stride = with(LocalDensity.current) { THUMBNAIL_STRIDE.toPx() }

  fun reorder(id: String, target: Int) {
    moveRecipeImage(currentImages, id, target).forEachIndexed { index, image ->
      if (image.value.position != index.toLong())
        collection.save(image.id, image.value.copy(position = index.toLong()))
    }
  }

  suspend fun addFiles(files: List<PickedFile>) {
    val last = withContext(Dispatchers.Default) {
      collection.all().filter { it.value.recipe == recipeId }
        .maxOfOrNull { it.value.position ?: it.value.createdAt } ?: -1L
    }
    val created = nowMillis()
    files.forEachIndexed { index, file ->
      collection.save(
        ctx.data.newId(),
        RecipeImage(
          recipeId,
          ctx.files.storeAttachment(file.bytes)?.let { "blob:$it" } ?: Base64.encode(file.bytes),
          file.mimeType,
          created + index,
          last + index + 1,
        ),
      )
    }
  }

  suspend fun addSafely(pick: suspend () -> List<PickedFile>) {
    if (busy)
      return
    busy = true
    photoError = null
    try {
      addFiles(pick())
    } catch (
      e: CancellationException,
    ) {
      throw e
    } catch (_: Exception) {
      photoError = PhotoFailure.ADD
    } finally {
      busy = false
    }
  }
  fun attach() {
    scope.launch { addSafely { ctx.files.pickImages() } }
  }

  CompositionLocalProvider(LocalImageFailure provides { photoError = PhotoFailure.LOAD }) {
    Column(
      Modifier.fillMaxWidth().then(
        ctx.files.imageDropTarget(enabled = !busy, onDrop = { files ->
          scope.launch { addSafely { files } }
        }),
      ),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      val main = images.firstOrNull()
      val mainBytes = rememberImageBytes(main?.value?.data, imageRevision) { photoError = PhotoFailure.LOAD }
      Cover(
        recipe.cover,
        categoryIcon(recipe.category),
        Modifier.fillMaxWidth()
          .aspectRatio(4f / 3f)
          .then(
            if (main != null)
              Modifier.interactive(MaterialTheme.shapes.medium) { viewing = main.id }
            else
              Modifier,
          ),
        bytes = mainBytes,
      )
      Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        images.forEach { image ->
          val bytes = rememberImageBytes(image.value.data, imageRevision) { photoError = PhotoFailure.LOAD }
          Cover(
            null,
            categoryIcon(recipe.category),
            Modifier.size(THUMBNAIL_SIZE)
              .draggableThumbnail(drag, image.id, stride) { steps ->
                val from = currentImages.indexOfFirst { it.id == image.id }
                reorder(image.id, from + steps)
              }
              .interactive(MaterialTheme.shapes.small) { viewing = image.id },
            MaterialTheme.shapes.small,
            bytes = bytes,
          )
        }
        AddPhotoTile(busy, onClick = ::attach)
      }
      photoError?.let { problem ->
        Text(
          pluginI18n.text(problem.key),
          color = MaterialTheme.colorScheme.error,
          style = MaterialTheme.typography.bodySmall,
        )
        if (problem == PhotoFailure.LOAD)
          TextButton(onClick = {
            photoError = null
            imageRevision++
          }) { Text(pluginI18n.text("photos.retry")) }
      }
      if (images.isEmpty()) {
        Text(
          RecipesText.attachHint(),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Text(
        pluginI18n.text(if (ctx.files.supportsImageDrop) "photos.desktopHint" else "photos.orderHint"),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    viewing?.let { selected ->
      RecipePhotoViewer(
        images = images,
        selectedId = selected,
        onSelect = { viewing = it },
        onClose = { viewing = null },
        onMakeCover = { reorder(it, 0) },
        onMove = ::reorder,
        onDelete = { id ->
          collection.delete(id)
          viewing = null
        },
      )
    }
  }
}

private val THUMBNAIL_SIZE = 72.dp
private val THUMBNAIL_STRIDE = 80.dp

/** The thumbnail being dragged along the strip and how far it moved. */
@Stable
private class ThumbnailDrag {
  var id by mutableStateOf<String?>(null)
    private set
  var offset by mutableStateOf(0f)

  fun start(imageId: String) {
    id = imageId
    offset = 0f
  }

  fun reset() {
    id = null
    offset = 0f
  }
}

/** A long press picks the thumbnail up; dropping it reports how many places it moved. */
private fun Modifier.draggableThumbnail(
  drag: ThumbnailDrag,
  id: String,
  stride: Float,
  onDrop: (Int) -> Unit,
): Modifier = zIndex(if (drag.id == id) 1f else 0f)
  .graphicsLayer {
    if (drag.id == id) {
      translationX = drag.offset
      scaleX = 1.08f
      scaleY = 1.08f
    }
  }
  .pointerInput(id, stride) {
    detectDragGesturesAfterLongPress(
      onDragStart = { drag.start(id) },
      onDragCancel = { drag.reset() },
      onDragEnd = {
        onDrop(round(drag.offset / stride).toInt())
        drag.reset()
      },
      onDrag = { change, amount ->
        change.consume()
        drag.offset += amount.x
      },
    )
  }

@Composable
private fun AddPhotoTile(busy: Boolean, onClick: () -> Unit) {
  Surface(
    color = MaterialTheme.colorScheme.secondaryContainer,
    shape = MaterialTheme.shapes.small,
    modifier = Modifier.size(
      THUMBNAIL_SIZE,
    ).interactive(MaterialTheme.shapes.small, enabled = !busy, onClick = onClick),
  ) {
    Box(contentAlignment = Alignment.Center) {
      if (busy)
        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
      else
        Ic(Icons.Outlined.AddPhotoAlternate, size = 28.dp, tint = MaterialTheme.colorScheme.onSecondaryContainer)
    }
  }
}
