package com.ssmin.fgokrmacro.vision

import android.graphics.Bitmap
import android.graphics.PointF
import com.ssmin.fgokrmacro.macro.FgoCoords

enum class CardKind { NP, BUSTER, ARTS, QUICK, UNKNOWN }

/** 카드 한 장의 위치(0~4)와 색 판정 결과. */
data class CardSample(
    val index: Int,
    val color: Rgb,
    val kind: CardKind
) {
    val redScore: Int get() = color.redScore()
    val greenScore: Int get() = color.greenScore()
    val blueScore: Int get() = color.blueScore()
}

/**
 * 화면 캡처 한 장에서 필요한 정보를 읽어 냅니다.
 * 모든 좌표는 [PointResolver] 를 통해 '사용자가 맞춘 좌표 → 16:9 기본값' 순서로 결정됩니다.
 */
class FgoScreenAnalyzer(private val resolver: PointResolver) {

    // --- 카드 -------------------------------------------------------------

    /**
     * 커맨드 카드 5장의 종류를 읽습니다.
     * 카드 위쪽 띠(속성 색이 칠해지는 부분)의 평균 색으로 판단합니다.
     */
    fun cards(bitmap: Bitmap): List<CardSample> {
        if (bitmap.isRecycled) return emptyList()
        val width = bitmap.width.toFloat()
        val height = bitmap.height.toFloat()
        val halfWidth = width * CARD_SAMPLE_HALF_WIDTH
        val halfHeight = height * CARD_SAMPLE_HALF_HEIGHT
        val up = height * CARD_SAMPLE_UP
        val samples = ArrayList<CardSample>(5)
        for (i in 0..4) {
            val center = resolver.point(FgoCoords.cardId(i), bitmap.width, bitmap.height)
            val color = Rgb.average(
                bitmap,
                center.x - halfWidth,
                center.y - up - halfHeight,
                center.x + halfWidth,
                center.y - up + halfHeight
            )
            samples.add(CardSample(i, color, classifyCard(color)))
        }
        return samples
    }

    /**
     * 1턴용: 일반 카드 3장. 보구는 쓰지 않고 버스터 → 아츠 → 퀵 순으로 고릅니다.
     */
    fun chooseTurnOneCards(samples: List<CardSample>, count: Int = 3): List<Int> {
        return samples
            .filter { it.kind != CardKind.NP }
            .sortedByDescending { turnOneScore(it) }
            .take(count)
            .map { it.index }
    }

    /**
     * 2턴용: 별을 모으기 위해 퀵 2장을 먼저 고르고, 마지막에 시엘 보구를 둡니다.
     * (퀵 → 퀵 → 보구, 퀵이 모자라면 퀵/기타 → 기타 → 보구)
     */
    fun chooseStarCards(samples: List<CardSample>): List<Int> {
        val order = mutableListOf<Int>()
        val quicks = samples
            .filter { it.kind == CardKind.QUICK }
            .sortedByDescending { it.greenScore }
        for (quick in quicks) {
            if (order.size >= 2) break
            order.add(quick.index)
        }
        if (order.size < 2) {
            val others = samples
                .filter { it.kind != CardKind.NP && it.index !in order }
                .sortedByDescending { it.color.luma }
            for (other in others) {
                if (order.size >= 2) break
                order.add(other.index)
            }
        }
        val np = samples.firstOrNull { it.kind == CardKind.NP }
        if (np != null) {
            order.add(np.index)
        } else {
            samples
                .filter { it.index !in order }
                .sortedByDescending { it.redScore }
                .firstOrNull()
                ?.let { order.add(it.index) }
        }
        return order
    }

    /**
     * 3턴용: 보구 → 버스터 → 버스터(보버버).
     * 버스터가 2장보다 적으면 남은 카드 중 빨강 우세도가 높은 카드로 채웁니다.
     */
    fun chooseNpBusterBuster(samples: List<CardSample>): List<Int> {
        val order = mutableListOf<Int>()
        samples.firstOrNull { it.kind == CardKind.NP }?.let { order.add(it.index) }
        val busters = samples
            .filter { it.index !in order && it.kind == CardKind.BUSTER }
            .sortedByDescending { it.redScore }
        for (buster in busters) {
            if (order.size >= 3) break
            order.add(buster.index)
        }
        if (order.size < 3) {
            val rest = samples
                .filter { it.index !in order }
                .sortedByDescending { it.redScore }
            for (candidate in rest) {
                if (order.size >= 3) break
                order.add(candidate.index)
            }
        }
        return order
    }

    // --- 전투 상태 --------------------------------------------------------

    /** 오른쪽 아래 공격 버튼이 '누를 수 있는' 상태인지(빨간색) 확인합니다. */
    fun isAttackReady(bitmap: Bitmap): Boolean {
        val center = resolver.point(FgoCoords.BATTLE_ATTACK, bitmap.width, bitmap.height)
        val half = bitmap.height * ATTACK_SAMPLE_HALF
        val color = Rgb.average(
            bitmap,
            center.x - half,
            center.y - half,
            center.x + half,
            center.y + half
        )
        return color.r > 85 && color.r > color.g + 30 && color.r > color.b + 30
    }

    /** 영주(커맨드 스펠)를 쓸 수 있는 상태인지 색으로 추정합니다. */
    fun hasCommandSeal(bitmap: Bitmap): Boolean {
        val center = resolver.point(FgoCoords.COMMAND_SEAL, bitmap.width, bitmap.height)
        val half = bitmap.height * SEAL_SAMPLE_HALF
        val color = Rgb.average(
            bitmap,
            center.x - half,
            center.y - half,
            center.x + half,
            center.y + half
        )
        return color.luma > 55f && color.saturation > 0.18f
    }

    /** 화면 전체 평균 밝기. 웨이브 전환의 암전(fade)을 찾는 데 씁니다. */
    fun meanLuma(bitmap: Bitmap): Float {
        if (bitmap.isRecycled) return 0f
        val stepY = (bitmap.height / 24).coerceAtLeast(8)
        val stepX = (bitmap.width / 32).coerceAtLeast(8)
        var sum = 0L
        var count = 0
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                sum += (((pixel shr 16) and 0xFF) + ((pixel shr 8) and 0xFF) + (pixel and 0xFF)) / 3
                count++
                x += stepX
            }
            y += stepY
        }
        return if (count == 0) 0f else sum.toFloat() / count.toFloat()
    }

    /**
     * 화면 가운데가 밝은 패널로 덮여 있는지(확인 대화상자 추정).
     * 스톰팟/AP 부족, 스킬 확인 같은 창이 떴을 때 함부로 누르지 않기 위한 신호입니다.
     */
    fun looksLikeDialog(bitmap: Bitmap): Boolean {
        val left = bitmap.width * 0.30f
        val right = bitmap.width * 0.70f
        val top = bitmap.height * 0.32f
        val bottom = bitmap.height * 0.68f
        val color = Rgb.average(bitmap, left, top, right, bottom, step = 10)
        return color.luma > 190f && color.saturation < 0.12f
    }

    // --- 서포트 -----------------------------------------------------------

    /**
     * 서포트 목록 3줄 중 템플릿과 가장 비슷한 줄을 찾습니다.
     * 기준 점수([threshold])를 넘지 못하면 null.
     */
    fun matchSupportRow(bitmap: Bitmap, template: FloatArray, threshold: Float = 0.55f): PointF? {
        if (bitmap.isRecycled || template.isEmpty()) return null
        val halfWidth = bitmap.width * SUPPORT_BOX_HALF_WIDTH
        val halfHeight = bitmap.height * SUPPORT_BOX_HALF_HEIGHT
        var best: PointF? = null
        var bestScore = threshold
        for (row in 1..3) {
            val center = resolver.point(FgoCoords.supportRowId(row), bitmap.width, bitmap.height)
            val signature = TemplateMatcher.cropSignature(
                bitmap,
                center.x,
                center.y,
                halfWidth,
                halfHeight
            )
            val score = TemplateMatcher.ncc(template, signature)
            if (score > bestScore) {
                bestScore = score
                best = center
            }
        }
        return best
    }

    /** 진단 화면용: 각 줄의 유사도를 모두 보여 줍니다. */
    fun supportRowScores(bitmap: Bitmap, template: FloatArray): List<Pair<Int, Float>> {
        val halfWidth = bitmap.width * SUPPORT_BOX_HALF_WIDTH
        val halfHeight = bitmap.height * SUPPORT_BOX_HALF_HEIGHT
        val result = ArrayList<Pair<Int, Float>>(3)
        for (row in 1..3) {
            val center = resolver.point(FgoCoords.supportRowId(row), bitmap.width, bitmap.height)
            val signature = TemplateMatcher.cropSignature(
                bitmap,
                center.x,
                center.y,
                halfWidth,
                halfHeight
            )
            result.add(row to TemplateMatcher.ncc(template, signature))
        }
        return result
    }

    // --- 내부 -------------------------------------------------------------

    private fun turnOneScore(sample: CardSample): Int = when (sample.kind) {
        CardKind.BUSTER -> 300 + sample.redScore
        CardKind.ARTS -> 200 + sample.blueScore
        CardKind.QUICK -> 100 + sample.greenScore
        else -> sample.color.luma.toInt()
    }

    private fun classifyCard(color: Rgb): CardKind {
        // 보구 카드: 밝은 금색(또는 아주 밝은 흰색) 테두리
        val goldish = color.luma > 150f && color.r > 180 && color.g > 130 && color.b < 175
        val veryBright = color.luma > 205f && color.saturation < 0.20f
        if (goldish || veryBright) return CardKind.NP

        val red = color.redScore()
        val green = color.greenScore()
        val blue = color.blueScore()
        return when {
            red >= 16 && red >= green && red >= blue -> CardKind.BUSTER
            green >= 10 && green >= red && green >= blue -> CardKind.QUICK
            blue >= 10 && blue >= red && blue >= green -> CardKind.ARTS
            else -> CardKind.UNKNOWN
        }
    }

    private companion object {
        /** 카드 중심에서 위로 띄워 속성 색 띠를 보는 비율. */
        const val CARD_SAMPLE_UP = 0.135f
        const val CARD_SAMPLE_HALF_WIDTH = 0.045f
        const val CARD_SAMPLE_HALF_HEIGHT = 0.020f
        const val ATTACK_SAMPLE_HALF = 0.035f
        const val SEAL_SAMPLE_HALF = 0.030f
        const val SUPPORT_BOX_HALF_WIDTH = 0.17f
        const val SUPPORT_BOX_HALF_HEIGHT = 0.075f
    }
}
