package com.lingguang.toolkit

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.FileProvider
import com.lingguang.toolkit.core.library.AppCardModel
import java.io.File
import java.io.FileOutputStream

/**
 * Shareable app card (v1.4.0): cover + app name + version + size +
 * package name composed into one PNG and shared via the system share
 * sheet. The card is built from a View measured and laid out
 * off-screen (never attached to a window), then drawn to a Bitmap —
 * so it works from PreviewActivity without a visible card view.
 *
 * v1.5.0: three styles (core AppCardModel — dark / light / minimal),
 * same composed view, distinct background/text treatment. The style
 * is picked in the PreviewActivity share flow and remembered.
 */
object AppCard {

    const val CARD_WIDTH = 1080

    /** Compose the card Bitmap. [cover] may be null (no cover image). */
    fun buildCard(
        context: Context,
        cover: Bitmap?,
        appName: String,
        version: String,
        sizeText: String,
        packageName: String,
        style: AppCardModel.Style = AppCardModel.Style.DARK,
    ): Bitmap {
        val model = AppCardModel.build(appName, version, sizeText, packageName, style, cover != null)
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(model.backgroundColor))
            setPadding(72, 72, 72, 72)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        if (cover != null) {
            val iv = ImageView(context).apply {
                setImageBitmap(cover)
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = LinearLayout.LayoutParams(640, 640)
            }
            col.addView(iv)
        }
        fun text(s: String, size: Float, color: Int, bold: Boolean = false) =
            TextView(context).apply {
                text = s
                textSize = size
                setTextColor(color)
                gravity = Gravity.CENTER
                if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(0, 16, 0, 0)
            }
        col.addView(text(model.appName, 44f, Color.parseColor(model.titleColor), bold = true))
        col.addView(text(model.versionLine, 30f, Color.parseColor(model.subtitleColor)))
        col.addView(text(model.packageName, 26f, Color.parseColor(model.packageColor)))
        if (model.showFooter) {
            col.addView(text("灵光打包", 26f, Color.parseColor(model.accentColor)))
        }
        val widthSpec = View.MeasureSpec.makeMeasureSpec(CARD_WIDTH, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        col.measure(widthSpec, heightSpec)
        col.layout(0, 0, col.measuredWidth, col.measuredHeight)
        val bitmap = Bitmap.createBitmap(col.measuredWidth, col.measuredHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        col.draw(canvas)
        return bitmap
    }

    /** Decode a bundle cover file (null when there is none). */
    fun loadCover(bundleDir: File): Bitmap? {
        val coverFile = com.lingguang.toolkit.core.apk.ApkPackager.findCover(bundleDir) ?: return null
        return runCatching { BitmapFactory.decodeFile(coverFile.absolutePath) }.getOrNull()
    }

    /** Write the card PNG to cache and share it via the share sheet. */
    fun shareCard(context: Context, bitmap: Bitmap, appName: String) {
        val file = File(context.cacheDir, "app-card-${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, appName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "分享应用卡片"))
    }
}
