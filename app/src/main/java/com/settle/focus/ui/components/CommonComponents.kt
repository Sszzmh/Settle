package com.settle.focus.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.settle.focus.SettleApplication
import com.settle.focus.ui.theme.SettleColors

/**
 * 异步图标组件（v2.0）：
 * - 命中 AppIconCache 内存缓存零开销直出；
 * - 未命中时在 Dispatchers.IO 异步光栅化，彻底消除主线程 drawable.toBitmap() 掉帧。
 */
@Composable
fun AppIconImage(
    packageName: String,
    contentDescription: String,
    size: Dp = 40.dp,
    cornerRadius: Dp = 10.dp,
    modifier: Modifier = Modifier
) {
    val palette = SettleColors.current
    val context = LocalContext.current
    val iconCache = remember(context) {
        (context.applicationContext as SettleApplication).appIconCache
    }

    val bitmap by produceState<ImageBitmap?>(
        initialValue = iconCache.getCached(packageName),
        key1 = packageName
    ) {
        if (value == null) {
            value = iconCache.getOrLoad(packageName)
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap!!,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius))
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius))
                .background(palette.surfaceMuted)
        ) {
            Icon(
                imageVector = SettleIcons.Apps,
                contentDescription = contentDescription,
                tint = palette.inkSecondary,
                modifier = Modifier.size(size * 0.55f)
            )
        }
    }
}

/**
 * 按需采样异步解码内置资源图（消除主线程 painterResource 大图解码与设置页多图并发卡顿）。
 */
@Composable
fun AsyncSampledResourceImage(
    @DrawableRes resId: Int,
    reqWidth: Int,
    reqHeight: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    placeholderColor: Color = Color(0xFF18191C),
    contentScale: ContentScale = ContentScale.Crop
) {
    val context = LocalContext.current
    val loader = remember(context) {
        (context.applicationContext as SettleApplication).backdropImageLoader
    }
    val bitmap by produceState<ImageBitmap?>(
        initialValue = loader.getCachedResource(resId, reqWidth, reqHeight),
        key1 = resId,
        key2 = reqWidth,
        key3 = reqHeight
    ) {
        if (value == null) {
            value = loader.loadResource(resId, reqWidth, reqHeight)
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap!!,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier
        )
    } else {
        Box(modifier = modifier.background(placeholderColor))
    }
}

/**
 * 按需采样异步解码本地文件路径图片（零主线程 File.exists / 零 Coil 依赖）。
 */
@Composable
fun AsyncSampledFileImage(
    path: String,
    reqWidth: Int,
    reqHeight: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit = {}
) {
    val context = LocalContext.current
    val loader = remember(context) {
        (context.applicationContext as SettleApplication).backdropImageLoader
    }
    val state by produceState<Pair<Boolean, ImageBitmap?>>(
        initialValue = loader.getCachedFile(path, reqWidth, reqHeight)?.let { true to it } ?: (false to null),
        key1 = path,
        key2 = reqWidth,
        key3 = reqHeight
    ) {
        if (!value.first) {
            val loaded = loader.loadFile(path, reqWidth, reqHeight)
            value = true to loaded
        }
    }

    val bmp = state.second
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else if (state.first) {
        fallback()
    } else {
        Box(modifier = modifier.background(Color(0xFF18191C)))
    }
}

fun formatDurationTimer(remainingMs: Long): String {
    val totalSeconds = ((remainingMs + 999L) / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format("%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}
