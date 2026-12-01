package com.lingguang.toolkit

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.widget.ImageView
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Tiny cover-image loader for profile lists (v1.1.0).
 * No image-loading library in the app: OkHttp + BitmapFactory + an
 * 8 MB in-memory cache, 3 download threads. Failed loads keep the
 * placeholder (the app icon). The ImageView tag guards recycled rows.
 */
object CoverLoader {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val executor = Executors.newFixedThreadPool(3)
    private val cache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun load(url: String?, imageView: ImageView) {
        if (url.isNullOrBlank()) {
            imageView.setImageResource(R.drawable.app_icon)
            return
        }
        cache.get(url)?.let {
            imageView.setImageBitmap(it)
            return
        }
        imageView.setImageResource(R.drawable.app_icon)
        imageView.tag = url
        executor.execute {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@execute
                    val bytes = resp.body?.bytes() ?: return@execute
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        ?: return@execute
                    cache.put(url, bmp)
                    imageView.post {
                        if (imageView.tag == url) imageView.setImageBitmap(bmp)
                    }
                }
            } catch (_: Exception) {
                // Keep the placeholder.
            }
        }
    }
}
