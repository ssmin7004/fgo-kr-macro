package com.ssmin.fgokrmacro.capture

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.DisplayMetrics
import android.util.Size
import android.view.WindowManager

/**
 * MediaProjection + ImageReader 로 현재 화면을 Bitmap 으로 떠 줍니다.
 *
 * 화면 회전(세로 ↔ 가로)으로 표시 크기가 달라지면 [refreshIfNeeded] 가
 * 가상 디스플레이와 ImageReader 를 같은 크기로 다시 맞춥니다.
 */
class ScreenCaptureManager(private val context: Context) {

    var captureWidth: Int = 0
        private set

    var captureHeight: Int = 0
        private set

    private var projection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var handlerThread: HandlerThread? = null
    private var handler: Handler? = null
    private var densityDpi: Int = DisplayMetrics.DENSITY_DEFAULT
    private val lock = Any()

    val isReady: Boolean
        get() = imageReader != null && virtualDisplay != null && projection != null

    @SuppressLint("WrongConstant")
    fun start(mediaProjection: MediaProjection): Boolean {
        stop()
        projection = mediaProjection
        val thread = HandlerThread("fgo-screen-capture")
        thread.start()
        handlerThread = thread
        val threadHandler = Handler(thread.looper)
        handler = threadHandler

        val callback = object : MediaProjection.Callback() {
            override fun onStop() {
                synchronized(lock) { releaseDisplay() }
            }
        }
        projectionCallback = callback
        // Android 14 부터는 createVirtualDisplay 전에 콜백 등록이 필수입니다.
        mediaProjection.registerCallback(callback, threadHandler)

        val size = currentScreenSize()
        captureWidth = size.width
        captureHeight = size.height
        densityDpi = currentDensity()

        val reader = ImageReader.newInstance(
            captureWidth,
            captureHeight,
            PixelFormat.RGBA_8888,
            3
        )
        imageReader = reader
        virtualDisplay = mediaProjection.createVirtualDisplay(
            "FgoKrMacroCapture",
            captureWidth,
            captureHeight,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            threadHandler
        )
        return virtualDisplay != null
    }

    /** 화면 크기가 바뀌었으면 캡처 크기를 다시 맞춥니다. */
    fun refreshIfNeeded(): Boolean {
        synchronized(lock) {
            if (!isReady) return false
            val size = currentScreenSize()
            if (size.width == captureWidth && size.height == captureHeight) return true
            val display = virtualDisplay ?: return false
            captureWidth = size.width
            captureHeight = size.height
            val newReader = ImageReader.newInstance(
                captureWidth,
                captureHeight,
                PixelFormat.RGBA_8888,
                3
            )
            val oldReader = imageReader
            imageReader = newReader
            try {
                oldReader?.close()
            } catch (e: Exception) {
                // 무시
            }
            return try {
                display.resize(captureWidth, captureHeight, densityDpi)
                display.surface = newReader.surface
                true
            } catch (e: Exception) {
                false
            }
        }
    }

    /** 현재 화면 한 장. 준비되지 않았거나 실패하면 null. */
    fun capture(retries: Int = 2): Bitmap? {
        val reader = imageReader ?: return null
        val attempts = retries.coerceAtLeast(1)
        for (attempt in 0 until attempts) {
            var image: Image? = null
            try {
                image = reader.acquireLatestImage()
            } catch (e: Exception) {
                image = null
            }
            if (image != null) {
                try {
                    return imageToBitmap(image)
                } catch (e: Exception) {
                    // 다음 시도
                } finally {
                    try {
                        image.close()
                    } catch (e: Exception) {
                        // 무시
                    }
                }
            }
            try {
                Thread.sleep(30)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                return null
            }
        }
        return null
    }

    fun stop() {
        synchronized(lock) {
            releaseDisplay()
            val projectionRef = projection
            val callbackRef = projectionCallback
            if (projectionRef != null && callbackRef != null) {
                try {
                    projectionRef.unregisterCallback(callbackRef)
                } catch (e: Exception) {
                    // 무시
                }
            }
            projectionCallback = null
            projection = null
        }
        try {
            handlerThread?.quitSafely()
        } catch (e: Exception) {
            // 무시
        }
        handlerThread = null
        handler = null
        captureWidth = 0
        captureHeight = 0
    }

    private fun releaseDisplay() {
        try {
            virtualDisplay?.release()
        } catch (e: Exception) {
            // 무시
        }
        virtualDisplay = null
        try {
            imageReader?.close()
        } catch (e: Exception) {
            // 무시
        }
        imageReader = null
    }

    private fun imageToBitmap(image: Image): Bitmap {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride.coerceAtLeast(1)
        val rowStride = plane.rowStride
        val paddedWidth = rowStride / pixelStride
        val width = image.width
        val height = image.height
        val padded = Bitmap.createBitmap(
            paddedWidth.coerceAtLeast(width),
            height,
            Bitmap.Config.ARGB_8888
        )
        buffer.rewind()
        padded.copyPixelsFromBuffer(buffer)
        if (padded.width == width) {
            return padded
        }
        val cropped = Bitmap.createBitmap(padded, 0, 0, width, height)
        padded.recycle()
        return cropped
    }

    private fun currentScreenSize(): Size {
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            Size(bounds.width(), bounds.height())
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            Size(metrics.widthPixels, metrics.heightPixels)
        }
    }

    private fun currentDensity(): Int {
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.resources.displayMetrics.densityDpi
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            metrics.densityDpi
        }
    }
}
