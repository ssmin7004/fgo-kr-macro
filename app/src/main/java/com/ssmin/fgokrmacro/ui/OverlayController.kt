package com.ssmin.fgokrmacro.ui

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.ssmin.fgokrmacro.MacroController
import com.ssmin.fgokrmacro.service.FgoAccessibilityService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * 게임 화면 위에 떠 있는 작은 패널. 시작/중지 버튼과 현재 상태를 보여 줍니다.
 * 제목 부분을 끌어서 위치를 옮길 수 있습니다.
 */
class OverlayController(private val service: AccessibilityService) {

    private val windowManager =
        service.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var root: LinearLayout? = null
    private var statusView: TextView? = null
    private var toggleView: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    private var scope: CoroutineScope? = null

    fun show() {
        if (root != null) return

        val container = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(0xE6202124.toInt())
                setStroke(dp(1), 0x55FFFFFF.toInt())
            }
        }

        val title = TextView(service).apply {
            text = "페그오 매크로"
            setTextColor(Color.WHITE)
            textSize = 12f
            setPadding(0, 0, 0, dp(4))
        }

        val status = TextView(service).apply {
            text = MacroController.status.value
            setTextColor(0xFFB0BEC5.toInt())
            textSize = 11f
            maxWidth = dp(190)
            setPadding(0, 0, 0, dp(6))
        }

        val toggle = TextView(service).apply {
            text = if (MacroController.running.value) "중지" else "시작"
            setTextColor(Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(
                    if (MacroController.running.value) 0xFFC62828.toInt() else 0xFF2E7D32.toInt()
                )
            }
            setOnClickListener { onToggleClicked() }
        }

        container.addView(title)
        container.addView(status)
        container.addView(toggle)
        title.setOnTouchListener(DragListener())

        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(24)
            y = dp(160)
        }

        try {
            windowManager.addView(container, layoutParams)
        } catch (e: Exception) {
            return
        }

        root = container
        statusView = status
        toggleView = toggle
        params = layoutParams

        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scope = newScope
        newScope.launch {
            MacroController.status.collect { message ->
                statusView?.text = message
            }
        }
        newScope.launch {
            MacroController.running.collect { running ->
                updateToggle(running)
            }
        }
    }

    fun hide() {
        scope?.cancel()
        scope = null
        val view = root
        root = null
        if (view != null) {
            try {
                windowManager.removeView(view)
            } catch (e: Exception) {
                // 무시
            }
        }
        statusView = null
        toggleView = null
        params = null
    }

    private fun onToggleClicked() {
        if (MacroController.running.value) {
            MacroController.stop()
            return
        }
        val accessibility = FgoAccessibilityService.instance
        if (accessibility == null) {
            MacroController.postStatus("접근성 서비스가 꺼져 있습니다")
            return
        }
        val error = MacroController.start(service, accessibility)
        if (error != null) {
            MacroController.postStatus(error)
        }
    }

    private fun updateToggle(running: Boolean) {
        val toggle = toggleView ?: return
        toggle.text = if (running) "중지" else "시작"
        val background = toggle.background
        if (background is GradientDrawable) {
            background.setColor(
                if (running) 0xFFC62828.toInt() else 0xFF2E7D32.toInt()
            )
        }
    }

    private inner class DragListener : View.OnTouchListener {
        private var startX = 0
        private var startY = 0
        private var touchX = 0f
        private var touchY = 0f

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            val layoutParams = params ?: return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = layoutParams.x
                    startY = layoutParams.y
                    touchX = event.rawX
                    touchY = event.rawY
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    layoutParams.x = startX + (event.rawX - touchX).toInt()
                    layoutParams.y = startY + (event.rawY - touchY).toInt()
                    val view2 = root
                    if (view2 != null) {
                        try {
                            windowManager.updateViewLayout(view2, layoutParams)
                        } catch (e: Exception) {
                            // 무시
                        }
                    }
                    return true
                }
            }
            return false
        }
    }

    private fun dp(value: Int): Int {
        return (value * service.resources.displayMetrics.density).toInt()
    }
}
