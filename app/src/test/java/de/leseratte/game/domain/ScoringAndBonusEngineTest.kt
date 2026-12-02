package de.leseratte.game.domain

import de.leseratte.game.data.dictionary.CompactDawg
import de.leseratte.game.data.dictionary.DawgDictionaryRepository
import de.leseratte.game.domain.engine.BoardGeometry
import de.leseratte.game.domain.engine.GameEngine
import de.leseratte.game.domain.engine.ScoringEngine
import de.leseratte.game.domain.model.BoardPosition
import de.leseratte.game.domain.model.GameBalancing
import de.leseratte.game.domain.model.GameState
import de.leseratte.game.domain.model.LastMoveEvent
import de.leseratte.game.domain.model.LetterConfig
import de.leseratte.game.domain.model.Tile
import de.leseratte.game.domain.model.TileType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

class ScoringAndBonusEngineTest {

    @Test
    fun `letter point values match German frequency table`() {
        assertEquals(1, LetterConfig.pointsForLetter("E"))
        assertEquals(1, LetterConfig.pointsForLetter("N"))
        assertEquals(2, LetterConfig.pointsForLetter("H"))
        assertEquals(3, LetterConfig.pointsForLetter("M"))
        assertEquals(4, LetterConfig.pointsForLetter("K"))
        assertEquals(6, LetterConfig.pointsForLetter("Ä"))
        assertEquals(6, LetterConfig.pointsForLetter("Ü"))
        assertEquals(8, LetterConfig.pointsForLetter("Ö"))
        assertEquals(8, LetterConfig.pointsForLetter("X"))
        assertEquals(10, LetterConfig.pointsForLetter("Qu"))
        assertEquals(10, LetterConfig.pointsForLetter("Y"))
        assertTrue(LetterConfig.pointsForLetter("X") > LetterConfig.pointsForLetter("E"))
    }

    @Test
    fun `length multiplier rewards longer words accurately`() {
        assertEquals(0.0, ScoringEngine.lengthMultiplier(2))
        assertEquals(1.0, ScoringEngine.lengthMultiplier(3))
        assertEquals(1.25, ScoringEngine.lengthMultiplier(4))
        assertEquals(1.6, ScoringEngine.lengthMultiplier(5))
        assertEquals(2.1, ScoringEngine.lengthMultiplier(6))
        assertEquals(2.8, ScoringEngine.lengthMultiplier(7))
        assertEquals(3.3, ScoringEngine.lengthMultiplier(8))
        assertEquals(3.8, ScoringEngine.lengthMultiplier(9))
    }

    @Test
    fun `typical 4-letter words score 25-65 points and reach Level 2 within at most 7 words`() {
        // "HAUS": H(2)+A(1)+U(1)+S(1) = 5 base -> floor(5 * 5 * 1.25) = 31 pts
        val hausScore = ScoringEngine.calculateWordScore(
            makeTiles(listOf("H", "A", "U", "S").map { it to TileType.NORMAL })
        )
        assertEquals("HAUS", hausScore.word)
        assertEquals(5, hausScore.basePoints)
        assertEquals(31, hausScore.totalPoints)

        // "SAND": S(1)+A(1)+N(1)+D(1) = 4 base -> floor(4 * 5 * 1.25) = 25 pts
        val sandScore = ScoringEngine.calculateWordScore(
            makeTiles(listOf("S", "A", "N", "D").map { it to TileType.NORMAL })
        )
        assertEquals(25, sandScore.totalPoints)

        // "BUCH": B(3)+U(1)+C(4)+H(2) = 10 base -> floor(10 * 5 * 1.25) = 62 pts
        val buchScore = ScoringEngine.calculateWordScore(
            makeTiles(listOf("B", "U", "C", "H").map { it to TileType.NORMAL })
        )
        assertEquals(62, buchScore.totalPoints)

        // 6x "HAUS" = 186 points -> reaches Level 2 (>= 180) in 6 words (<= 7!)
        var cumulativeScore = 0
        var wordsToLevel2 = 0
        while (ScoringEngine.calculateLevel(cumulativeScore) < 2) {
            cumulativeScore += hausScore.totalPoints
            wordsToLevel2++
        }
        assertEquals(6, wordsToLevel2)
        assertTrue(wordsToLevel2 <= 7, "Expected Level 2 within <= 7 typical 4-letter words, took $wordsToLevel2")
    }

    @Test
    fun `calibrated level thresholds match GameBalancing table and moderate growth beyond Level 5`() {
        assertEquals(0, ScoringEngine.scoreThresholdForLevel(1))
        assertEquals(180, ScoringEngine.scoreThresholdForLevel(2))
        assertEquals(420, ScoringEngine.scoreThresholdForLevel(3))
        assertEquals(750, ScoringEngine.scoreThresholdForLevel(4))
        assertEquals(1150, ScoringEngine.scoreThresholdForLevel(5))
        assertEquals(1600, ScoringEngine.scoreThresholdForLevel(6))
        assertEquals(2100, ScoringEngine.scoreThresholdForLevel(7))
        assertEquals(2650, ScoringEngine.scoreThresholdForLevel(8))
        assertEquals(3250, ScoringEngine.scoreThresholdForLevel(9))

        assertEquals(1, ScoringEngine.calculateLevel(0))
        assertEquals(1, ScoringEngine.calculateLevel(179))
        assertEquals(2, ScoringEngine.calculateLevel(180))
        assertEquals(2, ScoringEngine.calculateLevel(419))
        assertEquals(3, ScoringEngine.calculateLevel(420))
        assertEquals(4, ScoringEngine.calculateLevel(750))
        assertEquals(5, ScoringEngine.calculateLevel(1150))
    }

    @Test
    fun `levelProgress reports 0_0 at level start, 0_5 at midpoint, and 1_0 at level transition`() {
        // Level 1 (0 .. 180)
        assertEquals(0.0f, ScoringEngine.levelProgress(0), 1e-5f)
        assertEquals(0.5f, ScoringEngine.levelProgress(90), 1e-5f)
        assertEquals(1.0f, ScoringEngine.levelProgress(score = 180, forLevel = 1), 1e-5f)

        // Transition into Level 2 (180 .. 420, span = 240)
        assertEquals(0.0f, ScoringEngine.levelProgress(180), 1e-5f)
        assertEquals(0.5f, ScoringEngine.levelProgress(300), 1e-5f)
        assertEquals(1.0f, ScoringEngine.levelProgress(score = 420, forLevel = 2), 1e-5f)

        // Clamping safety for negative or overflow scores
        assertEquals(0.0f, ScoringEngine.levelProgress(-10), 1e-5f)
        assertEquals(1.0f, ScoringEngine.levelProgress(score = 999, forLevel = 1), 1e-5f)
    }

    @Test
    fun `bonus tiles multiply word score individually and stack multiplicatively`() {
        // Word "TAG" -> T(1) + A(1) + G(2) = 4 base, scale=5, M(3)=1.0 -> 20 pts
        val normalTiles = makeTiles(listOf("T" to TileType.NORMAL, "A" to TileType.NORMAL, "G" to TileType.NORMAL))
        assertEquals(20, ScoringEngine.calculateWordScore(normalTiles).totalPoints)

        // With BONUS_CHEESE (x1.5): floor(4 * 5 * 1.0 * 1.5) = 30
        val cheeseTiles = makeTiles(listOf("T" to TileType.BONUS_CHEESE, "A" to TileType.NORMAL, "G" to TileType.NORMAL))
        val cheeseBreakdown = ScoringEngine.calculateWordScore(cheeseTiles)
        assertEquals(1.5, cheeseBreakdown.bonusMultiplier)
        assertEquals(30, cheeseBreakdown.totalPoints)

        // With BONUS_BERRY (x2.0): floor(4 * 5 * 1.0 * 2.0) = 40
        val berryTiles = makeTiles(listOf("T" to TileType.BONUS_BERRY, "A" to TileType.NORMAL, "G" to TileType.NORMAL))
        val berryBreakdown = ScoringEngine.calculateWordScore(berryTiles)
        assertEquals(2.0, berryBreakdown.bonusMultiplier)
        assertEquals(40, berryBreakdown.totalPoints)

        // With BONUS_CRYSTAL (x3.0): floor(4 * 5 * 1.0 * 3.0) = 60
        val crystalTiles = makeTiles(listOf("T" to TileType.BONUS_CRYSTAL, "A" to TileType.NORMAL, "G" to TileType.NORMAL))
        val crystalBreakdown = ScoringEngine.calculateWordScore(crystalTiles)
        assertEquals(3.0, crystalBreakdown.bonusMultiplier)
        assertEquals(60, crystalBreakdown.totalPoints)

        // Stacked BONUS_CHEESE (1.5) * BONUS_BERRY (2.0) = 3.0 -> floor(4 * 5 * 1.0 * 3.0) = 60
        val stackedCheeseBerry = makeTiles(
            listOf("T" to TileType.BONUS_CHEESE, "A" to TileType.BONUS_BERRY, "G" to TileType.NORMAL)
        )
        val stacked1 = ScoringEngine.calculateWordScore(stackedCheeseBerry)
        assertEquals(3.0, stacked1.bonusMultiplier)
        assertEquals(60, stacked1.totalPoints)

        // Stacked BONUS_CHEESE (1.5) * BONUS_CRYSTAL (3.0) = 4.5 -> floor(4 * 5 * 1.0 * 4.5) = 90
        val stackedCheeseCrystal = makeTiles(
            listOf("T" to TileType.BONUS_CHEESE, "A" to TileType.NORMAL, "G" to TileType.BONUS_CRYSTAL)
        )
        val stacked2 = ScoringEngine.calculateWordScore(stackedCheeseCrystal)
        assertEquals(4.5, stacked2.bonusMultiplier)
        assertEquals(90, stacked2.totalPoints)
    }

    @Test
    fun `Qu tile counts as 10 base points and 2 characters toward word length and bonus trigger`() {
        // Qu(10) + A(1) + L(2) + M(3) = "QUALM" (5 letters -> M=1.6, spawns BONUS_CHEESE)
        // Base = 16 -> floor(16 * 5 * 1.6) = 128
        val tiles = makeTiles(
            listOf(
                "Qu" to TileType.NORMAL,
                "A" to TileType.NORMAL,
                "L" to TileType.NORMAL,
                "M" to TileType.NORMAL
            )
        )
        val breakdown = ScoringEngine.calculateWordScore(tiles)
        assertEquals("QUALM", breakdown.word)
        assertEquals(16, breakdown.basePoints)
        assertEquals(1.6, breakdown.lengthMultiplier)
        assertEquals(16 * GameBalancing.BASE_POINT_SCALE * 16 / 10, breakdown.totalPoints)
        assertEquals(128, breakdown.totalPoints)
        assertEquals(TileType.BONUS_CHEESE, breakdown.spawnedBonusType)
    }

    @Test
    fun `submitting 5, 6, and 7 letter words spawns Cheese, Berry, and Crystal bonus tiles`() {
        val dict = DawgDictionaryRepository.fromPreloaded(
            CompactDawg.fromWords(listOf("TAG", "BEERE", "BÜCHER", "KRISTALL"))
        )

        // 3-letter word -> no bonus tile
        val state3 = submitVerticalWord(wordLetters = listOf("T", "A", "G"), dict = dict)
        assertEquals(0, state3.allTiles().count { it.isBonus })
        assertNull((state3.lastMoveEvent as LastMoveEvent.WordSubmitted).spawnedBonus)

        // 5-letter word -> BONUS_CHEESE
        val state5 = submitVerticalWord(wordLetters = listOf("B", "E", "E", "R", "E"), dict = dict)
        assertEquals(1, state5.allTiles().count { it.tileType == TileType.BONUS_CHEESE })
        assertEquals(TileType.BONUS_CHEESE, (state5.lastMoveEvent as LastMoveEvent.WordSubmitted).spawnedBonus)

        // 6-letter word -> BONUS_BERRY
        val state6 = submitVerticalWord(wordLetters = listOf("B", "Ü", "C", "H", "E", "R"), dict = dict)
        assertEquals(1, state6.allTiles().count { it.tileType == TileType.BONUS_BERRY })
        assertEquals(TileType.BONUS_BERRY, (state6.lastMoveEvent as LastMoveEvent.WordSubmitted).spawnedBonus)

        // 8-letter word (>= 7) -> BONUS_CRYSTAL
        val state8 = submitVerticalWord(
            wordLetters = listOf("K", "R", "I", "S", "T", "A", "L", "L"),
            col = 1, // odd column has height 8
            dict = dict
        )
        assertEquals(1, state8.allTiles().count { it.tileType == TileType.BONUS_CRYSTAL })
        assertEquals(TileType.BONUS_CRYSTAL, (state8.lastMoveEvent as LastMoveEvent.WordSubmitted).spawnedBonus)
    }

    private fun submitVerticalWord(
        wordLetters: List<String>,
        col: Int = 0,
        dict: DawgDictionaryRepository
    ): GameState {
        val engine = GameEngine(Random(100))
        val baseState = engine.newGame()
        val updatedBoard = baseState.board.mapIndexed { c, colTiles ->
            if (c != col) {
                colTiles
            } else {
                colTiles.mapIndexed { r, tile ->
                    if (r < wordLetters.size) {
                        val letter = wordLetters[r]
                        tile.copy(
                            letter = letter,
                            points = LetterConfig.pointsForLetter(letter),
                            tileType = TileType.NORMAL
                        )
                    } else {
                        tile
                    }
                }
            }
        }
        val path = wordLetters.indices.map { r -> BoardPosition(col, r) }
        val prepared = baseState.copy(board = updatedBoard, selectedPath = path)
        return engine.submitWord(prepared, dict)
    }

    private fun makeTiles(specs: List<Pair<String, TileType>>): List<Tile> =
        specs.mapIndexed { idx, (letter, type) ->
            Tile(
                id = idx.toLong() + 1L,
                letter = letter,
                points = LetterConfig.pointsForLetter(letter),
                tileType = type,
                col = 0,
                row = idx.coerceAtMost(BoardGeometry.columnHeight(0) - 1)
            )
        }
}
