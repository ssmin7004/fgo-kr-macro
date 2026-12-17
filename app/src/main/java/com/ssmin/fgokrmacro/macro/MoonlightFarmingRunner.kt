package com.ssmin.fgokrmacro.macro

import android.graphics.Bitmap
import android.graphics.PointF
import android.os.SystemClock
import android.util.Log
import com.ssmin.fgokrmacro.SettingsStore
import com.ssmin.fgokrmacro.service.GestureController
import com.ssmin.fgokrmacro.vision.FgoScreenAnalyzer
import com.ssmin.fgokrmacro.vision.PointResolver
import com.ssmin.fgokrmacro.vision.TemplateMatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext

private enum class NextState { NEXT_TURN, NEW_WAVE, BATTLE_END, UNKNOWN }

private data class ScreenSnapshot(val attackReady: Boolean, val luma: Float)

/**
 * 오딜 콜 월광채굴장(2웨이브) 시엘 + 빛코얀 파밍용 상태 기계.
 *
 * 1턴: 오더 체인지(기본 마스터 스킬 3)로 전열 2번 ↔ 후열 4번 교체
 *       → 시엘/아군/서포트 스킬을 시엘에게 사용 (스킬 1 하나는 2웨이브용으로 남김)
 *       → 일반 카드 3장
 * 2턴: 퀵 → 퀵 → 시엘 보구 (별 생성)
 * 3턴(2웨이브): 영주 체력 회복(없으면 마스터 스킬 회복) → 남긴 스킬 1을 시엘에게
 *       → 보구 + 버스터 + 버스터
 * 이후: 결과 화면 정리 → 연속 출격 → 반복
 */
class MoonlightFarmingRunner(
    private val settings: SettingsStore,
    private val gesture: GestureController,
    private val capture: () -> Bitmap?,
    private val onStatus: (String) -> Unit
) {

    private val resolver = PointResolver(settings)
    private val analyzer = FgoScreenAnalyzer(resolver)

    private var job: Job? = null
    private var screenWidth = 0
    private var screenHeight = 0
    private var cachedTemplate: FloatArray? = null
    private var templateLoaded = false

    val isRunning: Boolean
        get() = job?.isActive == true

    fun start(scope: CoroutineScope) {
        if (isRunning) return
        job = scope.launch(Dispatchers.Default) {
            try {
                runRounds()
            } catch (e: CancellationException) {
                onStatus("중지되었습니다")
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "매크로 실행 중 오류", e)
                onStatus("오류로 중지: ${e.message ?: e::class.java.simpleName}")
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    // --- 전체 흐름 --------------------------------------------------------

    private suspend fun runRounds() {
        val total = settings.loopCount
        var round = 0
        while (coroutineContext.isActive) {
            if (total in 1..9999 && round >= total) {
                onStatus("설정한 ${total}회를 모두 마쳤습니다")
                return
            }
            round++
            onStatus("${round}회차 준비")
            ensureScreenSize()
            if (isSupportScreen()) {
                if (!pickSupport()) {
                    onStatus("원하는 서포트를 찾지 못해 중지했습니다")
                    return
                }
            }
            if (!waitForBattleStart()) return
            if (!playBattle()) {
                onStatus("${round}회차 전투 진행에 실패해 중지했습니다")
                return
            }
            if (!finishRound()) return
            onStatus("${round}회차 완료")
        }
    }

    // --- 서포트 -----------------------------------------------------------

    private suspend fun pickSupport(): Boolean {
        val template = supportTemplate()
        if (template == null) {
            onStatus("서포트 템플릿이 없어 서포트 선택을 건너뜁니다")
            return true
        }
        val attempts = settings.supportRefreshAttempts.coerceIn(1, 8)
        for (attempt in 0 until attempts) {
            for (swipe in 0..2) {
                val match = readScreen { bitmap -> analyzer.matchSupportRow(bitmap, template) }
                if (match != null) {
                    onStatus("서포트를 선택합니다")
                    gesture.tap(match.x, match.y)
                    delay(1500)
                    tap(FgoCoords.PARTY_START)
                    delay(2500)
                    return true
                }
                if (swipe < 2) swipeSupportList()
            }
            onStatus("서포트 목록 갱신 (${attempt + 1}/$attempts)")
            tap(FgoCoords.SUPPORT_REFRESH)
            delay(3000)
        }
        return false
    }

    private suspend fun isSupportScreen(): Boolean = supportMatch() != null

    private suspend fun supportMatch(): PointF? {
        val template = supportTemplate() ?: return null
        return readScreen { bitmap -> analyzer.matchSupportRow(bitmap, template) }
    }

    private fun supportTemplate(): FloatArray? {
        if (!templateLoaded) {
            templateLoaded = true
            val bitmap = settings.loadSupportTemplate()
            if (bitmap != null) {
                cachedTemplate = TemplateMatcher.signature(bitmap)
                bitmap.recycle()
            }
        }
        return cachedTemplate
    }

    // --- 전투 -------------------------------------------------------------

    private suspend fun waitForBattleStart(): Boolean {
        val started = SystemClock.elapsedRealtime()
        val deadline = started + 90_000L
        while (SystemClock.elapsedRealtime() < deadline && coroutineContext.isActive) {
            if (readScreen { bitmap -> analyzer.isAttackReady(bitmap) } == true) return true
            if (SystemClock.elapsedRealtime() - started > 20_000L &&
                readScreen { bitmap -> analyzer.looksLikeDialog(bitmap) } == true
            ) {
                onStatus("확인 창이 떠 있습니다 (스톰팟/AP 확인 필요)")
                return false
            }
            delay(600)
        }
        onStatus("전투 시작(공격 버튼)을 감지하지 못했습니다")
        return false
    }

    private suspend fun playBattle(): Boolean {
        if (!waitAttackReady(120_000L)) {
            onStatus("공격 버튼을 기다리다 시간이 지났습니다")
            return false
        }

        if (settings.useOrderChange) {
            performOrderChange()
        }

        onStatus("1턴: 스킬 사용 (스킬 1 하나는 2웨이브용으로 남김)")
        useTurnOneSkills()

        onStatus("1턴: 일반 카드 3장")
        val firstCards = readScreen { bitmap ->
            analyzer.chooseTurnOneCards(analyzer.cards(bitmap))
        } ?: emptyList()
        if (!attackWithCards(firstCards)) return false

        var state = awaitAfterAttack(90_000L)
        if (state == NextState.BATTLE_END) return true

        if (state == NextState.NEXT_TURN) {
            if (!waitAttackReady(45_000L)) {
                onStatus("2턴 공격 버튼을 기다리다 시간이 지났습니다")
                return false
            }
            onStatus("2턴: 퀵 → 퀵 → 보구")
            val starCards = readScreen { bitmap ->
                analyzer.chooseStarCards(analyzer.cards(bitmap))
            } ?: emptyList()
            if (!attackWithCards(starCards)) return false
            state = awaitAfterAttack(90_000L)

            var extra = 0
            while (state == NextState.NEXT_TURN && extra < 2 && coroutineContext.isActive) {
                if (!waitAttackReady(40_000L)) break
                onStatus("1웨이브 추가 공격")
                val extraCards = readScreen { bitmap ->
                    analyzer.chooseTurnOneCards(analyzer.cards(bitmap))
                } ?: emptyList()
                attackWithCards(extraCards)
                state = awaitAfterAttack(90_000L)
                extra++
            }
        }

        if (state == NextState.BATTLE_END) return true
        if (state == NextState.UNKNOWN) {
            onStatus("웨이브 전환을 확실히 감지하지 못했습니다 (계속 진행)")
        }

        if (!waitAttackReady(90_000L)) {
            onStatus("2웨이브 공격 버튼을 기다리다 시간이 지났습니다")
            return false
        }
        phaseTwo()

        val after = awaitAfterAttack(150_000L)
        if (after == NextState.NEXT_TURN || after == NextState.NEW_WAVE) {
            if (waitAttackReady(40_000L)) {
                onStatus("2웨이브 추가 공격")
                val extraCards = readScreen { bitmap ->
                    analyzer.chooseTurnOneCards(analyzer.cards(bitmap))
                } ?: emptyList()
                attackWithCards(extraCards)
                awaitAfterAttack(90_000L)
            }
        }
        return true
    }

    /** 전열 슬롯의 서번트를 지정 슬롯으로, 후열 슬롯의 서번트를 전열로 옮깁니다. */
    private suspend fun performOrderChange() {
        val from = settings.orderChangeFromSlot
        val to = settings.orderChangeToSlot
        onStatus("오더 체인지: 전열 ${from}번 ↔ 후열 ${to}번")
        tap(FgoCoords.masterSkillId(settings.orderChangeMasterSkill))
        delay(1000)
        tap(FgoCoords.portraitId(from))
        delay(1000)
        tap(FgoCoords.portraitId(to))
        delay(1500)
    }

    /** 1턴 스킬: 시엘 → 나머지 아군 → 스킬 1을 남길 서번트 순서로 시엘에게 사용합니다. */
    private suspend fun useTurnOneSkills() {
        val ciel = settings.cielSlot
        val reserved = settings.reservedSkill1Slot
        val order = mutableListOf(ciel)
        for (slot in 1..3) {
            if (slot != ciel && slot != reserved) order.add(slot)
        }
        if (order.none { it == reserved }) order.add(reserved)

        for (slot in order) {
            if (slot != ciel && slot != reserved && !settings.useAllySkills) continue
            val skills = if (slot == reserved) listOf(2, 3) else listOf(1, 2, 3)
            useSkillsOfServant(slot, ciel, skills)
        }
    }

    private suspend fun useSkillsOfServant(servantSlot: Int, targetSlot: Int, skills: List<Int>) {
        tap(FgoCoords.portraitId(servantSlot))
        delay(700)
        for (skill in skills) {
            tap(FgoCoords.skillId(skill))
            delay(900)
            tap(FgoCoords.portraitId(targetSlot))
            delay(700)
        }
    }

    /** 3턴(2웨이브): HP 회복 → 남겨 둔 스킬 1 → 보구 + 버스터 + 버스터. */
    private suspend fun phaseTwo() {
        val ciel = settings.cielSlot
        onStatus("3턴(2웨이브): 시엘 HP 회복")
        val healedBySeal = settings.useCommandSealFirst && useCommandSealHeal(ciel)
        if (!healedBySeal) {
            useMasterHeal(ciel)
        }

        onStatus("3턴: 남겨 둔 스킬 1을 시엘에게")
        tap(FgoCoords.portraitId(settings.reservedSkill1Slot))
        delay(700)
        tap(FgoCoords.skillId(1))
        delay(900)
        tap(FgoCoords.portraitId(ciel))
        delay(1000)

        onStatus("3턴: 보구 + 버스터 + 버스터")
        val cards = readScreen { bitmap ->
            analyzer.chooseNpBusterBuster(analyzer.cards(bitmap))
        } ?: emptyList()
        attackWithCards(cards)
    }

    private suspend fun useCommandSealHeal(cielSlot: Int): Boolean {
        val available = readScreen { bitmap -> analyzer.hasCommandSeal(bitmap) } ?: false
        if (!available) {
            onStatus("영주를 쓸 수 없어 마스터 스킬로 회복합니다")
            return false
        }
        onStatus("영주 체력 회복 → 시엘")
        tap(FgoCoords.COMMAND_SEAL)
        delay(900)
        tap(FgoCoords.COMMAND_SEAL_HEAL)
        delay(800)
        tap(FgoCoords.portraitId(cielSlot))
        delay(1000)
        return true
    }

    private suspend fun useMasterHeal(cielSlot: Int) {
        onStatus("마스터 스킬 회복 → 시엘")
        tap(FgoCoords.masterSkillId(settings.masterHpSkillIndex))
        delay(800)
        tap(FgoCoords.portraitId(cielSlot))
        delay(1000)
    }

    /** 카드 슬롯 번호를 '누르는 순서'대로 탭합니다. 탭 순서가 체인 순서입니다. */
    private suspend fun attackWithCards(indices: List<Int>): Boolean {
        if (indices.isEmpty()) {
            onStatus("커맨드 카드를 읽지 못했습니다")
            return false
        }
        for (index in indices) {
            tap(FgoCoords.cardId(index))
            delay(520)
        }
        delay(1200)
        return true
    }

    // --- 결과 화면 --------------------------------------------------------

    private suspend fun finishRound(): Boolean {
        onStatus("결과 화면 정리")
        repeat(3) {
            if (readScreen { bitmap -> analyzer.isAttackReady(bitmap) } == true) return true
            tap(FgoCoords.RESULT_TAP)
            delay(1600)
        }

        onStatus("연속 출격")
        tap(FgoCoords.REPEAT_BUTTON)
        delay(2500)

        var waited = 0L
        while (waited < 30_000L && coroutineContext.isActive) {
            if (readScreen { bitmap -> analyzer.isAttackReady(bitmap) } == true) return true
            if (isSupportScreen()) return true
            if (readScreen { bitmap -> analyzer.looksLikeDialog(bitmap) } == true) {
                onStatus("확인 창이 떠 있습니다 (스톰팟/AP 확인)")
                if (settings.stopWhenNoAp) return false
            }
            delay(800)
            waited += 800L
        }
        onStatus("연속 출격 후 전투 화면을 감지하지 못했습니다 (스톰팟/AP 부족 가능)")
        return false
    }

    // --- 공통 유틸 --------------------------------------------------------

    private suspend fun waitAttackReady(timeoutMs: Long): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline && coroutineContext.isActive) {
            if (readScreen { bitmap -> analyzer.isAttackReady(bitmap) } == true) return true
            delay(500)
        }
        return false
    }

    /**
     * 공격 후 다음 상태를 기다립니다.
     * 암전(fade) 뒤에 공격 버튼이 다시 보이면 새 웨이브, 암전 없이 보이면 같은 웨이브의 다음 턴입니다.
     */
    private suspend fun awaitAfterAttack(
        timeoutMs: Long,
        battleEndGraceMs: Long = 12_000L
    ): NextState {
        delay(1500)
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        var sawFade = false
        var noAttackSince = 0L
        while (SystemClock.elapsedRealtime() < deadline && coroutineContext.isActive) {
            val snapshot = readScreen { bitmap ->
                ScreenSnapshot(
                    attackReady = analyzer.isAttackReady(bitmap),
                    luma = analyzer.meanLuma(bitmap)
                )
            }
            if (snapshot != null) {
                when {
                    snapshot.luma < 22f -> {
                        sawFade = true
                        noAttackSince = 0L
                    }
                    snapshot.attackReady -> {
                        return if (sawFade) NextState.NEW_WAVE else NextState.NEXT_TURN
                    }
                    snapshot.luma > 60f -> {
                        if (noAttackSince == 0L) {
                            noAttackSince = SystemClock.elapsedRealtime()
                        } else if (sawFade &&
                            SystemClock.elapsedRealtime() - noAttackSince > battleEndGraceMs
                        ) {
                            return NextState.BATTLE_END
                        }
                    }
                    else -> noAttackSince = 0L
                }
            }
            delay(320)
        }
        return NextState.UNKNOWN
    }

    private suspend fun <T> readScreen(block: (Bitmap) -> T): T? {
        val bitmap = capture() ?: return null
        // 화면 회전으로 캡처 크기가 바뀔 수 있으므로 매번 갱신합니다.
        screenWidth = bitmap.width
        screenHeight = bitmap.height
        return try {
            block(bitmap)
        } finally {
            try {
                bitmap.recycle()
            } catch (e: Exception) {
                // 무시
            }
        }
    }

    private suspend fun ensureScreenSize() {
        if (screenWidth > 0 && screenHeight > 0) return
        readScreen { bitmap ->
            screenWidth = bitmap.width
            screenHeight = bitmap.height
        }
    }

    private suspend fun tap(id: String) {
        ensureScreenSize()
        if (screenWidth <= 0 || screenHeight <= 0) return
        val point = resolver.point(id, screenWidth, screenHeight)
        gesture.tap(point.x, point.y)
    }

    private suspend fun swipeSupportList() {
        ensureScreenSize()
        if (screenWidth <= 0 || screenHeight <= 0) return
        val from = resolver.point(FgoCoords.SUPPORT_SWIPE_FROM, screenWidth, screenHeight)
        val to = resolver.point(FgoCoords.SUPPORT_SWIPE_TO, screenWidth, screenHeight)
        gesture.swipe(from.x, from.y, to.x, to.y, 420L)
        delay(700)
    }

    private companion object {
        const val TAG = "FgoMacroRunner"
    }
}
