package com.ssmin.fgokrmacro.service

/**
 * 접근성 서비스가 제공하는 제스처 기능을 매크로 쪽에서 쓰기 위한 인터페이스.
 */
interface GestureController {

    suspend fun tap(x: Float, y: Float)

    suspend fun swipe(startX: Float, startY: Float, endX: Float, endY: Float, durationMs: Long)
}
