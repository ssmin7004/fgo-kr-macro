package com.ssmin.fgokrmacro.vision

import com.ssmin.fgokrmacro.macro.FgoCoords

/**
 * 페그오는 16:9 화면을 기준으로 UI를 그립니다.
 * 20:9 같은 최신 기기에서는 위아래(또는 좌우)에 검은 여백이 생기므로,
 * 실제 캡처 해상도 안에서 16:9 영역이 어디에 놓였는지 계산합니다.
 */
data class Viewport(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
) {
    val scaleX: Float get() = if (FgoCoords.BASE_WIDTH <= 0f) 1f else width / FgoCoords.BASE_WIDTH
    val scaleY: Float get() = if (FgoCoords.BASE_HEIGHT <= 0f) 1f else height / FgoCoords.BASE_HEIGHT

    fun mapX(baseX: Float): Float = left + baseX * scaleX

    fun mapY(baseY: Float): Float = top + baseY * scaleY

    companion object {
        /** 캡처 크기 안에 16:9 영역을 가운데 정렬로 맞춘 결과를 돌려줍니다. */
        fun fit(bitmapWidth: Int, bitmapHeight: Int): Viewport {
            if (bitmapWidth <= 0 || bitmapHeight <= 0) {
                return Viewport(0f, 0f, 1f, 1f)
            }
            val targetRatio = FgoCoords.BASE_WIDTH / FgoCoords.BASE_HEIGHT
            val actualRatio = bitmapWidth.toFloat() / bitmapHeight.toFloat()
            return if (actualRatio > targetRatio) {
                // 화면이 16:9 보다 넓다 -> 좌우에 여백
                val contentWidth = bitmapHeight * targetRatio
                Viewport((bitmapWidth - contentWidth) / 2f, 0f, contentWidth, bitmapHeight.toFloat())
            } else {
                // 화면이 16:9 보다 길다 -> 위아래에 여백
                val contentHeight = bitmapWidth / targetRatio
                Viewport(0f, (bitmapHeight - contentHeight) / 2f, bitmapWidth.toFloat(), contentHeight)
            }
        }
    }
}
