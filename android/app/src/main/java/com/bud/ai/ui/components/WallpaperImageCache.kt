package com.bud.ai.ui.components

import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.bud.ai.data.preferences.WallpaperStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Small in-memory cache so the background, preview and thumbnails share decoded wallpapers. */
private object WallpaperImageCache {
    private val cache = object : LruCache<String, ImageBitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    fun get(key: String): ImageBitmap? = cache.get(key)
    fun put(key: String, image: ImageBitmap) {
        cache.put(key, image)
    }
}

// Lint misreads the early `return@produceState`: both paths assign `value`.
@Suppress("ProduceStateDoesNotAssignValue")
@Composable
fun rememberWallpaperImage(path: String?, maxDimension: Int = 1440): State<ImageBitmap?> {
    val key = path?.let { "$it@$maxDimension" }
    return produceState(initialValue = key?.let(WallpaperImageCache::get), key) {
        if (path == null || key == null) {
            value = null
            return@produceState
        }
        value = WallpaperImageCache.get(key) ?: withContext(Dispatchers.IO) {
            WallpaperStore.loadForDisplay(path, maxDimension)?.asImageBitmap()
        }?.also { WallpaperImageCache.put(key, it) }
    }
}
