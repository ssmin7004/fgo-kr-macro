package com.ssmin.fgokrmacro.vision

import android.graphics.Bitmap

/**
 * 화면 한 영역의 평균 색. 카드 종류(버스터/아츠/퀵/보구) 판별에 사용합니다.
 */
data class Rgb(val r: Int, val g: Int, val b: Int) {

    val luma: Float
        get() = 0.299f * r + 0.587f * g + 0.114f * b

    val maxChannel: Int
        get() = maxOf(r, g, b)

    val minChannel: Int
        get() = minOf(r, g, b)

    val saturation: Float
        get() = if (maxChannel <= 0) 0f else (maxChannel - minChannel).toFloat() / maxChannel.toFloat()

    /** 빨강 우세도(버스터 판별). */
    fun redScore(): Int = r - maxOf(g, b)

    /** 초록 우세도(퀵 판별). */
    fun greenScore(): Int = g - maxOf(r, b)

    /** 파랑 우세도(아츠 판별). */
    fun blueScore(): Int = b - maxOf(r, g)

    companion object {

        /** [left]~[right], [top]~[bottom] 영역을 [step] 픽셀 간격으로 훑어 평균 색을 구합니다. */
        fun average(
            bitmap: Bitmap,
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            step: Int = 4
        ): Rgb {
            if (bitmap.isRecycled) return Rgb(0, 0, 0)
            val x0 = left.toInt().coerceIn(0, bitmap.width - 1)
            val y0 = top.toInt().coerceIn(0, bitmap.height - 1)
            val x1 = right.toInt().coerceIn(x0 + 1, bitmap.width)
            val y1 = bottom.toInt().coerceIn(y0 + 1, bitmap.height)
            val gap = step.coerceAtLeast(1)
            var sumR = 0L
            var sumG = 0L
            var sumB = 0L
            var count = 0
            var y = y0
            while (y < y1) {
                var x = x0
                while (x < x1) {
                    val pixel = bitmap.getPixel(x, y)
                    sumR += (pixel shr 16) and 0xFF
                    sumG += (pixel shr 8) and 0xFF
                    sumB += pixel and 0xFF
                    count++
                    x += gap
                }
                y += gap
            }
            if (count == 0) return Rgb(0, 0, 0)
            return Rgb((sumR / count).toInt(), (sumG / count).toInt(), (sumB / count).toInt())
        }
    }
}
