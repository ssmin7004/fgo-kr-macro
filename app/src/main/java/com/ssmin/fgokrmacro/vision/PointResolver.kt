package com.ssmin.fgokrmacro.vision

import android.graphics.PointF
import com.ssmin.fgokrmacro.SettingsStore
import com.ssmin.fgokrmacro.macro.FgoCoords

/**
 * 좌표 ID 를 실제 화면 픽셀로 바꿉니다.
 *
 * 1) 사용자가 '좌표 맞추기'로 저장한 값이 있으면 그 비율(0~1)을 그대로 씁니다.
 * 2) 없으면 16:9 기준 기본값을 [Viewport] 로 변환해 씁니다.
 */
class PointResolver(private val settings: SettingsStore) {

    fun point(id: String, width: Int, height: Int): PointF {
        if (width <= 0 || height <= 0) return PointF(0f, 0f)
        val saved = settings.coordinate(id)
        if (saved != null) {
            return PointF(saved.x * width, saved.y * height)
        }
        val viewport = Viewport.fit(width, height)
        val base = FgoCoords.DEFAULTS[id]
            ?: PointF(FgoCoords.BASE_WIDTH / 2f, FgoCoords.BASE_HEIGHT / 2f)
        return PointF(viewport.mapX(base.x), viewport.mapY(base.y))
    }

    fun isCalibrated(id: String): Boolean = settings.coordinate(id) != null

    fun calibratedCount(): Int = settings.calibratedCount()
}
