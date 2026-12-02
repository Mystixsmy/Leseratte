package de.leseratte.game.domain

import de.leseratte.game.data.dictionary.CompactDawg
import de.leseratte.game.data.dictionary.DawgDictionaryRepository
import de.leseratte.game.domain.engine.BoardGeometry
import de.leseratte.game.domain.engine.GameEngine
import de.leseratte.game.domain.engine.RottenTileEngine
import de.leseratte.game.domain.model.BoardPosition
import de.leseratte.game.domain.model.GamePhase
import de.leseratte.game.domain.model.GameState
import de.leseratte.game.domain.model.GameStatus
import de.leseratte.game.domain.model.LastMoveEvent
import de.leseratte.game.domain.model.RatMood
import de.leseratte.game.domain.model.Tile
import de.leseratte.game.domain.model.TileType
import de.leseratte.game.domain.repository.GamePersistenceRepository
import de.leseratte.game.ui.viewmodel.GameUiEvent
import de.leseratte.game.ui.viewmodel.GameViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class RefreshMechanicTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `refresh rolls new letters for normal tiles and keeps uncrushed bonus tile types intact`() {
        val engine = GameEngine(Random(1234))
        val initial = engine.newGame()
            .withTileAt(BoardPosition(2, 2)) { it.copy(tileType = TileType.BONUS_CHEESE) }
            .withTileAt(BoardPosition(3, 3)) { it.copy(tileType = TileType.BONUS_BERRY) }
            .withTileAt(BoardPosition(4, 2)) { it.copy(tileType = TileType.BONUS_CRYSTAL) }

        assertTrue(initial.canRefresh)
        val refreshed = engine.refreshBoard(initial)

        assertEquals(GameStatus.PLAYING, refreshed.status)
        assertEquals(RatMood.SHUFFLING, refreshed.ratMood)
        assertEquals(1, refreshed.stats.refreshCount)
        assertEquals(BoardGeometry.TOTAL_TILES, refreshed.allTiles().size)
        assertEquals(BoardGeometry.TOTAL_TILES, refreshed.allTiles().map { it.id }.toSet().size)

        // Most normal tiles changed letters
        val changedCount = BoardGeometry.allPositions().count { pos ->
            initial.tileAt(pos)!!.letter != refreshed.tileAt(pos)!!.letter
        }
        assertTrue(changedCount >= 35, "Expected most tiles to receive new letters, got $changedCount")

        // Bonus tiles retain their bonus types
        assertEquals(TileType.BONUS_CHEESE, refreshed.tileAt(2, 2)!!.tileType)
        assertEquals(TileType.BONUS_BERRY, refreshed.tileAt(3, 3)!!.tileType)
        assertEquals(TileType.BONUS_CRYSTAL, refreshed.tileAt(4, 2)!!.tileType)
    }

    @Test
    fun `test 1 - single rotten tile on row r moves down by exactly 1 row to r-1 in same column`() {
        val engine = GameEngine(Random(5678))
        val initial = engine.newGame()
            .withTileAt(BoardPosition(5, 3)) {
                it.copy(letter = "M", points = 3, tileType = TileType.ROTTEN, isLastChance = false)
            }

        val rottenBefore = initial.tileAt(5, 3)!!
        assertTrue(engine.canRefresh(initial))

        val refreshed = engine.refreshBoard(initial)

        assertEquals(GameStatus.PLAYING, refreshed.status)
        val movedTile = refreshed.tileAt(5, 2)!!
        assertTrue(movedTile.isRotten, "Expected rotten tile to move from (5,3) to (5,2)")
        assertEquals(rottenBefore.id, movedTile.id)
        assertEquals("M", movedTile.letter)
        assertEquals(5, movedTile.col)
        assertEquals(2, movedTile.row)
        assertFalse(movedTile.isLastChance)

        // Old position (5, 3) is no longer occupied by the moved rotten tile (and IDs stay unique)
        assertNotEquals(rottenBefore.id, refreshed.tileAt(5, 3)!!.id)
        assertEquals(BoardGeometry.TOTAL_TILES, refreshed.allTiles().map { it.id }.toSet().size)
    }

    @Test
    fun `test 2 - two stacked rotten tiles in same column both drop by 1 row without overwriting each other`() {
        val engine = GameEngine(Random(2468))
        // Test in both an even 7-height column (col 2: rows 2 & 3) and an odd 8-height column (col 1: rows 2 & 3)
        val initial = engine.newGame()
            .withTileAt(BoardPosition(2, 2)) {
                it.copy(letter = "A", points = 1, tileType = TileType.ROTTEN, isLastChance = false)
            }
            .withTileAt(BoardPosition(2, 3)) {
                it.copy(letter = "B", points = 3, tileType = TileType.ROTTEN, isLastChance = false)
            }
            .withTileAt(BoardPosition(1, 2)) {
                it.copy(letter = "C", points = 4, tileType = TileType.ROTTEN, isLastChance = false)
            }
            .withTileAt(BoardPosition(1, 3)) {
                it.copy(letter = "D", points = 1, tileType = TileType.ROTTEN, isLastChance = false)
            }

        val col2Lower = initial.tileAt(2, 2)!!
        val col2Upper = initial.tileAt(2, 3)!!
        val col1Lower = initial.tileAt(1, 2)!!
        val col1Upper = initial.tileAt(1, 3)!!

        val refreshed = engine.refreshBoard(initial)

        // Even column (height 7): (2,2) -> (2,1), (2,3) -> (2,2)
        assertEquals(col2Lower.id, refreshed.tileAt(2, 1)!!.id)
        assertTrue(refreshed.tileAt(2, 1)!!.isRotten)
        assertEquals("A", refreshed.tileAt(2, 1)!!.letter)

        assertEquals(col2Upper.id, refreshed.tileAt(2, 2)!!.id)
        assertTrue(refreshed.tileAt(2, 2)!!.isRotten)
        assertEquals("B", refreshed.tileAt(2, 2)!!.letter)

        // Odd column (height 8): (1,2) -> (1,1), (1,3) -> (1,2)
        assertEquals(col1Lower.id, refreshed.tileAt(1, 1)!!.id)
        assertTrue(refreshed.tileAt(1, 1)!!.isRotten)
        assertEquals("C", refreshed.tileAt(1, 1)!!.letter)

        assertEquals(col1Upper.id, refreshed.tileAt(1, 2)!!.id)
        assertTrue(refreshed.tileAt(1, 2)!!.isRotten)
        assertEquals("D", refreshed.tileAt(1, 2)!!.letter)

        // All 52 tiles retain unique IDs
        assertEquals(BoardGeometry.TOTAL_TILES, refreshed.allTiles().map { it.id }.toSet().size)
    }

    @Test
    fun `test 3 - rotten tile on penultimate row drops to bottom row, activates Last Chance (no Game Over), and sets canRefresh false`() =
        runTest(testDispatcher) {
            val engine = GameEngine(Random(3333))
            // Row 1 is the second-to-bottom row; row 0 is the bottom row.
            val initial = engine.newGame()
                .withTileAt(BoardPosition(3, 1)) {
                    it.copy(letter = "R", points = 1, tileType = TileType.ROTTEN, isLastChance = false)
                }

            val rottenBefore = initial.tileAt(3, 1)!!
            assertTrue(engine.canRefresh(initial))

            val refreshed = engine.refreshBoard(initial)

            // No immediate Game Over!
            assertEquals(GameStatus.PLAYING, refreshed.status)
            assertEquals(GamePhase.PLAYING, refreshed.phase)

            // Landed on bottom row (3, 0) with Last Chance & PANIC mood
            val landed = refreshed.tileAt(3, 0)!!
            assertTrue(landed.isRotten)
            assertTrue(landed.isLastChance, "Expected Last Chance warning on bottom row")
            assertEquals(rottenBefore.id, landed.id)
            assertEquals(RatMood.PANIC, refreshed.ratMood)

            // canRefresh is immediately false until the bottom rotten tile is removed
            assertFalse(refreshed.canRefresh)
            assertFalse(engine.canRefresh(refreshed))

            // Verify ViewModel reflects canRefresh transition and emits LastChanceWarning
            val dict = DawgDictionaryRepository.fromPreloaded(CompactDawg.fromWords(listOf("HAUS", "TAG")))
            val vm = GameViewModel(
                dictionaryRepository = dict,
                persistenceRepository = InMemoryPersistence(initial),
                gameEngine = GameEngine(Random(3333))
            )
            advanceUntilIdle()

            val events = mutableListOf<GameUiEvent>()
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.events.collect { events.add(it) }
            }

            assertTrue(vm.uiState.value.canRefresh)
            vm.onRefreshBoard()
            advanceUntilIdle()

            assertFalse(vm.uiState.value.canRefresh)
            assertTrue(vm.uiState.value.hasLastChanceDanger)
            assertEquals(RatMood.PANIC, vm.uiState.value.ratMood)
            assertTrue(events.any { it is GameUiEvent.LastChanceWarning })
            job.cancel()
        }

    @Test
    fun `test 4 - rotten tile already on bottom row sets canRefresh false and refreshBoard guard leaves board unchanged`() =
        runTest(testDispatcher) {
            // Check both even (col 0, height 7) and odd (col 3, height 8) columns
            for (col in listOf(0, 3)) {
                val engine = GameEngine(Random(4444 + col))
                val blocked = engine.newGame()
                    .withTileAt(BoardPosition(col, 0)) {
                        it.copy(tileType = TileType.ROTTEN, isLastChance = true)
                    }

                assertFalse(blocked.canRefresh, "Expected canRefresh == false with bottom rotten tile in col $col")
                assertFalse(engine.canRefresh(blocked))

                val afterAttempt = engine.refreshBoard(blocked)
                assertEquals(blocked, afterAttempt, "Guard must return state completely unchanged")
                assertEquals(0, afterAttempt.stats.refreshCount)
                assertEquals(GameStatus.PLAYING, afterAttempt.status)
            }

            // Also blocked in GAME_OVER_ANIMATING and GAME_OVER phases
            val engine = GameEngine(Random(4499))
            val animating = engine.newGame().copy(phase = GamePhase.GAME_OVER_ANIMATING)
            assertFalse(animating.canRefresh)
            assertEquals(animating, engine.refreshBoard(animating))

            val gameOver = engine.newGame().copy(status = GameStatus.GAME_OVER, phase = GamePhase.GAME_OVER)
            assertFalse(gameOver.canRefresh)
            assertEquals(gameOver, engine.refreshBoard(gameOver))

            // ViewModel guard leaves board untouched and shows non-blocking hint
            val blockedState = engine.newGame()
                .withTileAt(BoardPosition(1, 0)) { it.copy(tileType = TileType.ROTTEN, isLastChance = true) }
            val dict = DawgDictionaryRepository.fromPreloaded(CompactDawg.fromWords(listOf("HAUS")))
            val vm = GameViewModel(
                dictionaryRepository = dict,
                persistenceRepository = InMemoryPersistence(blockedState),
                gameEngine = GameEngine(Random(4499))
            )
            advanceUntilIdle()

            val boardBefore = vm.uiState.value.board
            assertFalse(vm.uiState.value.canRefresh)
            vm.onRefreshBoard()
            advanceUntilIdle()

            assertEquals(boardBefore, vm.uiState.value.board)
            assertEquals(0, vm.uiState.value.stats.refreshCount)
            assertEquals("Schimmelstein unten erst entfernen!", vm.uiState.value.feedbackMessage)
        }

    @Test
    fun `test 5 - newly spawned rotten tiles from refresh never land on the bottom row and stay in upper rows`() {
        for (seed in 1..30) {
            val engineLow = GameEngine(Random(seed))
            val stateLow = engineLow.newGame().copy(level = 2)
            val refreshedLow = engineLow.refreshBoard(stateLow)

            val newRottenLow = refreshedLow.allTiles().filter { it.isRotten }
            assertEquals(2, newRottenLow.size, "Seed $seed: expected 2 rotten tiles at level 2")
            assertTrue(
                newRottenLow.all { it.row >= RottenTileEngine.SAFE_SPAWN_MIN_ROW && it.row > 0 && !it.isLastChance },
                "Seed $seed: newly spawned rotten tile appeared in forbidden lower row: $newRottenLow"
            )
            assertEquals(
                2,
                (refreshedLow.lastMoveEvent as LastMoveEvent.BoardRefreshed).addedRottenCount
            )

            val engineHigh = GameEngine(Random(seed + 1000))
            val stateHigh = engineHigh.newGame().copy(level = 4)
            val refreshedHigh = engineHigh.refreshBoard(stateHigh)

            val newRottenHigh = refreshedHigh.allTiles().filter { it.isRotten }
            assertEquals(3, newRottenHigh.size, "Seed $seed: expected 3 rotten tiles at level 4")
            assertTrue(
                newRottenHigh.all { it.row >= RottenTileEngine.SAFE_SPAWN_MIN_ROW && it.row > 0 && !it.isLastChance },
                "Seed $seed: newly spawned rotten tile appeared in forbidden lower row: $newRottenHigh"
            )
            assertEquals(
                3,
                (refreshedHigh.lastMoveEvent as LastMoveEvent.BoardRefreshed).addedRottenCount
            )
        }
    }

    @Test
    fun `refresh clears active selection when allowed`() {
        val engine = GameEngine(Random(99))
        val playing = engine.newGame().copy(selectedPath = listOf(BoardPosition(0, 0), BoardPosition(0, 1)))
        val refreshed = engine.refreshBoard(playing)
        assertTrue(refreshed.selectedPath.isEmpty())
        assertNotEquals(playing.board, refreshed.board)
    }

    private fun GameState.withTileAt(
        pos: BoardPosition,
        transform: (Tile) -> Tile
    ): GameState {
        val newBoard = board.mapIndexed { c, colTiles ->
            if (c != pos.col) colTiles
            else colTiles.mapIndexed { r, tile ->
                if (r != pos.row) tile else transform(tile)
            }
        }
        return copy(board = newBoard)
    }

    private class InMemoryPersistence(
        private var savedState: GameState? = null
    ) : GamePersistenceRepository {
        private var highScore = savedState?.highScore ?: 0
        private var soundEnabled = true

        override suspend fun saveGameState(state: GameState) {
            savedState = state
            highScore = maxOf(highScore, state.highScore, state.score)
        }

        override suspend fun loadGameState(): GameState? = savedState
        override suspend fun saveHighScore(highScore: Int) {
            this.highScore = maxOf(this.highScore, highScore)
        }

        override suspend fun loadHighScore(): Int = highScore
        override suspend fun saveSoundEnabled(enabled: Boolean) {
            soundEnabled = enabled
        }

        override suspend fun loadSoundEnabled(): Boolean = soundEnabled
        override suspend fun clearSavedGame() {
            savedState = null
        }
    }
}
