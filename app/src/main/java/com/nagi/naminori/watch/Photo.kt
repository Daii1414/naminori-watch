package com.nagi.naminori.watch

import android.content.Context
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Photos of the cards: Anki cards carry `rich.image`, served from `/api/media/<file>`
 * (no token needed). A photo is downloaded once into the app cache, decoded with
 * downscaling and kept in a tiny memory cache (the watch has little RAM).
 * Callbacks come on the main thread; the caller gets null when there is no photo.
 */
class CardPhotos(context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dir = MediaFiles.imagesDir(context)
    private val cache = HashMap<String, ImageBitmap?>() // main thread only
    private var generation = 0

    fun load(path: String, onLoaded: (ImageBitmap?) -> Unit) {
        val my = ++generation
        if (cache.containsKey(path)) {
            onLoaded(cache[path])
            return
        }
        scope.launch {
            val bmp = decode(fetch(path))
            main.post {
                if (my != generation) return@post
                cache[path] = bmp
                if (cache.size > 3) {
                    val old = cache.keys.firstOrNull { it != path }
                    if (old != null) cache.remove(old)
                }
                onLoaded(bmp)
            }
        }
    }

    /** Drop pending work (the screen is gone); decoded bitmaps are released with the cache. */
    fun release() {
        generation++
        cache.clear()
        scope.cancel()
    }

    private fun fetch(path: String): File? {
        val name = MediaFiles.imageName(path)
        val file = File(dir, name)
        if (file.exists() && file.length() > 0) return file
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(NaminoriApi.BASE + path).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 10000
            conn.readTimeout = 20000
            conn.setRequestProperty("User-Agent", NaminoriApi.UA)
            conn.setRequestProperty("Accept", "image/*")
            if (conn.responseCode != 200) return null
            val type = conn.contentType.orEmpty().lowercase()
            if (!type.startsWith("image/")) return null
            val tmp = File(dir, file.name + ".part")
            conn.inputStream.use { input -> tmp.outputStream().use { out -> input.copyTo(out) } }
            if (tmp.length() <= 0L) {
                tmp.delete()
                return null
            }
            if (!tmp.renameTo(file)) {
                tmp.delete()
                return null
            }
            file
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun decode(file: File?): ImageBitmap? {
        if (file == null || !file.exists()) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sample = 1
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxSide / sample > 900) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
        } catch (e: Exception) {
            null
        } catch (o: OutOfMemoryError) {
            null
        }
    }

    private companion object {
        fun sha1(s: String): String =
            MessageDigest.getInstance("SHA-1").digest(s.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
    }
}
