package de.leseratte.game.ui.sound

import de.leseratte.game.data.dictionary.CompactDawg
import de.leseratte.game.data.dictionary.DawgDictionaryRepository
import de.leseratte.game.domain.engine.GameEngine
import de.leseratte.game.domain.model.BoardPosition
import de.leseratte.game.domain.model.GamePhase
import de.leseratte.game.domain.model.GameState
import de.leseratte.game.domain.model.LetterConfig
import de.leseratte.game.domain.model.Tile
import de.leseratte.game.domain.model.TileType
import de.leseratte.game.domain.repository.GamePersistenceRepository
import de.leseratte.game.ui.viewmodel.GameViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class GameSoundSystemTest {

    private val testDispatcher = StandardTestDispatcher()

    private val testDict = DawgDictionaryRepository.fromPreloaded(
        CompactDawg.fromWords(listOf("TAG", "HAUS", "BEERE", "FABEL"))
    )

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `SoundManager pitch progression rises by 0_05 per letter and caps at 1_6`() {
        assertEquals(1.00f, SoundManager.computeTileSelectRate(1), 1e-5f)
        assertEquals(1.05f, SoundManager.computeTileSelectRate(2), 1e-5f)
        assertEquals(1.10f, SoundManager.computeTileSelectRate(3), 1e-5f)
        assertEquals(1.25f, SoundManager.computeTileSelectRate(6), 1e-5f)
        assertEquals(1.60f, SoundManager.computeTileSelectRate(13), 1e-5f)
        assertEquals(1.60f, SoundManager.computeTileSelectRate(20), 1e-5f)
        assertEquals(1.00f, SoundManager.computeTileSelectRate(0), 1e-5f)
    }

    @Test
    fun `tile selection passes rising chainLength, plays deselect on trim, and resets to 1 on non-neighbor switch`() =
        runTest(testDispatcher) {
            val engine = GameEngine(Random(11))
            val saved = putLettersInColumn(engine.newGame(), col = 0, startRow = 0, letters = listOf("F", "A", "B", "E", "L"))
                .withTileAt(BoardPosition(5, 5)) { it.copy(letter = "K", points = LetterConfig.pointsForLetter("K")) }

            val sound = FakeGameSoundPlayer()
            val vm = GameViewModel(
                dictionaryRepository = testDict,
                persistenceRepository = FakePersistence(saved),
                gameEngine = GameEngine(Random(11)),
                soundPlayer = sound
            )
            advanceUntilIdle()

            // Single tile -> non-neighbor switch resets chainLength back to 1
            vm.onTileTapped(BoardPosition(0, 0)) // chain = 1
            vm.onTileTapped(BoardPosition(5, 5)) // non-neighbor switch -> chain = 1
            assertEquals(listOf(1, 1), sound.tileSelectChains)
            assertEquals(0, sound.tileDeselectCount)

            // Switch back to (0, 0) and build "FABEL" -> chainLength rises 1, 2, 3, 4, 5
            sound.clear()
            (0..4).forEach { r -> vm.onTileTapped(BoardPosition(0, r)) }
            assertEquals(listOf(1, 2, 3, 4, 5), sound.tileSelectChains)
            assertEquals(0, sound.tileDeselectCount)

            // Tap earlier tile (0, 1) to trim "FABEL" -> "FA" -> plays deselect
            vm.onTileTapped(BoardPosition(0, 1))
            assertEquals(1, sound.tileDeselectCount)

            // Tap last tile (0, 1) to deselect -> plays deselect again
            vm.onTileTapped(BoardPosition(0, 1))
            assertEquals(2, sound.tileDeselectCount)
        }

    @Test
    fun `word submission triggers valid, bonus, and invalid sounds appropriately`() =
        runTest(testDispatcher) {
            val engine = GameEngine(Random(22))
            val board = putLettersInColumn(engine.newGame(), col = 0, startRow = 0, letters = listOf("H", "A", "U", "S"))
                .let { putLettersInColumn(it, col = 2, startRow = 0, letters = listOf("B", "E", "E", "R", "E")) }
                .let { putLettersInColumn(it, col = 4, startRow = 0, letters = listOf("H", "A", "U", "S")) }
                .withTileAt(BoardPosition(4, 0)) { it.copy(tileType = TileType.BONUS_CHEESE) }

            val sound = FakeGameSoundPlayer()
            val vm = GameViewModel(
                dictionaryRepository = testDict,
                persistenceRepository = FakePersistence(board),
                gameEngine = GameEngine(Random(22)),
                soundPlayer = sound
            )
            advanceUntilIdle()

            // 1. Invalid word (2 letters "HA") -> playWordInvalid
            vm.onTileTapped(BoardPosition(0, 0))
            vm.onTileTapped(BoardPosition(0, 1))
            vm.onSubmitWord()
            testScheduler.runCurrent()
            assertEquals(1, sound.wordInvalidCount)
            assertEquals(0, sound.wordValidCount)
            assertEquals(0, sound.wordBonusCount)

            // 2. Normal 4-letter word ("HAUS" in col 0) -> playWordValid
            vm.onTileTapped(BoardPosition(0, 2))
            vm.onTileTapped(BoardPosition(0, 3))
            vm.onSubmitWord()
            testScheduler.runCurrent()
            assertEquals(1, sound.wordValidCount)
            assertEquals(0, sound.wordBonusCount)

            // 3. Long 5-letter word ("BEERE" in col 2) -> playWordBonus
            (0..4).forEach { r -> vm.onTileTapped(BoardPosition(2, r)) }
            vm.onSubmitWord()
            testScheduler.runCurrent()
            assertEquals(1, sound.wordValidCount)
            assertEquals(1, sound.wordBonusCount)

            // 4. 4-letter word using BONUS_CHEESE ("HAUS" in col 4) -> playWordBonus
            (0..3).forEach { r -> vm.onTileTapped(BoardPosition(4, r)) }
            vm.onSubmitWord()
            testScheduler.runCurrent()
            assertEquals(1, sound.wordValidCount)
            assertEquals(2, sound.wordBonusCount)
        }

    @Test
    fun `level-up plays once after delay, refresh plays refresh sound, and game over plays once on wave start`() =
        runTest(testDispatcher) {
            val engine = GameEngine(Random(33))
            // Score 160 in Level 1 (Level 2 threshold = 180). Submitting "HAUS" (+31) crosses to Level 2!
            val nearLevel2 = putLettersInColumn(engine.newGame(), col = 0, startRow = 0, letters = listOf("H", "A", "U", "S"))
                .copy(score = 160, level = 1)

            val sound = FakeGameSoundPlayer()
            val vm = GameViewModel(
                dictionaryRepository = testDict,
                persistenceRepository = FakePersistence(nearLevel2),
                gameEngine = GameEngine(Random(33)),
                soundPlayer = sound,
                levelUpSoundDelayMs = 200L
            )
            advanceUntilIdle()

            // Submit "HAUS" -> triggers Level 2
            (0..3).forEach { r -> vm.onTileTapped(BoardPosition(0, r)) }
            vm.onSubmitWord()
            testScheduler.runCurrent()

            // Level-up sound is delayed by ~200 ms so it does not overlap the word chime
            assertEquals(1, sound.wordValidCount)
            assertEquals(0, sound.levelUpCount)

            advanceTimeBy(150L)
            testScheduler.runCurrent()
            assertEquals(0, sound.levelUpCount)

            advanceTimeBy(60L)
            testScheduler.runCurrent()
            assertEquals(1, sound.levelUpCount)

            // Board refresh plays refresh sound once
            vm.onRefreshBoard()
            testScheduler.runCurrent()
            assertEquals(1, sound.boardRefreshCount)

            // Trigger Game Over -> plays gameOver exactly once at start of GAME_OVER_ANIMATING
            val gameOverSetup = putLettersInColumn(engine.newGame(), col = 0, startRow = 0, letters = listOf("B", "E", "E", "R", "E"))
                .withTileAt(BoardPosition(4, 0)) { it.copy(tileType = TileType.ROTTEN, isLastChance = true) }
            val sound2 = FakeGameSoundPlayer()
            val vm2 = GameViewModel(
                dictionaryRepository = testDict,
                persistenceRepository = FakePersistence(gameOverSetup),
                gameEngine = GameEngine(Random(34)),
                soundPlayer = sound2,
                gameOverWaveDurationMs = 1_800L,
                gameOverPostWavePauseMs = 350L
            )
            advanceUntilIdle()

            (0..4).forEach { r -> vm2.onTileTapped(BoardPosition(0, r)) }
            vm2.onSubmitWord()
            testScheduler.runCurrent()

            assertEquals(GamePhase.GAME_OVER_ANIMATING, vm2.uiState.value.phase)
            assertEquals(1, sound2.gameOverCount)

            // Completing the wave does NOT replay game over sound a second time
            advanceUntilIdle()
            assertEquals(GamePhase.GAME_OVER, vm2.uiState.value.phase)
            assertEquals(1, sound2.gameOverCount)
        }

    @Test
    fun `muted state suppresses all sounds across every action and persists setting`() =
        runTest(testDispatcher) {
            val engine = GameEngine(Random(44))
            val saved = putLettersInColumn(engine.newGame(), col = 0, startRow = 0, letters = listOf("B", "E", "E", "R", "E"))
                .withTileAt(BoardPosition(4, 0)) { it.copy(tileType = TileType.ROTTEN, isLastChance = true) }
                .copy(score = 160, level = 1)
            val persistence = FakePersistence(saved, initialSoundEnabled = true)
            val sound = FakeGameSoundPlayer()

            val vm = GameViewModel(
                dictionaryRepository = testDict,
                persistenceRepository = persistence,
                gameEngine = GameEngine(Random(44)),
                soundPlayer = sound,
                levelUpSoundDelayMs = 200L
            )
            advanceUntilIdle()

            // Mute sound
            vm.onToggleSound()
            advanceUntilIdle()
            assertTrue(!vm.uiState.value.isSoundEnabled)
            assertTrue(!persistence.soundEnabled)

            // Exercise every sound-producing action while muted
            vm.onTileTapped(BoardPosition(0, 0))
            vm.onTileTapped(BoardPosition(0, 1))
            vm.onSubmitWord() // invalid
            vm.onTileTapped(BoardPosition(0, 1)) // deselect
            vm.onClearSelection()
            vm.onRefreshBoard()
            (0..4).forEach { r -> vm.onTileTapped(BoardPosition(0, r)) }
            vm.onSubmitWord() // triggers Game Over (if valid) or invalid
            advanceUntilIdle()

            assertEquals(0, sound.totalCalls(), "Expected zero sounds while muted, got ${sound.totalCalls()}")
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

    private class FakeGameSoundPlayer : GameSoundPlayer {
        val tileSelectChains = mutableListOf<Int>()
        var tileDeselectCount = 0
        var wordValidCount = 0
        var wordBonusCount = 0
        var wordInvalidCount = 0
        var levelUpCount = 0
        var boardRefreshCount = 0
        var gameOverCount = 0
        var released = false

        override fun playTileSelect(chainLength: Int) {
            tileSelectChains.add(chainLength)
        }

        override fun playTileDeselect() {
            tileDeselectCount++
        }

        override fun playWordValid() {
            wordValidCount++
        }

        override fun playWordBonus() {
            wordBonusCount++
        }

        override fun playWordInvalid() {
            wordInvalidCount++
        }

        override fun playLevelUp() {
            levelUpCount++
        }

        override fun playBoardRefresh() {
            boardRefreshCount++
        }

        override fun playGameOver() {
            gameOverCount++
        }

        override fun release() {
            released = true
        }

        fun clear() {
            tileSelectChains.clear()
            tileDeselectCount = 0
            wordValidCount = 0
            wordBonusCount = 0
            wordInvalidCount = 0
            levelUpCount = 0
            boardRefreshCount = 0
            gameOverCount = 0
        }

        fun totalCalls(): Int =
            tileSelectChains.size + tileDeselectCount + wordValidCount + wordBonusCount +
                wordInvalidCount + levelUpCount + boardRefreshCount + gameOverCount
    }

    private class FakePersistence(
        var savedState: GameState? = null,
        initialSoundEnabled: Boolean = true
    ) : GamePersistenceRepository {
        var highScore: Int = savedState?.highScore ?: 0
        var soundEnabled: Boolean = initialSoundEnabled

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
