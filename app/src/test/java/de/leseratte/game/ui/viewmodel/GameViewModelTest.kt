package de.leseratte.game.ui.viewmodel

import de.leseratte.game.data.dictionary.CompactDawg
import de.leseratte.game.data.dictionary.DawgDictionaryRepository
import de.leseratte.game.domain.engine.GameEngine
import de.leseratte.game.domain.model.BoardPosition
import de.leseratte.game.domain.model.GamePhase
import de.leseratte.game.domain.model.GameState
import de.leseratte.game.domain.model.GameStatus
import de.leseratte.game.domain.model.InvalidWordReason
import de.leseratte.game.domain.model.LetterConfig
import de.leseratte.game.domain.model.RatMood
import de.leseratte.game.domain.model.Tile
import de.leseratte.game.domain.model.TileType
import de.leseratte.game.domain.repository.GamePersistenceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class GameViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val testDict = DawgDictionaryRepository.fromPreloaded(
        CompactDawg.fromWords(listOf("TAG", "RAT", "HAUS", "KÄSE", "BEERE", "BÜCHER", "QUALM", "FABEL", "FABELN"))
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
    fun `restores saved game state including bonus tiles and Last Chance PANIC mood on startup`() =
        runTest(testDispatcher) {
            val engine = GameEngine(Random(10))
            val saved = engine.newGame(highScore = 750)
                .copy(score = 320, level = 1)
                .withTileAt(BoardPosition(2, 0)) { it.copy(tileType = TileType.ROTTEN, isLastChance = true) }
                .withTileAt(BoardPosition(1, 5)) { it.copy(tileType = TileType.BONUS_CHEESE) }

            val persistence = FakeGamePersistenceRepository(initialSavedState = saved, initialHighScore = 750)
            val vm = GameViewModel(
                dictionaryRepository = testDict,
                persistenceRepository = persistence,
                gameEngine = GameEngine(Random(10))
            )

            advanceUntilIdle()

            val ui = vm.uiState.value
            assertFalse(ui.isLoading)
            assertEquals(320, ui.score)
            assertEquals(750, ui.highScore)
            assertEquals(RatMood.PANIC, ui.ratMood)
            assertTrue(ui.hasLastChanceDanger)
            assertEquals(TileType.BONUS_CHEESE, ui.board[1][5].tileType)
            assertTrue(ui.board[2][0].isLastChance)
        }

    @Test
    fun `live validation computes word, bonus multiplier preview, and drag backtracking accurately`() =
        runTest(testDispatcher) {
            val engine = GameEngine(Random(20))
            // Place "BEERE" vertically in col 0 (rows 0..4) with Cheese (x1.5) + Berry (x2.0) => x3.0 bonus!
            // Base points: B(3)+E(1)+E(1)+R(1)+E(1) = 7; scale=5; M(5)=1.6; Bonus=3.0 => floor(7 * 5 * 1.6 * 3.0) = 168
            val saved = putLettersInColumn(engine.newGame(), col = 0, startRow = 0, letters = listOf("B", "E", "E", "R", "E"))
                .withTileAt(BoardPosition(0, 0)) { it.copy(tileType = TileType.BONUS_CHEESE) }
                .withTileAt(BoardPosition(0, 2)) { it.copy(tileType = TileType.BONUS_BERRY) }

            val persistence = FakeGamePersistenceRepository(initialSavedState = saved)
            val vm = GameViewModel(
                dictionaryRepository = testDict,
                persistenceRepository = persistence,
                gameEngine = GameEngine(Random(20))
            )
            advanceUntilIdle()

            // Tap/drag step by step
            vm.onTileDragEnter(BoardPosition(0, 0))
            assertEquals("B", vm.uiState.value.currentWord)
            assertFalse(vm.uiState.value.isCurrentWordValid)
            assertEquals(InvalidWordReason.TOO_SHORT, vm.uiState.value.invalidWordReason)

            vm.onTileDragEnter(BoardPosition(0, 1))
            vm.onTileDragEnter(BoardPosition(0, 2))
            assertEquals("BEE", vm.uiState.value.currentWord)
            assertFalse(vm.uiState.value.isCurrentWordValid)
            assertEquals(InvalidWordReason.NOT_IN_DICTIONARY, vm.uiState.value.invalidWordReason)

            vm.onTileDragEnter(BoardPosition(0, 3))
            vm.onTileDragEnter(BoardPosition(0, 4))

            val live = vm.uiState.value
            assertEquals("BEERE", live.currentWord)
            assertTrue(live.isCurrentWordValid)
            assertEquals(7, live.previewBasePoints)
            assertEquals(1.6, live.previewLengthMultiplier)
            assertEquals(3.0, live.previewBonusMultiplier)
            assertEquals(168, live.previewPoints)
            assertEquals(TileType.BONUS_CHEESE, live.previewSpawnedBonus)

            // Drag back to penultimate tile (0, 3) backtracks cleanly
            vm.onTileDragEnter(BoardPosition(0, 3))
            assertEquals("BEER", vm.uiState.value.currentWord)
            assertEquals(4, vm.uiState.value.selectedPath.size)
        }

    @Test
    fun `tapping inside selected word trims inclusively and updates live word and score preview without altering swipe`() =
        runTest(testDispatcher) {
            val engine = GameEngine(Random(25))
            // Put "FABELN" vertically in col 0 (rows 0..5)
            val saved = putLettersInColumn(
                engine.newGame(),
                col = 0,
                startRow = 0,
                letters = listOf("F", "A", "B", "E", "L", "N")
            )
            val persistence = FakeGamePersistenceRepository(initialSavedState = saved)
            val vm = GameViewModel(
                dictionaryRepository = testDict,
                persistenceRepository = persistence,
                gameEngine = GameEngine(Random(25))
            )
            advanceUntilIdle()

            // Select "FABELN"
            (0..5).forEach { r -> vm.onTileTapped(BoardPosition(0, r)) }
            assertEquals("FABELN", vm.uiState.value.currentWord)
            assertTrue(vm.uiState.value.isCurrentWordValid)
            val fabelnPoints = vm.uiState.value.previewPoints

            // Tap "L" (index 4 < lastIndex 5) -> trims to "FABEL" and updates live preview score
            vm.onTileTapped(BoardPosition(0, 4))
            assertEquals("FABEL", vm.uiState.value.currentWord)
            assertEquals(5, vm.uiState.value.selectedPath.size)
            assertTrue(vm.uiState.value.isCurrentWordValid)
            assertTrue(vm.uiState.value.previewPoints in 1 until fabelnPoints)

            // Tap "A" (index 1 < lastIndex 4) -> trims to "FA" ("A" remains selected, preview updates)
            vm.onTileTapped(BoardPosition(0, 1))
            assertEquals("FA", vm.uiState.value.currentWord)
            assertEquals(listOf(BoardPosition(0, 0), BoardPosition(0, 1)), vm.uiState.value.selectedPath)
            assertFalse(vm.uiState.value.isCurrentWordValid)
            assertEquals(0, vm.uiState.value.previewPoints)

            // Second tap on "A" (now lastIndex 1) -> deselects "A", leaving "F"
            vm.onTileTapped(BoardPosition(0, 1))
            assertEquals("F", vm.uiState.value.currentWord)
            assertEquals(listOf(BoardPosition(0, 0)), vm.uiState.value.selectedPath)

            // Rebuild "FABEL", tap "F" (index 0) -> trims to "F", second tap on "F" clears selection
            (1..4).forEach { r -> vm.onTileTapped(BoardPosition(0, r)) }
            assertEquals("FABEL", vm.uiState.value.currentWord)

            vm.onTileTapped(BoardPosition(0, 0))
            assertEquals("F", vm.uiState.value.currentWord)
            assertEquals(listOf(BoardPosition(0, 0)), vm.uiState.value.selectedPath)

            vm.onTileTapped(BoardPosition(0, 0))
            assertEquals("", vm.uiState.value.currentWord)
            assertTrue(vm.uiState.value.selectedPath.isEmpty())

            // Verify swipe (onTileDragEnter) on an earlier non-penultimate tile stays unchanged (ignored)
            (0..4).forEach { r -> vm.onTileDragEnter(BoardPosition(0, r)) }
            assertEquals("FABEL", vm.uiState.value.currentWord)
            vm.onTileDragEnter(BoardPosition(0, 1))
            assertEquals("FABEL", vm.uiState.value.currentWord)
        }

    @Test
    fun `tapping non-neighbor replaces selection when size is 1 and is ignored when size is 2 or more`() =
        runTest(testDispatcher) {
            val engine = GameEngine(Random(28))
            // Place "H", "A", "U" in col 0 (rows 0..2), "E" at (2, 2), "K" at (5, 5), "M" at (6, 4)
            val saved = putLettersInColumn(engine.newGame(), col = 0, startRow = 0, letters = listOf("H", "A", "U"))
                .withTileAt(BoardPosition(2, 2)) { it.copy(letter = "E", points = LetterConfig.pointsForLetter("E")) }
                .withTileAt(BoardPosition(5, 5)) { it.copy(letter = "K", points = LetterConfig.pointsForLetter("K")) }
                .withTileAt(BoardPosition(6, 4)) { it.copy(letter = "M", points = LetterConfig.pointsForLetter("M")) }

            val persistence = FakeGamePersistenceRepository(initialSavedState = saved)
            val vm = GameViewModel(
                dictionaryRepository = testDict,
                persistenceRepository = persistence,
                gameEngine = GameEngine(Random(28))
            )
            advanceUntilIdle()

            // Case 1: Single tile "E" selected -> tap non-neighbor "K" -> immediately switches to ["K"]
            vm.onTileTapped(BoardPosition(2, 2))
            assertEquals("E", vm.uiState.value.currentWord)
            assertEquals(listOf(BoardPosition(2, 2)), vm.uiState.value.selectedPath)

            vm.onTileTapped(BoardPosition(5, 5))
            assertEquals("K", vm.uiState.value.currentWord)
            assertEquals(listOf(BoardPosition(5, 5)), vm.uiState.value.selectedPath)
            assertEquals(0, vm.uiState.value.previewPoints)
            assertFalse(vm.uiState.value.isCurrentWordValid)

            // Case 2: Boundary size == 2 ("HA") -> tap non-neighbor "M" -> ignored, stays ["H", "A"]
            vm.onClearSelection()
            vm.onTileTapped(BoardPosition(0, 0)) // H
            vm.onTileTapped(BoardPosition(0, 1)) // A
            assertEquals("HA", vm.uiState.value.currentWord)
            assertEquals(listOf(BoardPosition(0, 0), BoardPosition(0, 1)), vm.uiState.value.selectedPath)

            vm.onTileTapped(BoardPosition(6, 4)) // M (non-neighbor)
            assertEquals("HA", vm.uiState.value.currentWord)
            assertEquals(listOf(BoardPosition(0, 0), BoardPosition(0, 1)), vm.uiState.value.selectedPath)

            // Case 3: Multi-letter size == 3 ("HAU") -> tap non-neighbor "M" -> ignored, stays ["H", "A", "U"]
            vm.onTileTapped(BoardPosition(0, 2)) // U
            assertEquals("HAU", vm.uiState.value.currentWord)
            assertEquals(
                listOf(BoardPosition(0, 0), BoardPosition(0, 1), BoardPosition(0, 2)),
                vm.uiState.value.selectedPath
            )

            vm.onTileTapped(BoardPosition(6, 4)) // M (non-neighbor)
            assertEquals("HAU", vm.uiState.value.currentWord)
            assertEquals(
                listOf(BoardPosition(0, 0), BoardPosition(0, 1), BoardPosition(0, 2)),
                vm.uiState.value.selectedPath
            )
        }

    @Test
    fun `submitting a 5-letter word updates score, emits event, sets EXCITED then settles to CALM, and persists`() =
        runTest(testDispatcher) {
            val engine = GameEngine(Random(30))
            val saved = putLettersInColumn(engine.newGame(), col = 0, startRow = 0, letters = listOf("B", "E", "E", "R", "E"))
            val persistence = FakeGamePersistenceRepository(initialSavedState = saved)

            val vm = GameViewModel(
                dictionaryRepository = testDict,
                persistenceRepository = persistence,
                gameEngine = GameEngine(Random(30)),
                transientMoodDurationMs = 1_000L
            )
            advanceUntilIdle()

            val collectedEvents = mutableListOf<GameUiEvent>()
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.events.collect { collectedEvents.add(it) }
            }

            (0..4).forEach { r -> vm.onTileTapped(BoardPosition(0, r)) }
            vm.onSubmitWord()
            // Run immediate coroutines (saveGameState) without advancing delayed timer yet
            testScheduler.runCurrent()

            val rightAfterSubmit = vm.uiState.value
            assertTrue(rightAfterSubmit.score > 0)
            assertEquals(rightAfterSubmit.score, rightAfterSubmit.highScore)
            assertEquals(RatMood.EXCITED, rightAfterSubmit.ratMood)
            assertEquals(1, rightAfterSubmit.board.flatten().count { it.tileType == TileType.BONUS_CHEESE })
            assertTrue(persistence.saveCount >= 1)
            assertEquals(rightAfterSubmit.score, persistence.savedState?.score)

            val accepted = collectedEvents.filterIsInstance<GameUiEvent.WordAccepted>().single()
            assertEquals("BEERE", accepted.word)
            assertEquals(TileType.BONUS_CHEESE, accepted.spawnedBonus)

            // After transient mood timeout, rat settles back to CALM
            advanceTimeBy(1_001L)
            testScheduler.runCurrent()
            assertEquals(RatMood.CALM, vm.uiState.value.ratMood)

            job.cancel()
        }

    @Test
    fun `Last Chance warning triggers PANIC and persists, then ignoring it triggers GAME_OVER`() =
        runTest(testDispatcher) {
            val engine = GameEngine(Random(40))
            val saved = putLettersInColumn(engine.newGame(), col = 0, startRow = 0, letters = listOf("B", "E", "E", "R", "E"))
                .withTileAt(BoardPosition(4, 1)) { it.copy(tileType = TileType.ROTTEN, isLastChance = false) }
            val persistence = FakeGamePersistenceRepository(initialSavedState = saved)

            val vm = GameViewModel(
                dictionaryRepository = testDict,
                persistenceRepository = persistence,
                gameEngine = GameEngine(Random(40))
            )
            advanceUntilIdle()

            val events = mutableListOf<GameUiEvent>()
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.events.collect { events.add(it) }
            }

            // Turn 1: Rotten tile eats (4, 0) -> enters Last Chance (NOT Game Over yet!)
            (0..4).forEach { r -> vm.onTileTapped(BoardPosition(0, r)) }
            vm.onSubmitWord()
            advanceUntilIdle()

            assertEquals(GameStatus.PLAYING, vm.uiState.value.status)
            assertEquals(RatMood.PANIC, vm.uiState.value.ratMood)
            assertTrue(vm.uiState.value.hasLastChanceDanger)
            assertTrue(vm.uiState.value.board[4][0].isLastChance)
            assertTrue(persistence.savedState!!.tileAt(4, 0)!!.isLastChance)
            assertTrue(events.any { it is GameUiEvent.LastChanceWarning })

            // Now prepare a valid word in col 2 while ignoring (4, 0), via reload of persisted state
            val stateWithWordInCol2 = putLettersInColumn(
                persistence.savedState!!,
                col = 2,
                startRow = 0,
                letters = listOf("B", "E", "E", "R", "E")
            )
            val persistence2 = FakeGamePersistenceRepository(initialSavedState = stateWithWordInCol2)
            val vm2 = GameViewModel(
                dictionaryRepository = testDict,
                persistenceRepository = persistence2,
                gameEngine = GameEngine(Random(41))
            )
            advanceUntilIdle()

            val events2 = mutableListOf<GameUiEvent>()
            val job2 = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm2.events.collect { events2.add(it) }
            }

            // Turn 2: Submit "BEERE" in col 2 without removing (4, 0) -> GAME_OVER_ANIMATING -> GAME_OVER
            (0..4).forEach { r -> vm2.onTileTapped(BoardPosition(2, r)) }
            vm2.onSubmitWord()
            testScheduler.runCurrent()

            // Immediately enters GAME_OVER_ANIMATING with fatal origin & wave distances
            assertEquals(GamePhase.GAME_OVER_ANIMATING, vm2.uiState.value.phase)
            assertEquals(BoardPosition(4, 0), vm2.uiState.value.gameOverOrigin)
            assertEquals(0, vm2.uiState.value.rotWaveDistances[BoardPosition(4, 0)])
            assertEquals(52, vm2.uiState.value.rotWaveDistances.size)
            assertEquals(RatMood.GAME_OVER, vm2.uiState.value.ratMood)
            assertTrue(events2.any { it is GameUiEvent.GameOverTriggered })

            // After wave + pause duration completes -> transitions to final GAME_OVER
            advanceUntilIdle()

            assertEquals(GamePhase.GAME_OVER, vm2.uiState.value.phase)
            assertEquals(GameStatus.GAME_OVER, vm2.uiState.value.status)
            assertEquals(RatMood.GAME_OVER, vm2.uiState.value.ratMood)
            assertEquals(GameStatus.GAME_OVER, persistence2.savedState?.status)

            job.cancel()
            job2.cancel()
        }

    @Test
    fun `GAME_OVER_ANIMATING locks all player inputs, supports tap-to-skip, and resets cleanly on new game`() =
        runTest(testDispatcher) {
            val engine = GameEngine(Random(70))
            val saved = putLettersInColumn(engine.newGame(), col = 0, startRow = 0, letters = listOf("B", "E", "E", "R", "E"))
                .withTileAt(BoardPosition(4, 0)) { it.copy(tileType = TileType.ROTTEN, isLastChance = true) }
            val persistence = FakeGamePersistenceRepository(initialSavedState = saved)

            val vm = GameViewModel(
                dictionaryRepository = testDict,
                persistenceRepository = persistence,
                gameEngine = GameEngine(Random(70)),
                gameOverWaveDurationMs = 1_800L,
                gameOverPostWavePauseMs = 350L
            )
            advanceUntilIdle()
            assertEquals(GamePhase.PLAYING, vm.uiState.value.phase)

            // Trigger Game Over by ignoring (4, 0)
            (0..4).forEach { r -> vm.onTileTapped(BoardPosition(0, r)) }
            vm.onSubmitWord()
            testScheduler.runCurrent()

            val animatingState = vm.uiState.value
            assertEquals(GamePhase.GAME_OVER_ANIMATING, animatingState.phase)
            assertEquals(BoardPosition(4, 0), animatingState.gameOverOrigin)
            assertTrue(animatingState.maxRotWaveDistance > 0)

            // All inputs are strictly locked during GAME_OVER_ANIMATING
            vm.onTileTapped(BoardPosition(1, 1))
            vm.onTileDragEnter(BoardPosition(1, 2))
            vm.onSubmitWord()
            vm.onRefreshBoard()
            vm.onHintRequested()
            testScheduler.runCurrent()

            assertEquals(animatingState.board, vm.uiState.value.board)
            assertTrue(vm.uiState.value.selectedPath.isEmpty())
            assertEquals(animatingState.score, vm.uiState.value.score)
            assertEquals(0, vm.uiState.value.stats.refreshCount)
            assertEquals(GamePhase.GAME_OVER_ANIMATING, vm.uiState.value.phase)

            // Still animating midway through the wave (at 1000 ms < 2150 ms)
            advanceTimeBy(1_000L)
            testScheduler.runCurrent()
            assertEquals(GamePhase.GAME_OVER_ANIMATING, vm.uiState.value.phase)

            // Tap on board skips directly to final GAME_OVER phase
            vm.onSkipGameOverAnimation()
            testScheduler.runCurrent()
            assertEquals(GamePhase.GAME_OVER, vm.uiState.value.phase)

            // Starting a new game fully resets phase, origin, and rot wave overlay state
            vm.onNewGame()
            advanceUntilIdle()
            assertEquals(GamePhase.PLAYING, vm.uiState.value.phase)
            assertEquals(GameStatus.PLAYING, vm.uiState.value.status)
            assertEquals(null, vm.uiState.value.gameOverOrigin)
            assertTrue(vm.uiState.value.rotWaveDistances.isEmpty())
            assertEquals(0, vm.uiState.value.maxRotWaveDistance)
            assertEquals(RatMood.CALM, vm.uiState.value.ratMood)
        }

    @Test
    fun `refresh drops rotten tile down, persists, transitions SHUFFLING to WORRIED, then Last Chance PANIC blocks further refresh`() =
        runTest(testDispatcher) {
            val engine = GameEngine(Random(50))
            val saved = engine.newGame()
                .withTileAt(BoardPosition(3, 2)) { it.copy(tileType = TileType.ROTTEN, isLastChance = false) }
            val persistence = FakeGamePersistenceRepository(initialSavedState = saved)

            val vm = GameViewModel(
                dictionaryRepository = testDict,
                persistenceRepository = persistence,
                gameEngine = GameEngine(Random(50)),
                transientMoodDurationMs = 1_000L
            )
            advanceUntilIdle()
            assertEquals(RatMood.WORRIED, vm.uiState.value.ratMood)
            assertTrue(vm.uiState.value.canRefresh)

            // 1st refresh: rotten tile drops (3, 2) -> (3, 1); SHUFFLING -> settles to WORRIED
            vm.onRefreshBoard()
            testScheduler.runCurrent()

            assertEquals(GameStatus.PLAYING, vm.uiState.value.status)
            assertEquals(RatMood.SHUFFLING, vm.uiState.value.ratMood)
            assertTrue(vm.uiState.value.board[3][1].isRotten)
            assertFalse(vm.uiState.value.board[3][1].isLastChance)
            assertTrue(vm.uiState.value.canRefresh)
            assertNotNull(persistence.savedState)

            advanceTimeBy(1_001L)
            testScheduler.runCurrent()
            assertEquals(RatMood.WORRIED, vm.uiState.value.ratMood)

            // 2nd refresh: rotten tile drops (3, 1) -> (3, 0) -> Last Chance, PANIC, no Game Over, canRefresh = false
            vm.onRefreshBoard()
            testScheduler.runCurrent()

            assertEquals(GameStatus.PLAYING, vm.uiState.value.status)
            assertTrue(vm.uiState.value.board[3][0].isRotten)
            assertTrue(vm.uiState.value.board[3][0].isLastChance)
            assertEquals(RatMood.PANIC, vm.uiState.value.ratMood)
            assertFalse(vm.uiState.value.canRefresh)

            // 3rd refresh attempt is blocked by canRefresh guard and leaves board untouched
            val boardAtLastChance = vm.uiState.value.board
            vm.onRefreshBoard()
            testScheduler.runCurrent()
            assertEquals(boardAtLastChance, vm.uiState.value.board)
            assertEquals(2, vm.uiState.value.stats.refreshCount)
        }

    @Test
    fun `onNewGame keeps highScore and onToggleSound persists sound preference`() =
        runTest(testDispatcher) {
            val saved = GameEngine(Random(60)).newGame(highScore = 999).copy(score = 500)
            val persistence = FakeGamePersistenceRepository(initialSavedState = saved, initialHighScore = 999)

            val vm = GameViewModel(
                dictionaryRepository = testDict,
                persistenceRepository = persistence,
                gameEngine = GameEngine(Random(60))
            )
            advanceUntilIdle()

            vm.onToggleSound()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isSoundEnabled)
            assertFalse(persistence.soundEnabled)

            vm.onNewGame()
            advanceUntilIdle()
            assertEquals(0, vm.uiState.value.score)
            assertEquals(999, vm.uiState.value.highScore)
            assertEquals(GameStatus.PLAYING, vm.uiState.value.status)
            assertEquals(0, persistence.savedState?.score)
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

    private class FakeGamePersistenceRepository(
        initialSavedState: GameState? = null,
        initialHighScore: Int = 0,
        initialSoundEnabled: Boolean = true
    ) : GamePersistenceRepository {
        var savedState: GameState? = initialSavedState
        var highScore: Int = initialHighScore
        var soundEnabled: Boolean = initialSoundEnabled
        var saveCount: Int = 0

        override suspend fun saveGameState(state: GameState) {
            savedState = state
            highScore = maxOf(highScore, state.highScore, state.score)
            saveCount++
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
