/**
 * 图片工具模块
 *
 * 保存、缩放与降采样图片并转 base64。
 * 被聊天、手帐与相机模块共用，输出 data URL 供多模态请求。
 *
 * 作者：      @Wujee
 * 创建日期：  2026-11-15
 * 版本：      1.0.0
 *
 * 许可证：内部使用，未经许可不得传播。
 */

package com.lingxi.ai.media

import android.content.Context
import com.lingxi.ai.log.MlnLog
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

object MediaUtil {

    fun imageDir(context: Context): File =
        File(context.filesDir, "images").apply { mkdirs() }

    fun saveFromUri(context: Context, uri: Uri): File? = runCatching {
        val bmp = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it)
        } ?: return null
        saveBitmap(context, bmp)
    }.getOrElse { e ->
        MlnLog.w("图片", "从 URI 保存图片失败：${e.message}", e)
        null
    }

    fun saveBitmap(context: Context, bmp: Bitmap, maxSide: Int = 1280): File {
        val scaled = scaleDown(bmp, maxSide)
        val f = File(imageDir(context), "img_${System.currentTimeMillis()}.jpg")
        FileOutputStream(f).use { scaled.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        return f
    }

    fun scaleDown(bmp: Bitmap, maxSide: Int): Bitmap {
        val m = max(bmp.width, bmp.height)
        if (m <= maxSide) return bmp
        val r = maxSide.toFloat() / m
        return Bitmap.createScaledBitmap(
            bmp,
            (bmp.width * r).toInt().coerceAtLeast(1),
            (bmp.height * r).toInt().coerceAtLeast(1),
            true
        )
    }

    /** 按需降采样解码，避免大图 OOM。 */
    fun loadScaled(path: String, maxSide: Int = 720): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return runCatching { BitmapFactory.decodeFile(path, opts) }
            .getOrElse { e ->
                MlnLog.w("图片", "图片解码失败：${path.substringAfterLast('/')}：${e.message}", e)
                null
            }
    }

    fun toDataUrl(file: File): String {
        val bytes = file.readBytes()
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        return "data:image/jpeg;base64,$b64"
    }
}
