package de.leseratte.game.domain

import de.leseratte.game.data.dictionary.CompactDawg
import de.leseratte.game.data.dictionary.DawgDictionaryRepository
import de.leseratte.game.data.dictionary.DictionaryNormalizer
import de.leseratte.game.domain.engine.GameEngine
import de.leseratte.game.domain.model.BoardPosition
import de.leseratte.game.domain.model.GameBalancing
import de.leseratte.game.domain.model.GameState
import de.leseratte.game.domain.model.LetterConfig
import de.leseratte.game.domain.model.MissionComplexity
import de.leseratte.game.domain.model.RatAppearanceTier
import de.leseratte.game.domain.model.RatMood
import de.leseratte.game.domain.model.Tile
import de.leseratte.game.domain.model.TileType
import de.leseratte.game.domain.model.WordMission
import de.leseratte.game.domain.repository.GamePersistenceRepository
import de.leseratte.game.ui.components.complexityStarCount
import de.leseratte.game.ui.components.splitMissionWordIntoTiles
import de.leseratte.game.ui.sound.GameSoundPlayer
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
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class WordMissionTest {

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
    fun `maps word length 3, 4, 5 to EASY, MEDIUM, HARD with strictly increasing bonusPoints`() {
        assertEquals(MissionComplexity.EASY, MissionComplexity.fromWordLength(3))
        assertEquals("Einfach", MissionComplexity.EASY.displayLabel)

        assertEquals(MissionComplexity.MEDIUM, MissionComplexity.fromWordLength(4))
        assertEquals("Mittel", MissionComplexity.MEDIUM.displayLabel)

        assertEquals(MissionComplexity.HARD, MissionComplexity.fromWordLength(5))
        assertEquals("Komplex", MissionComplexity.HARD.displayLabel)

        assertThrows(IllegalArgumentException::class.java) { MissionComplexity.fromWordLength(2) }
        assertThrows(IllegalArgumentException::class.java) { MissionComplexity.fromWordLength(6) }

        // Check concrete bonus points at Level 2 (span 240) and strictly rising across all levels
        assertEquals(100, GameBalancing.missionBonusPoints(MissionComplexity.EASY, level = 2))
        assertEquals(170, GameBalancing.missionBonusPoints(MissionComplexity.MEDIUM, level = 2))
        assertEquals(280, GameBalancing.missionBonusPoints(MissionComplexity.HARD, level = 2))

        for (level in 2..15) {
            val easy = GameBalancing.missionBonusPoints(MissionComplexity.EASY, level)
            val medium = GameBalancing.missionBonusPoints(MissionComplexity.MEDIUM, level)
            val hard = GameBalancing.missionBonusPoints(MissionComplexity.HARD, level)
            assertTrue(easy < medium, "Level $level: expected EASY ($easy) < MEDIUM ($medium)")
            assertTrue(medium < hard, "Level $level: expected MEDIUM ($medium) < HARD ($hard)")
        }
    }

    @Test
    fun `getRandomMissionWord returns valid fair words of exact length 3, 4, 5 and respects excludeWord`() =
        runTest(testDispatcher) {
            val dictFile = resolveAssetFile("dictionary_de.bin")
            val missionFile = resolveAssetFile("mission_words.txt")
            val repo = DawgDictionaryRepository(
                streamProvider = { dictFile.inputStream() },
                missionWordsStreamProvider = { missionFile.inputStream() }
            )
            repo.ensureLoaded()

            val rng = Random(2026)
            for (length in 3..5) {
                var previous: String? = null
                repeat(40) {
                    val word = repo.getRandomMissionWord(length = length, excludeWord = previous, random = rng)
                    assertNotNull(word, "Expected a mission word of length $length")
                    assertEquals(length, word!!.length, "Expected exact length $length for '$word'")
                    assertTrue(repo.isValidWord(word), "Expected mission word '$word' to be valid in DAWG")
                    assertTrue(DictionaryNormalizer.isFairMissionWord(word), "Expected fair mission word '$word'")
                    assertFalse('X' in word || 'Y' in word, "Expected no rare X/Y in '$word'")
                    if (length < 5) {
                        assertFalse('Q' in word, "Expected no Q in $length-letter mission '$word'")
                    }
                    if (previous != null) {
                        assertNotEquals(previous, word, "Expected no consecutive duplicate mission word")
                    }
                    previous = word
                }
            }

            // Quality filter checks directly (QU allowed only for 5 letters, X/Y & consonant-only rejected)
            assertFalse(DictionaryNormalizer.isFairMissionWord("JUX"))
            assertFalse(DictionaryNormalizer.isFairMissionWord("YETI"))
            assertFalse(DictionaryNormalizer.isFairMissionWord("QUAL"))
            assertFalse(DictionaryNormalizer.isFairMissionWord("BZW"))
            assertTrue(DictionaryNormalizer.isFairMissionWord("QUALM"))
            assertTrue(DictionaryNormalizer.isFairMissionWord("HAUS"))
            assertTrue(DictionaryNormalizer.isFairMissionWord("KÄSE"))
        }

    @Test
    fun `level-up spawns a mission with showMissionPanel true, completing awards bonus exactly once, and no duplicate bonus`() =
        runTest(testDispatcher) {
            val dict = DawgDictionaryRepository.fromPreloaded(
                CompactDawg.fromWords(listOf("TAG", "TOR", "HAUS", "BAUM", "BEERE", "BLUME"))
            )
            val engine = GameEngine(Random(55))
            // Score 160 in Level 1 -> submitting "HAUS" (+31) crosses 180 into Level 2!
            val nearLevel2 = putLettersInColumn(engine.newGame(), col = 0, startRow = 0, letters = listOf("H", "A", "U", "S"))
                .copy(score = 160, level = 1)

            val sound = RecordingSoundPlayer()
            val persistence = InMemoryPersistence(nearLevel2)
            val vm = GameViewModel(
                dictionaryRepository = dict,
                persistenceRepository = persistence,
                gameEngine = GameEngine(Random(55)),
                soundPlayer = sound
            )
            advanceUntilIdle()

            assertNull(vm.uiState.value.activeMission)
            assertFalse(vm.uiState.value.showMissionPanel)

            // Trigger Level-Up to Level 2
            (0..3).forEach { r -> vm.onTileTapped(BoardPosition(0, r)) }
            vm.onSubmitWord()
            advanceUntilIdle()

            val afterLevelUp = vm.uiState.value
            assertEquals(2, afterLevelUp.level)
            assertTrue(afterLevelUp.showMissionPanel, "Expected showMissionPanel = true on Level-Up")
            val mission = afterLevelUp.activeMission
            assertNotNull(mission, "Expected a new WordMission on Level-Up")
            assertFalse(mission!!.isCompleted)
            assertTrue(dict.isValidWord(mission.targetWord))
            assertEquals(MissionComplexity.fromWordLength(mission.targetWord.length), mission.complexity)

            // Now set up a controlled non-leveling mission completion test:
            // Level 2 (score 190, Level 3 threshold = 420), EASY mission "TAG" (+100 bonus -> 190 + 20 + 100 = 310, still Level 2)
            val easyMission = WordMission(
                targetWord = "TAG",
                complexity = MissionComplexity.EASY,
                bonusPoints = 100,
                isCompleted = false
            )
            val stateWithMission = putLettersInColumn(
                putLettersInColumn(engine.newGame(), col = 0, startRow = 0, letters = listOf("T", "A", "G")),
                col = 2,
                startRow = 0,
                letters = listOf("T", "A", "G")
            ).copy(score = 190, level = 2, activeMission = easyMission)

            val sound2 = RecordingSoundPlayer()
            val vm2 = GameViewModel(
                dictionaryRepository = dict,
                persistenceRepository = InMemoryPersistence(stateWithMission),
                gameEngine = GameEngine(Random(56)),
                soundPlayer = sound2
            )
            advanceUntilIdle()

            val events = mutableListOf<GameUiEvent>()
            val collectorJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm2.events.collect { events.add(it) }
            }

            // First time spelling "TAG" -> +20 word pts + 100 mission bonus = 310 total!
            (0..2).forEach { r -> vm2.onTileTapped(BoardPosition(0, r)) }
            vm2.onSubmitWord()
            // Immediately after mission completion, Leseratte celebrates with EXCITED mood
            assertEquals(RatMood.EXCITED, vm2.uiState.value.ratMood)
            advanceUntilIdle()

            assertEquals(310, vm2.uiState.value.score)
            assertTrue(vm2.uiState.value.activeMission!!.isCompleted)
            assertEquals(1, vm2.uiState.value.missionCelebrationId)
            assertEquals("TAG", vm2.uiState.value.lastCompletedMission?.targetWord)
            assertEquals(1, events.filterIsInstance<GameUiEvent.MissionCompleted>().size)
            assertEquals(1, sound2.wordBonusCount)

            // Second time spelling "TAG" -> NO duplicate mission bonus (+20 word pts only -> 330)
            (0..2).forEach { r -> vm2.onTileTapped(BoardPosition(2, r)) }
            vm2.onSubmitWord()
            advanceUntilIdle()

            assertEquals(330, vm2.uiState.value.score)
            assertEquals(1, events.filterIsInstance<GameUiEvent.MissionCompleted>().size)

            collectorJob.cancel()
        }

    @Test
    fun `mission bonus triggering a level-up cleanly spawns next mission without infinite loop and new game resets everything`() =
        runTest(testDispatcher) {
            val dict = DawgDictionaryRepository.fromPreloaded(
                CompactDawg.fromWords(listOf("TAG", "TOR", "HAUS", "BAUM", "BEERE", "BLUME"))
            )
            val engine = GameEngine(Random(77))
            // Level 2 (score 200, Level 3 = 420), HARD mission "BEERE" (+280 bonus + 56 word = 536 -> Level 3!)
            val hardMission = WordMission(
                targetWord = "BEERE",
                complexity = MissionComplexity.HARD,
                bonusPoints = 280,
                isCompleted = false
            )
            val state = putLettersInColumn(engine.newGame(), col = 0, startRow = 0, letters = listOf("B", "E", "E", "R", "E"))
                .copy(score = 200, level = 2, activeMission = hardMission)

            val vm = GameViewModel(
                dictionaryRepository = dict,
                persistenceRepository = InMemoryPersistence(state),
                gameEngine = GameEngine(Random(77))
            )
            advanceUntilIdle()

            (0..4).forEach { r -> vm.onTileTapped(BoardPosition(0, r)) }
            vm.onSubmitWord()
            advanceUntilIdle()

            // Score = 200 + 56 + 280 = 536 -> Level 3 (unlocks BOW_TIE_SCHOLAR outfit!), fresh Level 3 mission
            assertEquals(536, vm.uiState.value.score)
            assertEquals(3, vm.uiState.value.level)
            assertTrue(vm.uiState.value.showMissionPanel)
            assertEquals(RatAppearanceTier.BOW_TIE_SCHOLAR, vm.uiState.value.unlockedOutfitTier)
            assertEquals(1, vm.uiState.value.missionCelebrationId)
            assertEquals("BEERE", vm.uiState.value.lastCompletedMission?.targetWord)
            val nextMission = vm.uiState.value.activeMission
            assertNotNull(nextMission)
            assertFalse(nextMission!!.isCompleted)
            assertNotEquals("BEERE", nextMission.targetWord)

            // Dismissing the panel hides it and clears the one-shot outfit badge
            vm.onDismissMissionPanel()
            assertFalse(vm.uiState.value.showMissionPanel)
            assertNull(vm.uiState.value.unlockedOutfitTier)

            // New Game completely resets activeMission, celebration state, and showMissionPanel
            vm.onNewGame()
            advanceUntilIdle()

            assertNull(vm.uiState.value.activeMission)
            assertFalse(vm.uiState.value.showMissionPanel)
            assertNull(vm.uiState.value.lastCompletedMission)
            assertEquals(0, vm.uiState.value.missionCelebrationId)
            assertEquals(1, vm.uiState.value.level)
            assertEquals(0, vm.uiState.value.score)
        }

    @Test
    fun `mission display helpers split Qu tile cleanly, map star counts, and respect sound mute on completion`() =
        runTest(testDispatcher) {
            assertEquals(listOf("K", "Ä", "S", "E"), splitMissionWordIntoTiles("KÄSE"))
            assertEquals(listOf("Qu", "A", "L", "M"), splitMissionWordIntoTiles("QUALM"))
            assertEquals(1, complexityStarCount(MissionComplexity.EASY))
            assertEquals(2, complexityStarCount(MissionComplexity.MEDIUM))
            assertEquals(3, complexityStarCount(MissionComplexity.HARD))

            val dict = DawgDictionaryRepository.fromPreloaded(
                CompactDawg.fromWords(listOf("TAG", "HAUS"))
            )
            val engine = GameEngine(Random(99))
            val state = putLettersInColumn(engine.newGame(), col = 0, startRow = 0, letters = listOf("T", "A", "G"))
                .copy(
                    score = 190,
                    level = 2,
                    activeMission = WordMission("TAG", MissionComplexity.EASY, bonusPoints = 100)
                )
            val sound = RecordingSoundPlayer()
            val vm = GameViewModel(
                dictionaryRepository = dict,
                persistenceRepository = InMemoryPersistence(state),
                gameEngine = GameEngine(Random(99)),
                soundPlayer = sound
            )
            advanceUntilIdle()

            // Mute sound before completing mission -> bonus still awarded, but no sound played
            vm.onToggleSound()
            assertFalse(vm.uiState.value.isSoundEnabled)

            (0..2).forEach { r -> vm.onTileTapped(BoardPosition(0, r)) }
            vm.onSubmitWord()
            advanceUntilIdle()

            assertTrue(vm.uiState.value.activeMission!!.isCompleted)
            assertEquals(310, vm.uiState.value.score)
            assertEquals(0, sound.wordBonusCount)
        }

    private fun resolveAssetFile(name: String): File {
        val candidates = listOf(
            File("src/main/assets/$name"),
            File("app/src/main/assets/$name")
        )
        return candidates.firstOrNull { it.exists() } ?: candidates.first()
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

    private class RecordingSoundPlayer : GameSoundPlayer {
        var wordBonusCount = 0
        override fun playTileSelect(chainLength: Int) = Unit
        override fun playTileDeselect() = Unit
        override fun playWordValid() = Unit
        override fun playWordBonus() {
            wordBonusCount++
        }
        override fun playWordInvalid() = Unit
        override fun playLevelUp() = Unit
        override fun playBoardRefresh() = Unit
        override fun playGameOver() = Unit
        override fun release() = Unit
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
