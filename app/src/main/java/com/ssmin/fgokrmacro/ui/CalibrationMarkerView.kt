package com.ssmin.fgokrmacro.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/**
 * 좌표 맞추기 화면에서 이미지 위에 이미 지정한 지점들을 표시합니다.
 * 좌표는 이미지 기준 0~1 비율입니다.
 */
class CalibrationMarkerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var imageRect: RectF = RectF()
    var points: List<PointF> = emptyList()
    var highlight: PointF? = null

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF00E5FF.toInt()
        style = Paint.Style.FILL
    }

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFC400.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (imageRect.width() <= 0f || imageRect.height() <= 0f) return

        for (point in points) {
            val x = imageRect.left + point.x * imageRect.width()
            val y = imageRect.top + point.y * imageRect.height()
            canvas.drawCircle(x, y, 9f, dotPaint)
        }

        val current = highlight
        if (current != null) {
            val x = imageRect.left + current.x * imageRect.width()
            val y = imageRect.top + current.y * imageRect.height()
            canvas.drawCircle(x, y, 24f, ringPaint)
        }
    }
}
