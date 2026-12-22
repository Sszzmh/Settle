package com.settle.focus.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

/**
 * 零外部依赖的本地壁纸与预览异步解码器（彻底替代 Coil + OkHttp3）：
 * - 按请求宽高执行硬件采样缩放（ImageDecoder / BitmapFactory.inSampleSize），
 *   设置页缩略图与专注全屏背景互不浪费显存；
 * - 自定义相册壁纸在落盘时自动压缩至适配屏幕尺寸的 WebP（从十几 MB 降至 ~150KB）并纠正 EXIF 旋转。
 */
class BackdropImageLoader(private val context: Context) {

    companion object {
        private const val CACHE_MAX_BYTES = 12 * 1024 * 1024 // 12 MB
        private const val MAX_CUSTOM_WALLPAPER_DIM = 1600
    }

    private val memoryCache = object : LruCache<String, ImageBitmap>(CACHE_MAX_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            return value.width * value.height * 4
        }
    }

    fun getCachedResource(@DrawableRes resId: Int, reqWidth: Int, reqHeight: Int): ImageBitmap? {
        return memoryCache.get(resCacheKey(resId, reqWidth, reqHeight))
    }

    fun getCachedFile(path: String, reqWidth: Int, reqHeight: Int): ImageBitmap? {
        return memoryCache.get(fileCacheKey(path, reqWidth, reqHeight))
    }

    suspend fun loadResource(
        @DrawableRes resId: Int,
        reqWidth: Int,
        reqHeight: Int
    ): ImageBitmap? {
        val key = resCacheKey(resId, reqWidth, reqHeight)
        memoryCache.get(key)?.let { return it }

        return withContext(Dispatchers.IO) {
            memoryCache.get(key)?.let { return@withContext it }
            val decoded = runCatching {
                decodeSampledResource(resId, reqWidth, reqHeight)?.asImageBitmap()
            }.getOrNull()
            if (decoded != null) {
                memoryCache.put(key, decoded)
            }
            decoded
        }
    }

    suspend fun loadFile(
        path: String,
        reqWidth: Int,
        reqHeight: Int
    ): ImageBitmap? {
        val key = fileCacheKey(path, reqWidth, reqHeight)
        memoryCache.get(key)?.let { return it }

        return withContext(Dispatchers.IO) {
            memoryCache.get(key)?.let { return@withContext it }
            val file = File(path)
            if (!file.exists()) return@withContext null
            val decoded = runCatching {
                decodeSampledFile(file, reqWidth, reqHeight)?.asImageBitmap()
            }.getOrNull()
            if (decoded != null) {
                memoryCache.put(key, decoded)
            }
            decoded
        }
    }

    /**
     * 将相册选中的任意高像素原图压缩缩放并转为 WebP 存入私有目录，
     * 避免原图直拷引发 OOM、解码卡顿与 EXIF 方向错乱。
     */
    suspend fun saveCompressedCustomBackdrop(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = decodeScaledBitmapFromUri(uri, MAX_CUSTOM_WALLPAPER_DIM) ?: return@runCatching null

            // 清理历史自定义壁纸
            context.filesDir.listFiles()?.forEach { file ->
                if (file.name.startsWith("custom_backdrop_")) {
                    file.delete()
                }
            }

            val outFile = File(context.filesDir, "custom_backdrop_${System.currentTimeMillis()}.webp")
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(format, 84, fos)
            }
            bitmap.recycle()
            memoryCache.evictAll()
            outFile.absolutePath
        }.getOrNull()
    }

    suspend fun clearCustomBackdrops() = withContext(Dispatchers.IO) {
        context.filesDir.listFiles()?.forEach { file ->
            if (file.name.startsWith("custom_backdrop_")) {
                file.delete()
            }
        }
        memoryCache.evictAll()
    }

    private fun decodeSampledResource(
        @DrawableRes resId: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.resources, resId)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val (targetW, targetH) = computeTargetSize(info.size.width, info.size.height, reqWidth, reqHeight)
                decoder.setTargetSize(targetW, targetH)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(context.resources, resId, bounds)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeResource(context.resources, resId, opts)
    }

    private fun decodeSampledFile(file: File, reqWidth: Int, reqHeight: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(file)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val (targetW, targetH) = computeTargetSize(info.size.width, info.size.height, reqWidth, reqHeight)
                decoder.setTargetSize(targetW, targetH)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }

    private fun decodeScaledBitmapFromUri(uri: Uri, maxDim: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val srcW = info.size.width.coerceAtLeast(1)
                val srcH = info.size.height.coerceAtLeast(1)
                val scale = min(1f, maxDim.toFloat() / max(srcW, srcH).toFloat())
                decoder.setTargetSize(
                    (srcW * scale).toInt().coerceAtLeast(1),
                    (srcH * scale).toInt().coerceAtLeast(1)
                )
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim, maxDim)
        }
        return context.contentResolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, opts)
        }
    }

    private fun computeTargetSize(srcW: Int, srcH: Int, reqW: Int, reqH: Int): Pair<Int, Int> {
        if (srcW <= 0 || srcH <= 0) return reqW.coerceAtLeast(1) to reqH.coerceAtLeast(1)
        val scale = min(1f, max(reqW.toFloat() / srcW, reqH.toFloat() / srcH))
        return (srcW * scale).toInt().coerceAtLeast(1) to (srcH * scale).toInt().coerceAtLeast(1)
    }

    private fun calculateInSampleSize(srcW: Int, srcH: Int, reqW: Int, reqH: Int): Int {
        var inSampleSize = 1
        if (srcH > reqH || srcW > reqW) {
            var halfH = srcH / 2
            var halfW = srcW / 2
            while ((halfH / inSampleSize) >= reqH && (halfW / inSampleSize) >= reqW) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun resCacheKey(resId: Int, w: Int, h: Int) = "res:$resId:${w}x$h"
    private fun fileCacheKey(path: String, w: Int, h: Int) = "file:$path:${w}x$h"
}
