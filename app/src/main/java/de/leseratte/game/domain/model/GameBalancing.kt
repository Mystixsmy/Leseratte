package de.leseratte.game.domain.model

import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Central balancing configuration for Leseratte:
 * - Word score scaling & length multipliers
 * - Progressive level thresholds (calibrated so ~5–7 typical 4-letter words reach Level 2)
 * - Rotten tile ("Schimmel-Seiten") spawn probabilities & refresh penalties
 * - Level-Up word mission bonus points & complexity weights
 *
 * All game-feel tuning lives in this single pure Kotlin object.
 */
object GameBalancing {

    const val MIN_WORD_LENGTH: Int = 3

    /**
     * Global scale applied to letter base values (`LetterConfig`, 1..10) so typical
     * 4-letter German words score ~25–45 points:
     * - "SAND" (4×1pt): floor(4 * 5 * 1.25) = 25 pts
     * - "HAUS" (5pt):   floor(5 * 5 * 1.25) = 31 pts
     * - "WALD" (7pt):   floor(7 * 5 * 1.25) = 43 pts
     * - "BUCH" (10pt):  floor(10 * 5 * 1.25) = 62 pts
     */
    const val BASE_POINT_SCALE: Int = 5

    // Length multipliers M(L)
    const val LENGTH_MULT_3: Double = 1.0
    const val LENGTH_MULT_4: Double = 1.25
    const val LENGTH_MULT_5: Double = 1.6
    const val LENGTH_MULT_6: Double = 2.1
    const val LENGTH_MULT_7_BASE: Double = 2.8
    const val LENGTH_MULT_PER_EXTRA_CHAR: Double = 0.5

    /**
     * Explicit cumulative score thresholds for early/mid levels (index 0 = Level 1):
     * - Level 1: 0
     * - Level 2: 180   (+180, ~5–7 typical 4-letter words)
     * - Level 3: 420   (+240)
     * - Level 4: 750   (+330)
     * - Level 5: 1.150 (+400)
     * - Level 6: 1.600 (+450)
     * - Level 7: 2.100 (+500)
     * - Level 8: 2.650 (+550)
     * - Level 9+: +600 per additional level
     */
    val LEVEL_THRESHOLDS: List<Int> = listOf(
        0,      // Level 1
        180,    // Level 2
        420,    // Level 3
        750,    // Level 4
        1150,   // Level 5
        1600,   // Level 6
        2100,   // Level 7
        2650    // Level 8
    )

    const val POST_TABLE_LEVEL_STEP: Int = 600

    // Rotten tile spawn probabilities for short words (3–4 letters).
    // Noticeable threat right from Level 1, ramping steeply per level; 5+ letter words stay 0%.
    const val ROTTEN_3_LETTER_BASE_PROB: Double = 0.25
    const val ROTTEN_3_LETTER_LEVEL_STEP: Double = 0.15
    const val ROTTEN_3_LETTER_MAX_PROB: Double = 0.95

    const val ROTTEN_4_LETTER_BASE_PROB: Double = 0.10
    const val ROTTEN_4_LETTER_LEVEL_STEP: Double = 0.10
    const val ROTTEN_4_LETTER_MAX_PROB: Double = 0.70

    const val ROTTEN_LONG_WORD_PROB: Double = 0.0

    // Refresh mechanic ("Neu mischen") safety & penalty tuning
    const val SAFE_ROTTEN_SPAWN_MIN_ROW: Int = 4
    const val REFRESH_ROTTEN_LOW_LEVEL_COUNT: Int = 2
    const val REFRESH_ROTTEN_HIGH_LEVEL_COUNT: Int = 3
    const val REFRESH_HIGH_LEVEL_START: Int = 4

    // Limited Hint ("Tipp") economy: start with 3, +1 every 2nd level after start (Level 3, 5, 7, ...), max 3
    const val INITIAL_HINTS: Int = 3
    const val MAX_HINTS: Int = 3
    const val HINT_REFILL_LEVEL_INTERVAL: Int = 2

    // Level-Up Word Mission bonus fractions relative to the current level's score span:
    // - EASY   (3 letters): ~40 % of a level span
    // - MEDIUM (4 letters): ~72 % of a level span
    // - HARD   (5 letters): ~115 % of a level span
    const val MISSION_EASY_SPAN_RATIO: Double = 0.40
    const val MISSION_MEDIUM_SPAN_RATIO: Double = 0.72
    const val MISSION_HARD_SPAN_RATIO: Double = 1.15
    const val MISSION_BONUS_ROUNDING_STEP: Int = 10

    // Mission complexity selection weights (EASY, MEDIUM, HARD) by level bracket
    val MISSION_WEIGHTS_EARLY: Triple<Int, Int, Int> = Triple(45, 40, 15)  // Levels 2–3
    val MISSION_WEIGHTS_MID: Triple<Int, Int, Int> = Triple(25, 45, 30)    // Levels 4–6
    val MISSION_WEIGHTS_LATE: Triple<Int, Int, Int> = Triple(15, 40, 45)   // Level 7+

    fun scoreThresholdForLevel(level: Int): Int {
        if (level <= 1) return 0
        val idx = level - 1
        if (idx < LEVEL_THRESHOLDS.size) {
            return LEVEL_THRESHOLDS[idx]
        }
        val extraLevels = idx - (LEVEL_THRESHOLDS.size - 1)
        return LEVEL_THRESHOLDS.last() + extraLevels * POST_TABLE_LEVEL_STEP
    }

    fun levelSpanForLevel(level: Int): Int {
        val safeLevel = level.coerceAtLeast(1)
        return (scoreThresholdForLevel(safeLevel + 1) - scoreThresholdForLevel(safeLevel))
            .coerceAtLeast(1)
    }

    /**
     * Computes mission completion bonus points calibrated to [level]'s score span
     * and rounded cleanly to multiples of [MISSION_BONUS_ROUNDING_STEP].
     *
     * Example values:
     * - Level 2 (span 240): EASY = 100, MEDIUM = 170, HARD = 280
     * - Level 3 (span 330): EASY = 130, MEDIUM = 240, HARD = 380
     * - Level 4 (span 400): EASY = 160, MEDIUM = 290, HARD = 460
     * - Level 5 (span 450): EASY = 180, MEDIUM = 320, HARD = 520
     * - Level 8+ (span 600): EASY = 240, MEDIUM = 430, HARD = 690
     */
    fun missionBonusPoints(complexity: MissionComplexity, level: Int = 2): Int {
        val span = levelSpanForLevel(level.coerceAtLeast(2))
        val ratio = when (complexity) {
            MissionComplexity.EASY -> MISSION_EASY_SPAN_RATIO
            MissionComplexity.MEDIUM -> MISSION_MEDIUM_SPAN_RATIO
            MissionComplexity.HARD -> MISSION_HARD_SPAN_RATIO
        }
        val raw = span * ratio
        val step = MISSION_BONUS_ROUNDING_STEP.toDouble()
        return ((raw / step).roundToInt() * MISSION_BONUS_ROUNDING_STEP)
            .coerceAtLeast(MISSION_BONUS_ROUNDING_STEP)
    }

    fun missionComplexityWeights(level: Int): Triple<Int, Int, Int> = when {
        level <= 3 -> MISSION_WEIGHTS_EARLY
        level <= 6 -> MISSION_WEIGHTS_MID
        else -> MISSION_WEIGHTS_LATE
    }

    fun drawMissionComplexity(level: Int, random: Random): MissionComplexity {
        val (wEasy, wMedium, wHard) = missionComplexityWeights(level)
        val total = wEasy + wMedium + wHard
        val roll = random.nextInt(total)
        return when {
            roll < wEasy -> MissionComplexity.EASY
            roll < wEasy + wMedium -> MissionComplexity.MEDIUM
            else -> MissionComplexity.HARD
        }
    }

    fun lengthMultiplier(wordLength: Int): Double = when {
        wordLength < MIN_WORD_LENGTH -> 0.0
        wordLength == 3 -> LENGTH_MULT_3
        wordLength == 4 -> LENGTH_MULT_4
        wordLength == 5 -> LENGTH_MULT_5
        wordLength == 6 -> LENGTH_MULT_6
        else -> LENGTH_MULT_7_BASE + LENGTH_MULT_PER_EXTRA_CHAR * (wordLength - 7)
    }

    fun rottenSpawnProbability(wordLength: Int, level: Int): Double {
        val safeLevel = level.coerceAtLeast(1)
        val levelOffset = safeLevel - 1
        return when {
            wordLength >= 5 -> ROTTEN_LONG_WORD_PROB
            wordLength == 4 -> minOf(
                ROTTEN_4_LETTER_MAX_PROB,
                ROTTEN_4_LETTER_BASE_PROB + ROTTEN_4_LETTER_LEVEL_STEP * levelOffset
            )
            wordLength == 3 -> minOf(
                ROTTEN_3_LETTER_MAX_PROB,
                ROTTEN_3_LETTER_BASE_PROB + ROTTEN_3_LETTER_LEVEL_STEP * levelOffset
            )
            else -> 0.0
        }
    }

    fun refreshRottenCount(level: Int): Int =
        if (level < REFRESH_HIGH_LEVEL_START) REFRESH_ROTTEN_LOW_LEVEL_COUNT else REFRESH_ROTTEN_HIGH_LEVEL_COUNT

    /**
     * Counts how many hint refills are awarded when advancing from [previousLevel] to [newLevel].
     * Players start at Level 1 with [INITIAL_HINTS] (3) and earn +1 hint every
     * [HINT_REFILL_LEVEL_INTERVAL] levels thereafter (Levels 3, 5, 7, 9, ...).
     */
    fun hintsEarnedBetweenLevels(previousLevel: Int, newLevel: Int): Int {
        if (newLevel <= previousLevel) return 0
        var earned = 0
        for (lvl in (previousLevel + 1)..newLevel) {
            if (lvl > 1 && (lvl - 1) % HINT_REFILL_LEVEL_INTERVAL == 0) {
                earned++
            }
        }
        return earned
    }

    /**
     * Applies any level-up hint refills while never exceeding [MAX_HINTS].
     */
    fun applyHintRefill(currentHints: Int, previousLevel: Int, newLevel: Int): Int {
        val gained = hintsEarnedBetweenLevels(previousLevel, newLevel)
        return (currentHints + gained).coerceIn(0, MAX_HINTS)
    }

    /**
     * Returns the next level at which the player will earn +1 hint (3, 5, 7, ...).
     */
    fun nextHintRefillLevel(currentLevel: Int): Int {
        val safeLevel = currentLevel.coerceAtLeast(1)
        return ((safeLevel - 1) / HINT_REFILL_LEVEL_INTERVAL + 1) * HINT_REFILL_LEVEL_INTERVAL + 1
    }
}
