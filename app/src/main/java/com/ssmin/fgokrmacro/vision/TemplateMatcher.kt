package com.ssmin.fgokrmacro.vision

import android.graphics.Bitmap
import kotlin.math.sqrt

/**
 * 서포트 목록에서 원하는 서포트(빛코얀 + 지정 CE)를 찾기 위한 아주 단순한 템플릿 매칭.
 *
 * 32x16 그레이스케일 서명으로 줄인 뒤 평균/표준편차를 정규화하고,
 * 정규화 상호상관(NCC)으로 비교합니다. (정규화 SSD/SAD 와 같은 계열의 지표)
 */
object TemplateMatcher {

    const val SIGNATURE_WIDTH = 32
    const val SIGNATURE_HEIGHT = 16

    /** 비트맵 전체를 32x16 그레이스케일 서명으로 변환합니다. */
    fun signature(bitmap: Bitmap): FloatArray {
        val small = Bitmap.createScaledBitmap(bitmap, SIGNATURE_WIDTH, SIGNATURE_HEIGHT, true)
        val pixels = IntArray(SIGNATURE_WIDTH * SIGNATURE_HEIGHT)
        small.getPixels(pixels, 0, SIGNATURE_WIDTH, 0, 0, SIGNATURE_WIDTH, SIGNATURE_HEIGHT)
        if (small !== bitmap) {
            small.recycle()
        }
        val values = FloatArray(pixels.size)
        var mean = 0f
        for (i in pixels.indices) {
            val pixel = pixels[i]
            val r = (pixel shr 16) and 0xFF
            val g = (pixel shr 8) and 0xFF
            val b = pixel and 0xFF
            val luma = 0.299f * r + 0.587f * g + 0.114f * b
            values[i] = luma
            mean += luma
        }
        mean /= values.size.toFloat()
        var variance = 0f
        for (i in values.indices) {
            val d = values[i] - mean
            variance += d * d
        }
        variance /= values.size.toFloat()
        val std = sqrt(variance)
        if (std < 0.5f) {
            // 거의 단색이면 매칭에 쓸 정보가 없습니다.
            return FloatArray(values.size)
        }
        for (i in values.indices) {
            values[i] = (values[i] - mean) / std
        }
        return values
    }

    /** [source] 의 한 영역을 잘라 서명을 만듭니다. 영역이 너무 작으면 null. */
    fun cropSignature(
        source: Bitmap,
        centerX: Float,
        centerY: Float,
        halfWidth: Float,
        halfHeight: Float
    ): FloatArray? {
        val left = (centerX - halfWidth).toInt().coerceAtLeast(0)
        val top = (centerY - halfHeight).toInt().coerceAtLeast(0)
        val right = (centerX + halfWidth).toInt().coerceAtMost(source.width)
        val bottom = (centerY + halfHeight).toInt().coerceAtMost(source.height)
        val width = right - left
        val height = bottom - top
        if (width < 8 || height < 4) return null
        val crop = Bitmap.createBitmap(source, left, top, width, height)
        return try {
            signature(crop)
        } finally {
            crop.recycle()
        }
    }

    /** 정규화 상호상관. -1~1, 1에 가까울수록 같은 그림입니다. */
    fun ncc(a: FloatArray, b: FloatArray?): Float {
        if (b == null || a.size != b.size || a.isEmpty()) return 0f
        var sum = 0f
        for (i in a.indices) {
            sum += a[i] * b[i]
        }
        return sum / a.size.toFloat()
    }

    /** 정규화 SAD(1에 가까울수록 같음). 진단용으로 남겨 둡니다. */
    fun sadSimilarity(a: FloatArray, b: FloatArray?): Float {
        if (b == null || a.size != b.size || a.isEmpty()) return 0f
        var sum = 0f
        for (i in a.indices) {
            sum += kotlin.math.abs(a[i] - b[i])
        }
        return 1f - (sum / (a.size.toFloat() * 4f)).coerceIn(0f, 1f)
    }
}
