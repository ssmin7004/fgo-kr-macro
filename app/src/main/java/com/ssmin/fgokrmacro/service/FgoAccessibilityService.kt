package com.ssmin.fgokrmacro.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.ssmin.fgokrmacro.MacroController
import com.ssmin.fgokrmacro.ui.OverlayController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.random.Random

/**
 * 매크로의 손가락 역할. dispatchGesture 로 탭/스와이프를 보내고,
 * 화면 위에 작은 시작/중지 패널을 띄웁니다.
 */
class FgoAccessibilityService : AccessibilityService(), GestureController {

    private var overlay: OverlayController? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        try {
            overlay = OverlayController(this).also { it.show() }
        } catch (e: Exception) {
            Log.w(TAG, "오버레이를 띄우지 못했습니다", e)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 화면 이벤트는 사용하지 않습니다.
    }

    override fun onInterrupt() {
        // 사용하지 않습니다.
    }

    override fun onDestroy() {
        MacroController.stop()
        overlay?.hide()
        overlay = null
        instance = null
        super.onDestroy()
    }

    override suspend fun tap(x: Float, y: Float) {
        val jitterX = x + (Random.nextFloat() * 6f - 3f)
        val jitterY = y + (Random.nextFloat() * 6f - 3f)
        val path = Path().apply {
            moveTo(jitterX.coerceIn(1f, 20000f), jitterY.coerceIn(1f, 20000f))
        }
        val duration = 40L + Random.nextLong(0L, 50L)
        dispatchGesturePath(path, duration)
    }

    override suspend fun swipe(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long
    ) {
        val path = Path().apply {
            moveTo(startX.coerceIn(1f, 20000f), startY.coerceIn(1f, 20000f))
            lineTo(endX.coerceIn(1f, 20000f), endY.coerceIn(1f, 20000f))
        }
        dispatchGesturePath(path, durationMs.coerceAtLeast(100L))
    }

    private suspend fun dispatchGesturePath(path: Path, durationMs: Long) {
        val description = try {
            val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
            GestureDescription.Builder().addStroke(stroke).build()
        } catch (e: Exception) {
            Log.w(TAG, "제스처를 만들지 못했습니다", e)
            return
        }
        withContext(Dispatchers.Main.immediate) {
            suspendCancellableCoroutine { continuation ->
                val started = dispatchGesture(
                    description,
                    object : GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            if (continuation.isActive) continuation.resume(true)
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            if (continuation.isActive) continuation.resume(false)
                        }
                    },
                    null
                )
                if (!started && continuation.isActive) {
                    continuation.resume(false)
                }
            }
        }
    }

    companion object {
        private const val TAG = "FgoA11y"

        @Volatile
        var instance: FgoAccessibilityService? = null
            private set

        val isConnected: Boolean
            get() = instance != null
    }
}
