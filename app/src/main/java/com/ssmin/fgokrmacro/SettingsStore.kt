package com.ssmin.fgokrmacro

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PointF
import com.ssmin.fgokrmacro.macro.FgoCoords
import java.io.File
import java.io.FileOutputStream

/**
 * 앱 설정과 사용자가 맞춘 좌표를 SharedPreferences 에 보관합니다.
 */
class SettingsStore(context: Context) {

    private val appContext: Context = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // --- 파티 / 전투 설정 -------------------------------------------------

    /** 시엘(공격 담당)의 전열 슬롯. 오더 체인지 이후 기준입니다. */
    var cielSlot: Int
        get() = prefs.getInt(KEY_CIEL_SLOT, 1).coerceIn(1, 3)
        set(value) {
            prefs.edit().putInt(KEY_CIEL_SLOT, value.coerceIn(1, 3)).apply()
        }

    /** 서포트 빛코얀의 전열 슬롯. 오더 체인지 이후 기준입니다. */
    var supportSlot: Int
        get() = prefs.getInt(KEY_SUPPORT_SLOT, 2).coerceIn(1, 3)
        set(value) {
            prefs.edit().putInt(KEY_SUPPORT_SLOT, value.coerceIn(1, 3)).apply()
        }

    /** 1턴에는 쓰지 않고 2웨이브까지 남겨 둘 스킬 1의 주인(전열 슬롯). */
    var reservedSkill1Slot: Int
        get() = prefs.getInt(KEY_RESERVED_SLOT, 2).coerceIn(1, 3)
        set(value) {
            prefs.edit().putInt(KEY_RESERVED_SLOT, value.coerceIn(1, 3)).apply()
        }

    /** 전열의 다른 아군 스킬도 시엘에게 사용할지 여부. */
    var useAllySkills: Boolean
        get() = prefs.getBoolean(KEY_USE_ALLY_SKILLS, true)
        set(value) {
            prefs.edit().putBoolean(KEY_USE_ALLY_SKILLS, value).apply()
        }

    /** 전투 시작 시 오더 체인지 사용 여부. */
    var useOrderChange: Boolean
        get() = prefs.getBoolean(KEY_USE_ORDER_CHANGE, true)
        set(value) {
            prefs.edit().putBoolean(KEY_USE_ORDER_CHANGE, value).apply()
        }

    /** 오더 체인지로 쓸 마스터 스킬 번호(1~3). */
    var orderChangeMasterSkill: Int
        get() = prefs.getInt(KEY_ORDER_MASTER, 3).coerceIn(1, 3)
        set(value) {
            prefs.edit().putInt(KEY_ORDER_MASTER, value.coerceIn(1, 3)).apply()
        }

    /** 오더 체인지로 내보낼 전열 슬롯(1~3). */
    var orderChangeFromSlot: Int
        get() = prefs.getInt(KEY_ORDER_FROM, 2).coerceIn(1, 3)
        set(value) {
            prefs.edit().putInt(KEY_ORDER_FROM, value.coerceIn(1, 3)).apply()
        }

    /** 오더 체인지로 들여올 후열 슬롯(4~6). */
    var orderChangeToSlot: Int
        get() = prefs.getInt(KEY_ORDER_TO, 4).coerceIn(4, 6)
        set(value) {
            prefs.edit().putInt(KEY_ORDER_TO, value.coerceIn(4, 6)).apply()
        }

    /** HP 회복용 마스터 스킬 번호(1~3). */
    var masterHpSkillIndex: Int
        get() = prefs.getInt(KEY_MASTER_HP, 1).coerceIn(1, 3)
        set(value) {
            prefs.edit().putInt(KEY_MASTER_HP, value.coerceIn(1, 3)).apply()
        }

    /** 영주(커맨드 스펠) 체력 회복을 마스터 스킬보다 먼저 시도할지 여부. */
    var useCommandSealFirst: Boolean
        get() = prefs.getBoolean(KEY_COMMAND_SEAL_FIRST, true)
        set(value) {
            prefs.edit().putBoolean(KEY_COMMAND_SEAL_FIRST, value).apply()
        }

    /** 반복할 회차 수. 0 이면 무한 반복. */
    var loopCount: Int
        get() = prefs.getInt(KEY_LOOP_COUNT, 10).coerceIn(0, 9999)
        set(value) {
            prefs.edit().putInt(KEY_LOOP_COUNT, value.coerceIn(0, 9999)).apply()
        }

    /** 스톰팟/AP 가 없을 때 멈출지 여부. */
    var stopWhenNoAp: Boolean
        get() = prefs.getBoolean(KEY_STOP_ON_EMPTY, true)
        set(value) {
            prefs.edit().putBoolean(KEY_STOP_ON_EMPTY, value).apply()
        }

    /** 서포트를 찾지 못했을 때 목록을 갱신할 최대 횟수. */
    var supportRefreshAttempts: Int
        get() = prefs.getInt(KEY_SUPPORT_REFRESH, 3).coerceIn(1, 8)
        set(value) {
            prefs.edit().putInt(KEY_SUPPORT_REFRESH, value.coerceIn(1, 8)).apply()
        }

    // --- 좌표 ------------------------------------------------------------

    fun coordinate(id: String): PointF? {
        val raw = prefs.getString(KEY_COORD_PREFIX + id, null) ?: return null
        val parts = raw.split('|')
        if (parts.size != 2) return null
        val x = parts[0].toFloatOrNull() ?: return null
        val y = parts[1].toFloatOrNull() ?: return null
        if (x < 0f || x > 1f || y < 0f || y > 1f) return null
        return PointF(x, y)
    }

    fun saveCoordinate(id: String, x: Float, y: Float) {
        val safeX = x.coerceIn(0f, 1f)
        val safeY = y.coerceIn(0f, 1f)
        prefs.edit().putString(KEY_COORD_PREFIX + id, "$safeX|$safeY").apply()
    }

    fun calibratedCount(): Int = FgoCoords.POINTS.count { coordinate(it.id) != null }

    fun clearCoordinates() {
        val editor = prefs.edit()
        for (spec in FgoCoords.POINTS) {
            editor.remove(KEY_COORD_PREFIX + spec.id)
        }
        editor.apply()
    }

    fun isFullyCalibrated(): Boolean = calibratedCount() >= FgoCoords.POINTS.size

    // --- 서포트 템플릿 ---------------------------------------------------

    val supportTemplateFile: File
        get() = File(appContext.filesDir, "support_template.png")

    fun hasSupportTemplate(): Boolean = supportTemplateFile.isFile

    fun saveSupportTemplate(bitmap: Bitmap): Boolean {
        return try {
            FileOutputStream(supportTemplateFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.flush()
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    fun loadSupportTemplate(): Bitmap? {
        if (!hasSupportTemplate()) return null
        return try {
            BitmapFactory.decodeFile(supportTemplateFile.absolutePath)
        } catch (e: Exception) {
            null
        }
    }

    fun deleteSupportTemplate() {
        try {
            supportTemplateFile.delete()
        } catch (e: Exception) {
            // 무시
        }
    }

    private companion object {
        const val PREFS_NAME = "fgo_macro_settings"

        const val KEY_CIEL_SLOT = "ciel_slot"
        const val KEY_SUPPORT_SLOT = "support_slot"
        const val KEY_RESERVED_SLOT = "reserved_slot"
        const val KEY_USE_ALLY_SKILLS = "use_ally_skills"
        const val KEY_USE_ORDER_CHANGE = "use_order_change"
        const val KEY_ORDER_MASTER = "order_master_skill"
        const val KEY_ORDER_FROM = "order_from_slot"
        const val KEY_ORDER_TO = "order_to_slot"
        const val KEY_MASTER_HP = "master_hp_skill"
        const val KEY_COMMAND_SEAL_FIRST = "command_seal_first"
        const val KEY_LOOP_COUNT = "loop_count"
        const val KEY_STOP_ON_EMPTY = "stop_on_empty"
        const val KEY_SUPPORT_REFRESH = "support_refresh_attempts"
        const val KEY_COORD_PREFIX = "coord_"
    }
}
