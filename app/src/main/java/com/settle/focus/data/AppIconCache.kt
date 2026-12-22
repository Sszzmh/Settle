package com.settle.focus.data

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import java.util.concurrent.ConcurrentHashMap

/**
 * 异步应用图标缓存管线：
 * - 固定 4MB 精确字节上限 LruCache，彻底杜绝全机 200+ Drawable 常驻内存；
 * - 同包并发去重（in-flight coalescing），全部光栅化在 Dispatchers.IO 完成，UI 主线程 0 阻塞；
 * - 统一渲染到目标像素尺寸（96x96），单图标仅 ~36KB。
 */
class AppIconCache(private val context: Context) {

    companion object {
        private const val CACHE_MAX_BYTES = 4 * 1024 * 1024 // 4 MB (~110 icons)
        private const val ICON_PX = 96
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val memoryCache = object : LruCache<String, ImageBitmap>(CACHE_MAX_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            return value.width * value.height * 4
        }
    }

    private val inFlight = ConcurrentHashMap<String, Deferred<ImageBitmap?>>()

    fun getCached(packageName: String): ImageBitmap? = memoryCache.get(packageName)

    suspend fun getOrLoad(packageName: String): ImageBitmap? {
        memoryCache.get(packageName)?.let { return it }

        val deferred = inFlight.computeIfAbsent(packageName) {
            scope.async {
                try {
                    decodeIcon(packageName)?.also { bmp ->
                        memoryCache.put(packageName, bmp)
                    }
                } finally {
                    inFlight.remove(packageName)
                }
            }
        }
        return deferred.await()
    }

    fun evictAll() {
        memoryCache.evictAll()
    }

    private fun decodeIcon(packageName: String): ImageBitmap? {
        return runCatching {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            drawable.toBitmap(
                width = ICON_PX,
                height = ICON_PX,
                config = Bitmap.Config.ARGB_8888
            ).asImageBitmap()
        }.getOrNull()
    }
}
