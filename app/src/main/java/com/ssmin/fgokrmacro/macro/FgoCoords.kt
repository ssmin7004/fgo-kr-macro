package com.ssmin.fgokrmacro.macro

import android.graphics.PointF

/**
 * 좌표 한 지점에 대한 설명. [default]는 1920x1080(16:9) 기준 대략값이며,
 * 실제 기기에서는 '좌표 맞추기'로 덮어쓰는 것을 권장합니다.
 */
data class PointSpec(
    val id: String,
    val label: String,
    val hint: String,
    val default: PointF
)

/**
 * 페그오 전투 화면 좌표 모음.
 *
 * - [BASE_WIDTH] x [BASE_HEIGHT] 는 페그오가 그려지는 16:9 논리 해상도입니다.
 * - 좌표는 모두 16:9 기준값이며, [com.ssmin.fgokrmacro.vision.Viewport] 가 실제 화면 비율에 맞춰 변환합니다.
 * - 사용자가 '좌표 맞추기'로 저장한 값이 있으면 그 값(화면 대비 0~1 비율)이 우선합니다.
 */
object FgoCoords {

    const val BASE_WIDTH = 1920f
    const val BASE_HEIGHT = 1080f

    const val BATTLE_ATTACK = "battle_attack"
    const val COMMAND_SEAL = "command_seal"
    const val COMMAND_SEAL_HEAL = "command_seal_heal"
    const val PARTY_START = "party_start"
    const val SUPPORT_REFRESH = "support_refresh"
    const val SUPPORT_SWIPE_FROM = "support_swipe_from"
    const val SUPPORT_SWIPE_TO = "support_swipe_to"
    const val SUPPORT_TEMPLATE = "support_template"
    const val RESULT_TAP = "result_tap"
    const val REPEAT_BUTTON = "repeat_button"

    /** 카드 슬롯은 0부터 셉니다(카드 인식 결과와 같은 기준). */
    fun cardId(index: Int): String = "card_${(index + 1).coerceIn(1, 5)}"

    /** 서번트 슬롯은 1부터 셉니다. 1~3은 전열, 4~6은 후열입니다. */
    fun portraitId(slot: Int): String = "portrait_${slot.coerceIn(1, 6)}"

    fun skillId(index: Int): String = "skill_${index.coerceIn(1, 3)}"

    fun masterSkillId(index: Int): String = "master_skill_${index.coerceIn(1, 3)}"

    fun supportRowId(index: Int): String = "support_row_${index.coerceIn(1, 3)}"

    private val CARD_X = floatArrayOf(372f, 666f, 960f, 1254f, 1548f)
    private val CARD_Y = 604f
    private val PORTRAIT_FRONT_Y = floatArrayOf(986f, 900f, 814f)
    private val PORTRAIT_BACK_X = floatArrayOf(170f, 240f, 310f)
    private val SKILL_POS = arrayOf(
        PointF(240f, 992f),
        PointF(368f, 962f),
        PointF(496f, 932f)
    )
    private val MASTER_POS = arrayOf(
        PointF(96f, 1030f),
        PointF(150f, 1044f),
        PointF(204f, 1058f)
    )

    val POINTS: List<PointSpec> = buildList {
        add(
            PointSpec(
                BATTLE_ATTACK,
                "공격 버튼",
                "전투 화면 오른쪽 아래의 빨간 '공격' 버튼 중앙",
                PointF(1720f, 940f)
            )
        )
        for (i in 0..4) {
            add(
                PointSpec(
                    cardId(i),
                    "커맨드 카드 ${i + 1}",
                    "카드 선택 화면에서 ${i + 1}번째 카드의 중앙",
                    PointF(CARD_X[i], CARD_Y)
                )
            )
        }
        for (i in 1..3) {
            add(
                PointSpec(
                    portraitId(i),
                    "전열 ${i}번 서번트",
                    "전투 화면 왼쪽의 전열 ${i}번 서번트 아이콘",
                    PointF(62f, PORTRAIT_FRONT_Y[i - 1])
                )
            )
        }
        for (i in 4..6) {
            add(
                PointSpec(
                    portraitId(i),
                    "후열 ${i}번 서번트",
                    "오더 체인지 선택 화면의 후열 ${i}번 서번트 아이콘",
                    PointF(PORTRAIT_BACK_X[i - 4], 1010f)
                )
            )
        }
        for (i in 1..3) {
            add(
                PointSpec(
                    skillId(i),
                    "서번트 스킬 $i",
                    "전투 화면 왼쪽 아래의 스킬 ${i}번 버튼",
                    SKILL_POS[i - 1]
                )
            )
        }
        for (i in 1..3) {
            add(
                PointSpec(
                    masterSkillId(i),
                    "마스터 스킬 $i",
                    "화면 왼쪽 아래 마스터 스킬 ${i}번 아이콘",
                    MASTER_POS[i - 1]
                )
            )
        }
        add(
            PointSpec(
                COMMAND_SEAL,
                "영주 버튼",
                "왼쪽 아래 영주(커맨드 스펠) 버튼",
                PointF(52f, 1038f)
            )
        )
        add(
            PointSpec(
                COMMAND_SEAL_HEAL,
                "영주 - 체력 회복",
                "영주 메뉴가 열렸을 때 '체력 회복' 아이콘",
                PointF(760f, 940f)
            )
        )
        add(
            PointSpec(
                PARTY_START,
                "출격 버튼",
                "서포트 선택 후 파티 화면의 '출격' 버튼",
                PointF(1740f, 990f)
            )
        )
        for (i in 1..3) {
            add(
                PointSpec(
                    supportRowId(i),
                    "서포트 ${i}번째 줄",
                    "서포트 목록에서 위에서 ${i}번째 항목의 초상화 중앙",
                    PointF(760f, 300f + (i - 1) * 230f)
                )
            )
        }
        add(
            PointSpec(
                SUPPORT_REFRESH,
                "서포트 갱신 버튼",
                "서포트 목록의 '갱신' 버튼",
                PointF(1700f, 120f)
            )
        )
        add(
            PointSpec(
                SUPPORT_SWIPE_FROM,
                "서포트 스와이프 시작",
                "서포트 목록을 넘길 때 손가락을 대는 지점(목록 아래쪽)",
                PointF(960f, 800f)
            )
        )
        add(
            PointSpec(
                SUPPORT_SWIPE_TO,
                "서포트 스와이프 끝",
                "손가락을 떼는 지점(목록 위쪽)",
                PointF(960f, 320f)
            )
        )
        add(
            PointSpec(
                SUPPORT_TEMPLATE,
                "서포트 템플릿",
                "노리는 서포트(빛코얀 + 'NFF로부터 사랑을 담아' CE)의 초상화 중앙",
                PointF(760f, 300f)
            )
        )
        add(
            PointSpec(
                RESULT_TAP,
                "결과 화면 탭 지점",
                "전투 종료 후 보상/인연 화면을 넘길 때 누를 화면 중앙",
                PointF(960f, 540f)
            )
        )
        add(
            PointSpec(
                REPEAT_BUTTON,
                "연속 출격 버튼",
                "결과 화면의 '연속 출격' 버튼",
                PointF(1600f, 1010f)
            )
        )
    }

    val DEFAULTS: Map<String, PointF> = POINTS.associate { it.id to it.default }
}
