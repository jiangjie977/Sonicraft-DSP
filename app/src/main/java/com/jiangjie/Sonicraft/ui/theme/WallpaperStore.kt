/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.File
import kotlin.math.max

/**
 * 自定义壁纸的私有存储与裁剪渲染。
 *
 * 存储：`filesDir/appearance/wallpaper.jpg`（单文件覆盖，不出私有目录，不备份）。
 * 读取：ImageDecoder（minSdk 29 原生支持），自动按 EXIF 处理方向；长边采样到 ≤1600px
 * （裁剪预览足够清晰且避免 48MP 原图 OOM）。
 * 裁剪：以预览框（9:16 固定比例）的 userScale/offset 通过同构矩阵渲染到 1080×1920 JPEG。
 * 天花板：输出固定 1080×1920 9:16，超宽/超窄屏由背景层 ContentScale.Crop 二次居中裁切；
 * 若将来需要屏幕原生比例，需把预览框比例改为传入值并同步输出尺寸（不建议硬编码更多尺寸）。
 */
object WallpaperStore {
    private const val DIR_NAME = "appearance"
    private const val FILE_NAME = "wallpaper.jpg"
    private const val OUTPUT_W = 1080
    private const val OUTPUT_H = 1920
    private const val CROP_MAX_SIDE = 1600

    fun file(context: Context): File = File(File(context.filesDir, DIR_NAME), FILE_NAME)

    fun exists(context: Context): Boolean = file(context).isFile

    /** 从系统选图 Uri 解码成可裁剪的软件 Bitmap（不持有 Uri 权限；调用方读完即可） */
    fun decodeForCrop(context: Context, uri: Uri): Bitmap? = runCatching {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val longSide = max(info.size.width, info.size.height).coerceAtLeast(1)
            val sample = (longSide / CROP_MAX_SIDE).coerceAtLeast(1)
            decoder.setTargetSampleSize(sample)
            // 软件位图：可被 Canvas 绘制、getPixel 采样；硬件位图在某些 ROM 上 drawBitmap 受限
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }.getOrNull()

    /**
     * 按裁剪参数渲染输出并覆盖保存，返回私有文件绝对路径；失败返回 null。
     *
     * 预览几何：预览框 Pw×Ph，图片以 cover 方式铺满（baseScale=max(Pw/bw, Ph/bh)），
     * 再绕中心缩放 userScale、平移 offset（px）。输出按 k=Pw/1080 等比映射。
     */
    fun renderCropAndSave(
        context: Context,
        bitmap: Bitmap,
        previewW: Float,
        previewH: Float,
        userScale: Float,
        offsetX: Float,
        offsetY: Float,
    ): String? = runCatching {
        if (previewW <= 0f || previewH <= 0f || bitmap.width <= 0 || bitmap.height <= 0) {
            return null
        }
        val out = Bitmap.createBitmap(OUTPUT_W, OUTPUT_H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(android.graphics.Color.BLACK)
        val k = OUTPUT_W / previewW
        val baseScale = max(previewW / bitmap.width, previewH / bitmap.height)
        canvas.save()
        canvas.scale(k, k)
        canvas.translate(previewW / 2f + offsetX, previewH / 2f + offsetY)
        canvas.scale(baseScale * userScale, baseScale * userScale)
        canvas.translate(-bitmap.width / 2f, -bitmap.height / 2f)
        canvas.drawBitmap(bitmap, 0f, 0f, null)
        canvas.restore()
        val f = file(context)
        f.parentFile?.mkdirs()
        val ok = java.io.FileOutputStream(f).use { os ->
            out.compress(Bitmap.CompressFormat.JPEG, 88, os)
        }
        val lum = bitmapLuminance(out)
        out.recycle()
        if (ok && f.isFile && f.length() > 0) {
            // 记录裁剪后照片亮度（供 Theme 自动调卡片透明度 + 背景遮罩下限）
            AppearanceManager.setPhotoLuma(lum)
            f.absolutePath
        } else {
            null
        }
    }.getOrNull()

    /** 采样文件平均亮度（0..1，sRGB 加权 + 感知抬升），采样解码避免分配大图 */
    fun sampleLuminance(path: String): Float? = runCatching {
        val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
        val bmp = BitmapFactory.decodeFile(path, opts) ?: return@runCatching null
        val lum = bitmapLuminance(bmp)
        bmp.recycle()
        lum
    }.getOrNull()

    private fun bitmapLuminance(bmp: Bitmap): Float {
        var sum = 0.0
        var n = 0
        val stepX = (bmp.width / 32).coerceAtLeast(1)
        val stepY = (bmp.height / 32).coerceAtLeast(1)
        var y = 0
        while (y < bmp.height) {
            var x = 0
            while (x < bmp.width) {
                val c = bmp.getPixel(x, y)
                val r = ((c shr 16) and 0xFF) / 255f
                val g = ((c shr 8) and 0xFF) / 255f
                val b = (c and 0xFF) / 255f
                sum += (0.2126f * r + 0.7152f * g + 0.0722f * b)
                n++
                x += stepX
            }
            y += stepY
        }
        val avg = if (n == 0) 0.5f else (sum / n).toFloat()
        return kotlin.math.sqrt(avg.coerceIn(0f, 1f))
    }

    fun delete(context: Context) {
        runCatching { file(context).delete() }
    }

    @Suppress("unused")
    fun decodeSaved(context: Context): Bitmap? = runCatching {
        val f = file(context)
        if (!f.isFile) null else BitmapFactory.decodeFile(f.absolutePath)
    }.getOrNull()
}
