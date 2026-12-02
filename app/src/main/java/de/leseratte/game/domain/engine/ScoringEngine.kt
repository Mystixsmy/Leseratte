package de.leseratte.game.domain.engine

import de.leseratte.game.domain.model.GameBalancing
import de.leseratte.game.domain.model.LetterConfig
import de.leseratte.game.domain.model.Tile
import de.leseratte.game.domain.model.TileType
import de.leseratte.game.domain.model.WordScoreBreakdown
import kotlin.math.floor

/**
 * Computes word scores, bonus multipliers, spawned bonus tiles, and progressive library levels
 * using the central [GameBalancing] configuration.
 *
 * Word score formula:
 *   points = floor( sum(tile.points) * BASE_POINT_SCALE * M(L) * product(bonusMultipliers) )
 */
object ScoringEngine {

    const val MIN_WORD_LENGTH: Int = GameBalancing.MIN_WORD_LENGTH

    fun lengthMultiplier(wordLength: Int): Double =
        GameBalancing.lengthMultiplier(wordLength)

    fun bonusTypeForWordLength(wordLength: Int): TileType? = when {
        wordLength == 5 -> TileType.BONUS_CHEESE
        wordLength == 6 -> TileType.BONUS_BERRY
        wordLength >= 7 -> TileType.BONUS_CRYSTAL
        else -> null
    }

    fun calculateWordScore(tiles: List<Tile>): WordScoreBreakdown {
        val word = LetterConfig.wordFromTiles(tiles)
        val wordLength = word.length
        val basePoints = tiles.sumOf { it.points }
        val lenMult = lengthMultiplier(wordLength)
        val bonusMult = tiles.fold(1.0) { acc, tile -> acc * tile.tileType.bonusMultiplier }
        val totalPoints = if (wordLength < MIN_WORD_LENGTH) {
            0
        } else {
            floor(basePoints * GameBalancing.BASE_POINT_SCALE * lenMult * bonusMult).toInt()
        }
        return WordScoreBreakdown(
            word = word,
            basePoints = basePoints,
            lengthMultiplier = lenMult,
            bonusMultiplier = bonusMult,
            totalPoints = totalPoints,
            spawnedBonusType = bonusTypeForWordLength(wordLength)
        )
    }

    fun scoreThresholdForLevel(level: Int): Int =
        GameBalancing.scoreThresholdForLevel(level)

    fun calculateLevel(score: Int): Int {
        if (score <= 0) return 1
        var level = 1
        while (score >= scoreThresholdForLevel(level + 1)) {
            level++
        }
        return level
    }

    /**
     * Returns the progress fraction in `[0f, 1f]` within [forLevel] toward `forLevel + 1`.
     *
     * By default [forLevel] is `calculateLevel(score)`, so the bar starts at `0f` right after
     * leveling up; passing an explicit [forLevel] allows inspecting `1f` at the level transition.
     */
    fun levelProgress(score: Int, forLevel: Int = calculateLevel(score)): Float {
        val safeLevel = forLevel.coerceAtLeast(1)
        val currentThreshold = scoreThresholdForLevel(safeLevel)
        val nextThreshold = scoreThresholdForLevel(safeLevel + 1)
        val span = (nextThreshold - currentThreshold).coerceAtLeast(1)
        return ((score - currentThreshold).toFloat() / span.toFloat()).coerceIn(0f, 1f)
    }
}
