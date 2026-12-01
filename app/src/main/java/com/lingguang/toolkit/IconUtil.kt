package com.lingguang.toolkit

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File

/** Launcher icon generation from a bundle cover image (Android Bitmap). */
object IconUtil {

    const val ICON_SIZE = 512

    /** Center-crop a decoded Bitmap to a square, scale to 512x512, encode as PNG. */
    fun makeLauncherIconPng(src: Bitmap, size: Int = ICON_SIZE): ByteArray {
        val side = minOf(src.width, src.height)
        val x = (src.width - side) / 2
        val y = (src.height - side) / 2
        val square = Bitmap.createBitmap(src, x, y, side, side)
        try {
            val scaled = Bitmap.createScaledBitmap(square, size, size, true)
            try {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
                return out.toByteArray()
            } finally {
                if (scaled !== square) scaled.recycle()
            }
        } finally {
            if (square !== src) square.recycle()
        }
    }

    /** Center-crop the cover to a square, scale to 512x512, encode as PNG. */
    fun makeLauncherIconPng(coverFile: File, size: Int = ICON_SIZE): ByteArray {
        val src = BitmapFactory.decodeFile(coverFile.absolutePath)
            ?: throw IllegalArgumentException("cannot decode cover image: ${coverFile.name}")
        try {
            return makeLauncherIconPng(src, size)
        } finally {
            src.recycle()
        }
    }
}
