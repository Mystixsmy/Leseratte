package de.leseratte.game.domain

import de.leseratte.game.data.dictionary.CompactDawg
import de.leseratte.game.data.dictionary.DawgDictionaryRepository
import de.leseratte.game.domain.engine.GameEngine
import de.leseratte.game.domain.model.BoardPosition
import de.leseratte.game.domain.model.GameBalancing
import de.leseratte.game.domain.model.GameState
import de.leseratte.game.domain.model.HintResult
import de.leseratte.game.domain.model.LetterConfig
import de.leseratte.game.domain.model.Tile
import de.leseratte.game.domain.model.TileType
import de.leseratte.game.domain.repository.GamePersistenceRepository
import de.leseratte.game.ui.viewmodel.GameViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class HintLimitTest {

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
    fun `balancing grants +1 hint every 2nd level after start and never exceeds max of 3`() {
        assertEquals(3, GameBalancing.INITIAL_HINTS)
        assertEquals(3, GameBalancing.MAX_HINTS)

        // Single-level transitions: Level 1->2 (+0), 2->3 (+1), 3->4 (+0), 4->5 (+1), 5->6 (+0), 6->7 (+1)
        assertEquals(0, GameBalancing.hintsEarnedBetweenLevels(1, 2))
        assertEquals(1, GameBalancing.hintsEarnedBetweenLevels(2, 3))
        assertEquals(0, GameBalancing.hintsEarnedBetweenLevels(3, 4))
        assertEquals(1, GameBalancing.hintsEarnedBetweenLevels(4, 5))
        assertEquals(0, GameBalancing.hintsEarnedBetweenLevels(5, 6))
        assertEquals(1, GameBalancing.hintsEarnedBetweenLevels(6, 7))

        // Multi-level jump (1 -> 5 crosses Level 3 and Level 5 = +2)
        assertEquals(2, GameBalancing.hintsEarnedBetweenLevels(1, 5))

        // Cap at MAX_HINTS (3): never exceeds 3 even when starting full or jumping multiple levels
        assertEquals(3, GameBalancing.applyHintRefill(currentHints = 3, previousLevel = 2, newLevel = 3))
        assertEquals(3, GameBalancing.applyHintRefill(currentHints = 2, previousLevel = 1, newLevel = 5))
        assertEquals(2, GameBalancing.applyHintRefill(currentHints = 0, previousLevel = 1, newLevel = 5))
        assertEquals(1, GameBalancing.applyHintRefill(currentHints = 0, previousLevel = 2, newLevel = 3))

        // Next refill level calculation
        assertEquals(3, GameBalancing.nextHintRefillLevel(1))
        assertEquals(3, GameBalancing.nextHintRefillLevel(2))
        assertEquals(5, GameBalancing.nextHintRefillLevel(3))
        assertEquals(5, GameBalancing.nextHintRefillLevel(4))
        assertEquals(7, GameBalancing.nextHintRefillLevel(5))
    }

    @Test
    fun `hints start at 3, decrement on use, ignore duplicate or deadlocked board, and block at 0`() {
        val dict = DawgDictionaryRepository.fromPreloaded(
            CompactDawg.fromWords(listOf("HAUS", "TAG"))
        )
        val engine = GameEngine(Random(42))
        val boardWithWord = putLettersInColumn(
            state = engine.newGame(),
            col = 0,
            startRow = 0,
            letters = listOf("H", "A", "U", "S")
        )

        assertEquals(3, boardWithWord.hintsRemaining)
        assertTrue(boardWithWord.canUseHint)

        // 1st hint -> 2 left
        val first = engine.requestHint(boardWithWord, dict) as HintResult.Applied
        assertEquals(2, first.state.hintsRemaining)
        assertTrue(first.state.selectedPath.isNotEmpty())

        // Requesting again while exact same hint is already highlighted does NOT spend another hint
        assertEquals(HintResult.AlreadyHighlighted, engine.requestHint(first.state, dict))

        // Clear selection and use remaining 2 hints -> 1 -> 0
        val second = engine.requestHint(engine.clearSelection(first.state), dict) as HintResult.Applied
        assertEquals(1, second.state.hintsRemaining)

        val third = engine.requestHint(engine.clearSelection(second.state), dict) as HintResult.Applied
        assertEquals(0, third.state.hintsRemaining)
        assertFalse(third.state.canUseHint)

        // 4th attempt is blocked
        assertEquals(HintResult.NoHintsRemaining, engine.requestHint(engine.clearSelection(third.state), dict))

        // Deadlocked board (empty dict) does NOT consume a hint
        val emptyDict = DawgDictionaryRepository.fromPreloaded(CompactDawg.fromWords(emptyList()))
        assertEquals(HintResult.NoWordAvailable, engine.requestHint(boardWithWord, emptyDict))
    }

    @Test
    fun `leveling up to level 2 gives +0 hints, level 3 gives +1 hint capped at 3, and new game resets to 3`() =
        runTest(testDispatcher) {
            val dict = DawgDictionaryRepository.fromPreloaded(
                CompactDawg.fromWords(listOf("HAUS", "BAUM", "TAG"))
            )
            val engine = GameEngine(Random(101))

            // Start in Level 1 with 1 hint left, score 160 -> "HAUS" (+31 = 191) reaches Level 2 (+0 hints)
            val nearLevel2 = putLettersInColumn(engine.newGame(), col = 0, startRow = 0, letters = listOf("H", "A", "U", "S"))
                .copy(score = 160, level = 1, hintsRemaining = 1)

            val afterLevel2 = engine.submitWord(
                state = nearLevel2.copy(selectedPath = (0..3).map { BoardPosition(0, it) }),
                dictionary = dict
            )
            assertEquals(2, afterLevel2.level)
            assertEquals(1, afterLevel2.hintsRemaining, "Level 2 should not refill hints yet")

            // Level 2 -> Level 3 (threshold 420): score 400 + "HAUS" (+31 = 431) -> +1 hint (1 -> 2)!
            val nearLevel3 = putLettersInColumn(afterLevel2, col = 0, startRow = 0, letters = listOf("H", "A", "U", "S"))
                .copy(score = 400, level = 2, hintsRemaining = 1)
            val afterLevel3 = engine.submitWord(
                state = nearLevel3.copy(selectedPath = (0..3).map { BoardPosition(0, it) }),
                dictionary = dict
            )
            assertEquals(3, afterLevel3.level)
            assertEquals(2, afterLevel3.hintsRemaining, "Level 3 (2nd level after start) should grant +1 hint")

            // Already at max (3 hints) entering Level 3 -> stays strictly capped at 3!
            val fullAtLevel2 = nearLevel3.copy(hintsRemaining = 3)
            val fullAtLevel3 = engine.submitWord(
                state = fullAtLevel2.copy(selectedPath = (0..3).map { BoardPosition(0, it) }),
                dictionary = dict
            )
            assertEquals(3, fullAtLevel3.level)
            assertEquals(3, fullAtLevel3.hintsRemaining, "Hints must never exceed MAX_HINTS (3)")

            // ViewModel flow: 0 hints disables canUseHint, shows refill hint, and onNewGame resets to 3
            val zeroHintState = nearLevel2.copy(hintsRemaining = 0)
            val vm = GameViewModel(
                dictionaryRepository = dict,
                persistenceRepository = InMemoryPersistence(zeroHintState),
                gameEngine = GameEngine(Random(101))
            )
            advanceUntilIdle()

            assertEquals(0, vm.uiState.value.hintsRemaining)
            assertFalse(vm.uiState.value.canUseHint)

            vm.onHintRequested()
            advanceUntilIdle()
            assertEquals(0, vm.uiState.value.hintsRemaining)
            assertTrue(vm.uiState.value.feedbackMessage!!.contains("Level 3"))

            vm.onNewGame()
            advanceUntilIdle()
            assertEquals(3, vm.uiState.value.hintsRemaining)
            assertTrue(vm.uiState.value.canUseHint)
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
