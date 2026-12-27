package org.crazyromteam.maetplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.io.File
import java.util.concurrent.FutureTask
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Decodes only requested tiles, with bounded memory and a cancellable queue. */
internal class SpiThumbnailLoader(private val decode: (File) -> Bitmap?) : AutoCloseable {
    private val main = Handler(Looper.getMainLooper())
    private val worker = ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
        LinkedBlockingQueue(32), { task -> Thread(task, "spi-thumbnails").apply { isDaemon = true } })
    private val cache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    private val failures = LruCache<String, Boolean>(64)
    @Volatile private var closed = false
    @Volatile var treatBlackAsTransparent = false

    class Request internal constructor(private val cancelWork: () -> Unit) {
        fun cancel() = cancelWork()
    }

    fun load(file: File, callback: (Bitmap?) -> Unit): Request {
        val hideBlack = treatBlackAsTransparent
        val key = "${file.absolutePath}:${file.length()}:${file.lastModified()}:$hideBlack"
        cache.get(key)?.let { callback(it); return Request {} }
        if (closed || failures.get(key) == true) return Request {}
        lateinit var task: FutureTask<Unit>
        task = FutureTask {
            if (!closed && !task.isCancelled) {
                val bitmap = cache.get(key) ?: try {
                    createThumbnail(file, hideBlack)
                } catch (_: Exception) {
                    null
                } catch (_: LinkageError) {
                    null
                } catch (_: OutOfMemoryError) {
                    cache.evictAll()
                    null
                }
                if (!closed) {
                    if (bitmap == null) failures.put(key, true) else cache.put(key, bitmap)
                    main.post { if (!closed && !task.isCancelled) callback(bitmap) }
                }
            }
        }
        try {
            worker.execute(task)
        } catch (_: RejectedExecutionException) {
            task.cancel(false)
        }
        return Request { task.cancel(false); worker.remove(task) }
    }

    private fun createThumbnail(file: File, hideBlack: Boolean): Bitmap? {
        val source = decode(file) ?: return null
        var image = source
        try {
            // Known sheets show their first tile without decoding every animation frame.
            val grid = SpiFrameSplitter.resolveKnownLpmGrid(file.name, source.width, source.height)
            val width = grid?.tileWidth ?: source.width
            val height = grid?.tileHeight ?: source.height
            if (hideBlack) {
                if (!source.isMutable || source.config != Bitmap.Config.ARGB_8888) {
                    image = requireNotNull(source.copy(Bitmap.Config.ARGB_8888, true))
                }
                image.setHasAlpha(true)
                // Key before scaling so black does not bleed into the thumbnail's edges.
                // This loader owns and recycles its input; preview/export bitmaps are separate.
                val row = IntArray(width)
                for (y in 0 until height) {
                    image.getPixels(row, 0, width, 0, y, width, 1)
                    var changed = false
                    for (x in row.indices) {
                        if (row[x] != 0 && (row[x] and 0x00ffffff) == 0) {
                            row[x] = 0
                            changed = true
                        }
                    }
                    if (changed) image.setPixels(row, 0, width, 0, y, width, 1)
                }
            }
            val scale = minOf(1f, 192f / maxOf(width, height))
            val thumbnail = Bitmap.createBitmap(maxOf(1, (width * scale).toInt()),
                maxOf(1, (height * scale).toInt()), Bitmap.Config.ARGB_8888)
            Canvas(thumbnail).drawBitmap(image, Rect(0, 0, width, height),
                Rect(0, 0, thumbnail.width, thumbnail.height), Paint(Paint.FILTER_BITMAP_FLAG))
            return thumbnail
        } finally {
            if (image !== source) image.recycle()
            source.recycle()
        }
    }

    override fun close() {
        closed = true
        worker.shutdownNow()
        main.removeCallbacksAndMessages(null)
        cache.evictAll()
        failures.evictAll()
    }
}
