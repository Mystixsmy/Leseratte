package de.leseratte.game.domain

import de.leseratte.game.data.dictionary.CompactDawg
import de.leseratte.game.data.dictionary.DawgDictionaryRepository
import de.leseratte.game.domain.engine.BoardGeometry
import de.leseratte.game.domain.engine.GameEngine
import de.leseratte.game.domain.engine.RottenTileEngine
import de.leseratte.game.domain.model.BoardPosition
import de.leseratte.game.domain.model.GameState
import de.leseratte.game.domain.model.GameStatus
import de.leseratte.game.domain.model.LastMoveEvent
import de.leseratte.game.domain.model.LetterConfig
import de.leseratte.game.domain.model.RatMood
import de.leseratte.game.domain.model.TileType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

class RottenTileEngineTest {

    private val testDict = DawgDictionaryRepository.fromPreloaded(
        CompactDawg.fromWords(listOf("TAG", "TOR", "RAT", "HAUS", "BEERE", "BÜCHER"))
    )

    @Test
    fun `spawn probability is noticeable from Level 1, rises monotonically with level, and stays 0 percent for 5 plus letters`() {
        // 5+ letters always 0% regardless of level
        for (level in 1..20) {
            assertEquals(0.0, RottenTileEngine.spawnProbability(5, level))
            assertEquals(0.0, RottenTileEngine.spawnProbability(6, level))
            assertEquals(0.0, RottenTileEngine.spawnProbability(9, level))
        }

        // 3-letter words: noticeable right at Level 1 (25%), rising steeply to cap (95%)
        assertEquals(0.25, RottenTileEngine.spawnProbability(3, 1), 1e-9)
        assertEquals(0.40, RottenTileEngine.spawnProbability(3, 2), 1e-9)
        assertEquals(0.55, RottenTileEngine.spawnProbability(3, 3), 1e-9)
        assertEquals(0.70, RottenTileEngine.spawnProbability(3, 4), 1e-9)
        assertEquals(0.85, RottenTileEngine.spawnProbability(3, 5), 1e-9)
        assertEquals(0.95, RottenTileEngine.spawnProbability(3, 6), 1e-9)
        assertEquals(0.95, RottenTileEngine.spawnProbability(3, 20), 1e-9)

        // 4-letter words: active from Level 1 (10%), rising monotonically to cap (70%)
        assertEquals(0.10, RottenTileEngine.spawnProbability(4, 1), 1e-9)
        assertEquals(0.20, RottenTileEngine.spawnProbability(4, 2), 1e-9)
        assertEquals(0.30, RottenTileEngine.spawnProbability(4, 3), 1e-9)
        assertEquals(0.50, RottenTileEngine.spawnProbability(4, 5), 1e-9)
        assertEquals(0.70, RottenTileEngine.spawnProbability(4, 7), 1e-9)
        assertEquals(0.70, RottenTileEngine.spawnProbability(4, 20), 1e-9)

        // Strict monotonic increase until cap & 3-letter always riskier than 4-letter
        for (level in 1..15) {
            assertTrue(
                RottenTileEngine.spawnProbability(3, level + 1) >= RottenTileEngine.spawnProbability(3, level)
            )
            assertTrue(
                RottenTileEngine.spawnProbability(4, level + 1) >= RottenTileEngine.spawnProbability(4, level)
            )
            assertTrue(
                RottenTileEngine.spawnProbability(3, level) > RottenTileEngine.spawnProbability(4, level)
            )
        }
    }

    @Test
    fun `rotten tile eats one tile downward per turn and destroys the tile directly underneath`() {
        val engine = GameEngine(Random(7))
        val initial = engine.newGame()

        // Put a 5-letter word "BEERE" in column 0 (rows 0..4) so no new rotten tile spawns.
        // Put a rotten tile in column 4 at row 3, with a known normal tile underneath at row 2.
        val victimId = initial.tileAt(4, 2)!!.id
        val rottenId = initial.tileAt(4, 3)!!.id

        val prepared = putLettersInColumn(initial, col = 0, startRow = 0, letters = listOf("B", "E", "E", "R", "E"))
            .withTileAt(BoardPosition(4, 3)) { it.copy(tileType = TileType.ROTTEN, isLastChance = false) }
            .copy(selectedPath = (0..4).map { BoardPosition(0, it) })

        val afterTurn = engine.submitWord(prepared, testDict)

        assertEquals(GameStatus.PLAYING, afterTurn.status)
        assertEquals(BoardGeometry.TOTAL_TILES, afterTurn.allTiles().size)

        // Victim tile at (4, 2) was destroyed and rotten tile moved from (4, 3) to (4, 2)
        assertNull(afterTurn.allTiles().find { it.id == victimId })
        val movedRotten = afterTurn.tileAt(4, 2)!!
        assertEquals(rottenId, movedRotten.id)
        assertTrue(movedRotten.isRotten)
        assertFalse(movedRotten.isLastChance)
    }

    @Test
    fun `including a rotten tile in a valid word rescues and removes it`() {
        val engine = GameEngine(Random(11))
        val initial = engine.newGame()

        val prepared = putLettersInColumn(initial, col = 0, startRow = 0, letters = listOf("B", "E", "E", "R", "E"))
            .withTileAt(BoardPosition(0, 2)) { it.copy(tileType = TileType.ROTTEN, isLastChance = false) }
            .copy(selectedPath = (0..4).map { BoardPosition(0, it) })

        val afterTurn = engine.submitWord(prepared, testDict)

        assertEquals(GameStatus.PLAYING, afterTurn.status)
        assertEquals(0, afterTurn.allTiles().count { it.isRotten })
        assertEquals(1, afterTurn.stats.rottenTilesCleared)
        val event = afterTurn.lastMoveEvent as LastMoveEvent.WordSubmitted
        assertEquals(1, event.clearedRottenCount)
    }

    @Test
    fun `last chance rule - reaching row 0 sets isLastChance and PANIC without immediate Game Over`() {
        val engine = GameEngine(Random(17))
        val initial = engine.newGame()

        // Rotten tile at (4, 1) -> eats (4, 0) during a 5-letter word in col 0 -> lands at (4, 0)
        val rottenId = initial.tileAt(4, 1)!!.id
        val prepared = putLettersInColumn(initial, col = 0, startRow = 0, letters = listOf("B", "E", "E", "R", "E"))
            .withTileAt(BoardPosition(4, 1)) { it.copy(tileType = TileType.ROTTEN, isLastChance = false) }
            .copy(selectedPath = (0..4).map { BoardPosition(0, it) })

        val afterFirstTurn = engine.submitWord(prepared, testDict)

        assertEquals(GameStatus.PLAYING, afterFirstTurn.status)
        assertEquals(RatMood.PANIC, afterFirstTurn.ratMood)

        val dangerTile = afterFirstTurn.tileAt(4, 0)!!
        assertEquals(rottenId, dangerTile.id)
        assertTrue(dangerTile.isRotten)
        assertTrue(dangerTile.isLastChance)
    }

    @Test
    fun `last chance rule - rescuing row 0 rotten tile on the very next turn averts Game Over`() {
        val engine = GameEngine(Random(23))
        val initial = engine.newGame()

        // Start with rotten tile already in Last Chance at (2, 0), forming word "BEERE" vertically in col 2
        val prepared = putLettersInColumn(initial, col = 2, startRow = 0, letters = listOf("B", "E", "E", "R", "E"))
            .withTileAt(BoardPosition(2, 0)) { it.copy(tileType = TileType.ROTTEN, isLastChance = true) }
            .copy(selectedPath = (0..4).map { BoardPosition(2, it) })

        val afterRescue = engine.submitWord(prepared, testDict)

        assertEquals(GameStatus.PLAYING, afterRescue.status)
        assertEquals(0, afterRescue.allTiles().count { it.isRotten })
        assertEquals(1, afterRescue.stats.rottenTilesCleared)
        assertTrue(afterRescue.ratMood != RatMood.PANIC && afterRescue.ratMood != RatMood.GAME_OVER)
    }

    @Test
    fun `last chance rule - ignoring row 0 rotten tile on the next turn triggers Game Over`() {
        val engine = GameEngine(Random(29))
        val initial = engine.newGame()

        // Rotten tile in Last Chance at (4, 0); player submits "BEERE" in col 0 instead of rescuing (4, 0)
        val prepared = putLettersInColumn(initial, col = 0, startRow = 0, letters = listOf("B", "E", "E", "R", "E"))
            .withTileAt(BoardPosition(4, 0)) { it.copy(tileType = TileType.ROTTEN, isLastChance = true) }
            .copy(selectedPath = (0..4).map { BoardPosition(0, it) })

        val afterIgnoredTurn = engine.submitWord(prepared, testDict)

        assertEquals(GameStatus.GAME_OVER, afterIgnoredTurn.status)
        assertEquals(RatMood.GAME_OVER, afterIgnoredTurn.ratMood)
        val event = afterIgnoredTurn.lastMoveEvent as LastMoveEvent.GameOver
        assertEquals(BoardPosition(4, 0), event.causePosition)
    }

    @Test
    fun `last chance rule - gravity dropping a rotten tile to row 0 enters Last Chance instead of instant Game Over`() {
        val engine = GameEngine(Random(31))
        val initial = engine.newGame()

        // Word "BEERE" across bottom of cols 0..4? Easier: col 0 rows 0..2 ("TAG") with rotten tile at (0, 3) -> wait:
        // If we remove (0, 0), (1, 0), (2, 0), (3, 0), (4, 0)? Wait: check adjacency!
        // (0,0)-(1,0)-(2,0)-(3,0)-(4,0) are ALL adjacent! (even col 0 row 0 -> odd col 1 row 0 -> even col 2 row 0 -> ...)
        val pathBottom = listOf(
            BoardPosition(0, 0),
            BoardPosition(1, 0),
            BoardPosition(2, 0),
            BoardPosition(3, 0),
            BoardPosition(4, 0)
        )
        assertTrue(BoardGeometry.isValidPath(pathBottom))

        val letters = listOf("B", "E", "E", "R", "E")
        var state = initial
        for (i in pathBottom.indices) {
            val pos = pathBottom[i]
            val l = letters[i]
            state = state.withTileAt(pos) {
                it.copy(letter = l, points = LetterConfig.pointsForLetter(l), tileType = TileType.NORMAL)
            }
        }
        // Place a rotten tile at (0, 1) (right above (0, 0) which will be removed)
        val rottenId = state.tileAt(0, 1)!!.id
        state = state
            .withTileAt(BoardPosition(0, 1)) { it.copy(tileType = TileType.ROTTEN, isLastChance = false) }
            .copy(selectedPath = pathBottom)

        val afterTurn = engine.submitWord(state, testDict)

        assertEquals(GameStatus.PLAYING, afterTurn.status)
        assertEquals(RatMood.PANIC, afterTurn.ratMood)
        val landed = afterTurn.tileAt(0, 0)!!
        assertEquals(rottenId, landed.id)
        assertTrue(landed.isRotten)
        assertTrue(landed.isLastChance)
    }

    private fun putLettersInColumn(
        state: GameState,
        col: Int,
        startRow: Int,
        letters: List<String>
    ): GameState {
        var result = state
        for (i in letters.indices) {
            val l = letters[i]
            result = result.withTileAt(BoardPosition(col, startRow + i)) {
                it.copy(letter = l, points = LetterConfig.pointsForLetter(l), tileType = TileType.NORMAL)
            }
        }
        return result
    }

    private fun GameState.withTileAt(
        pos: BoardPosition,
        transform: (de.leseratte.game.domain.model.Tile) -> de.leseratte.game.domain.model.Tile
    ): GameState {
        val newBoard = board.mapIndexed { c, colTiles ->
            if (c != pos.col) colTiles
            else colTiles.mapIndexed { r, tile ->
                if (r != pos.row) tile else transform(tile)
            }
        }
        return copy(board = newBoard)
    }
}
