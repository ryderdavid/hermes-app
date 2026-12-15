package com.ryderdavid.hermes.ui.artifacts

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.SingletonImageLoader
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.surfaces.MediaImage
import com.ryderdavid.hermes.data.surfaces.MediaImages
import com.ryderdavid.hermes.data.surfaces.SurfaceDashboard
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val ImageShape = RoundedCornerShape(20.dp)
private val InlineMaxHeight = 360.dp

/** The largest host image fetched for the chat; a bigger file shows the failure card. */
private const val MAX_IMAGE_BYTES = 25 * 1024 * 1024

/** Decoded pictures are scaled down to at most this many pixels on their long side. */
private const val MAX_IMAGE_SIDE = 2048

/** Each `MEDIA:` image in a finished assistant reply, inline under its prose. Tap one to zoom. */
@Composable
fun MediaImageAttachments(text: String, modifier: Modifier = Modifier) {
    val images = remember(text) { MediaImages.images(text) }
    if (images.isEmpty()) return
    Column(modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        images.forEach { MediaImageAttachment(it) }
    }
}

@Composable
fun MediaImageAttachment(image: MediaImage, modifier: Modifier = Modifier) {
    val workspace = LocalWorkspace.current
    val context = LocalContext.current
    val connectionId = workspace.connection.id
    val cacheKey = connectionId + "\n" + image.source
    var bitmap by remember(cacheKey) { mutableStateOf(ImageCache.get(cacheKey)) }
    var error by remember(cacheKey) { mutableStateOf<String?>(null) }
    var reloadKey by remember(cacheKey) { mutableIntStateOf(0) }
    var open by remember(cacheKey) { mutableStateOf(false) }

    LaunchedEffect(cacheKey, reloadKey) {
        if (bitmap != null && reloadKey == 0) return@LaunchedEffect
        error = null
        try {
            val loaded = if (image.remote) {
                val request = ImageRequest.Builder(context).data(image.source).size(MAX_IMAGE_SIDE).build()
                when (val result = SingletonImageLoader.get(context).execute(request)) {
                    is SuccessResult -> result.image.toBitmap().asImageBitmap()
                    is ErrorResult -> throw IllegalStateException(result.throwable.message ?: "Couldn't load the image", result.throwable)
                }
            } else {
                val bytes = SurfaceDashboard(workspace).download(image.source, null, MAX_IMAGE_BYTES)
                withContext(Dispatchers.Default) { decodeBounded(bytes) }
                    ?: throw IllegalStateException("Not an image this phone can show")
            }
            ImageCache.put(cacheKey, loaded)
            bitmap = loaded
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            error = e.friendlyMessage()
        }
    }

    val shown = bitmap
    when {
        shown != null -> {
            Box(modifier.fillMaxWidth()) {
                Image(
                    bitmap = shown,
                    contentDescription = image.fileName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .heightIn(max = InlineMaxHeight)
                        .aspectRatio(shown.width.toFloat() / shown.height.coerceAtLeast(1))
                        .clip(ImageShape)
                        .clickable(onClickLabel = "Zoom ${image.fileName}", role = Role.Image) { open = true },
                )
            }
            if (open) MediaImageViewer(shown, image.fileName, onDismiss = { open = false })
        }
        error != null -> {
            OutlinedCard(modifier.fillMaxWidth(), shape = ImageShape) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .clickable(onClickLabel = "Retry image") { reloadKey++ }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.BrokenImage, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(image.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            (error ?: "Couldn't load image") + " · tap to retry",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        else -> {
            Surface(
                modifier = modifier.fillMaxWidth().height(180.dp),
                shape = ImageShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Box(contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(32.dp)) }
            }
        }
    }
}

/** Full screen: pinch to zoom, drag to pan while zoomed, double-tap to zoom in or out. */
@Composable
fun MediaImageViewer(bitmap: ImageBitmap, name: String, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BackHandler(onBack = onDismiss)
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        var size by remember { mutableStateOf(IntSize.Zero) }
        fun clamp(o: Offset, s: Float): Offset {
            val maxX = size.width * (s - 1f) / 2f
            val maxY = size.height * (s - 1f) / 2f
            return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
        }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Image(
                bitmap = bitmap,
                contentDescription = name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { size = it }
                    .pointerInput(Unit) {
                        detectTapGestures(onDoubleTap = { tap ->
                            if (scale > 1f) {
                                scale = 1f; offset = Offset.Zero
                            } else {
                                val target = DOUBLE_TAP_SCALE
                                val center = Offset(size.width / 2f, size.height / 2f)
                                scale = target
                                offset = clamp((center - tap) * (target - 1f), target)
                            }
                        })
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val next = (scale * zoom).coerceIn(1f, MAX_SCALE)
                            scale = next
                            offset = if (next > 1f) clamp(offset + pan, next) else Offset.Zero
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    name, color = Color.White, style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                FilledTonalIconButton(
                    onClick = onDismiss,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.55f), contentColor = Color.White,
                    ),
                ) { Icon(Icons.Rounded.Close, contentDescription = "Close image") }
            }
        }
    }
}

private const val MAX_SCALE = 5f
private const val DOUBLE_TAP_SCALE = 2.5f

/** [bytes] decoded, scaled down by powers of two until its long side is at most [MAX_IMAGE_SIDE]. */
private fun decodeBounded(bytes: ByteArray): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_IMAGE_SIDE) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}

/** Scrolling an image out of the list and back must not download it again. */
private object ImageCache {
    private const val MAX_ENTRIES = 12
    private val images = object : LinkedHashMap<String, ImageBitmap>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean = size > MAX_ENTRIES
    }
    @Synchronized fun get(key: String): ImageBitmap? = images[key]
    @Synchronized fun put(key: String, image: ImageBitmap) { images[key] = image }
}
