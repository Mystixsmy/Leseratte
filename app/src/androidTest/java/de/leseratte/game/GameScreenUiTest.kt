package de.leseratte.game

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import de.leseratte.game.data.dictionary.CompactDawg
import de.leseratte.game.data.dictionary.DawgDictionaryRepository
import de.leseratte.game.domain.engine.BoardGeometry
import de.leseratte.game.domain.engine.GameEngine
import de.leseratte.game.domain.model.BoardPosition
import de.leseratte.game.domain.model.GameState
import de.leseratte.game.domain.model.LetterConfig
import de.leseratte.game.domain.model.MissionComplexity
import de.leseratte.game.domain.model.Tile
import de.leseratte.game.domain.model.TileType
import de.leseratte.game.domain.model.WordMission
import de.leseratte.game.domain.repository.GamePersistenceRepository
import de.leseratte.game.ui.screen.GameScreen
import de.leseratte.game.ui.theme.LeseRatteTheme
import de.leseratte.game.ui.viewmodel.GameViewModel
import org.junit.Rule
import org.junit.Test
import kotlin.random.Random

class GameScreenUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val testDict = DawgDictionaryRepository.fromPreloaded(
        CompactDawg.fromWords(listOf("TAG", "HAUS", "KÄSE", "BEERE", "BÜCHER", "KRISTALL"))
    )

    @Test
    fun rendersAll52TilesInStaggered7ColumnLayout() {
        val vm = createViewModel(seed = 101)
        composeTestRule.setContent {
            LeseRatteTheme {
                GameScreen(viewModel = vm)
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("hex_board").assertIsDisplayed()
        for (pos in BoardGeometry.allPositions()) {
            composeTestRule.onNodeWithTag("tile_${pos.col}_${pos.row}").assertExists()
        }
    }

    @Test
    fun tappingValidPathEnablesSubmitShowsBonusPreviewAndUpdatesScore() {
        val engine = GameEngine(Random(202))
        val boardState = putLettersInColumn(
            state = engine.newGame(),
            col = 0,
            startRow = 0,
            letters = listOf("B", "E", "E", "R", "E")
        ).withTileAt(BoardPosition(0, 0)) { it.copy(tileType = TileType.BONUS_CHEESE) }

        val vm = createViewModel(seed = 202, initialSavedState = boardState)
        composeTestRule.setContent {
            LeseRatteTheme {
                GameScreen(viewModel = vm)
            }
        }
        composeTestRule.waitForIdle()

        // Submit disabled before selecting a valid word
        composeTestRule.onNodeWithTag("btn_submit").assertIsNotEnabled()

        // Tap B-E-E-R-E vertically along col 0
        for (row in 0..4) {
            composeTestRule.onNodeWithTag("tile_0_$row").performClick()
        }
        composeTestRule.waitForIdle()

        // Word, bonus badge, and score preview visible; submit enabled
        // Base: B(3)+E(1)+E(1)+R(1)+E(1)=7; scale=5; M(5)=1.6; Cheese=1.5 -> floor(7*5*1.6*1.5)=84
        composeTestRule.onNodeWithTag("current_word_text").assertTextContains("BEERE")
        composeTestRule.onNodeWithTag("word_preview_points").assertTextContains("+84 Pkt")
        composeTestRule.onNodeWithTag("word_bonus_badge").assertExists()
        composeTestRule.onNodeWithTag("btn_submit").assertIsEnabled()

        composeTestRule.onNodeWithTag("btn_submit").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("score_value").assertTextContains("84")
    }

    @Test
    fun clickingRefreshDropsPenultimateRottenToLastChanceAndDisablesFurtherRefresh() {
        val engine = GameEngine(Random(303))
        val nearDangerState = engine.newGame()
            .withTileAt(BoardPosition(3, 1)) { it.copy(tileType = TileType.ROTTEN, isLastChance = false) }

        val vm = createViewModel(seed = 303, initialSavedState = nearDangerState)
        composeTestRule.setContent {
            LeseRatteTheme {
                GameScreen(viewModel = vm)
            }
        }
        composeTestRule.waitForIdle()

        // Refresh is enabled while rotten tile is on penultimate row (row 1)
        composeTestRule.onNodeWithTag("btn_refresh").assertIsEnabled()
        composeTestRule.onNodeWithTag("btn_refresh").performClick()
        composeTestRule.waitForIdle()

        // No Game Over dialog, all 52 tiles present, and refresh button is now disabled
        composeTestRule.onNodeWithTag("game_over_dialog").assertDoesNotExist()
        composeTestRule.onNodeWithTag("btn_refresh").assertIsNotEnabled()
        for (pos in BoardGeometry.allPositions()) {
            composeTestRule.onNodeWithTag("tile_${pos.col}_${pos.row}").assertExists()
        }
    }

    @Test
    fun missedLastChanceShowsGameOverDialogAndRestartResetsCleanly() {
        val engine = GameEngine(Random(404))
        val dangerState = putLettersInColumn(
            state = engine.newGame(),
            col = 0,
            startRow = 0,
            letters = listOf("B", "E", "E", "R", "E")
        ).withTileAt(BoardPosition(4, 0)) { it.copy(tileType = TileType.ROTTEN, isLastChance = true) }

        val vm = createViewModel(seed = 404, initialSavedState = dangerState)
        composeTestRule.setContent {
            LeseRatteTheme {
                GameScreen(viewModel = vm)
            }
        }
        composeTestRule.waitForIdle()

        // Submit BEERE in col 0 while ignoring the Last Chance tile at (4, 0)
        for (row in 0..4) {
            composeTestRule.onNodeWithTag("tile_0_$row").performClick()
        }
        composeTestRule.onNodeWithTag("btn_submit").performClick()
        composeTestRule.waitForIdle()

        // Game Over dialog appears and allows clean restart
        composeTestRule.onNodeWithTag("game_over_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_game_over_restart").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("game_over_dialog").assertDoesNotExist()
        composeTestRule.onNodeWithTag("score_value").assertTextContains("0")
    }

    @Test
    fun rulesDialogOpensDisplaysCheeseAndLastChanceInfoAndCloses() {
        val vm = createViewModel(seed = 505)
        composeTestRule.setContent {
            LeseRatteTheme {
                GameScreen(viewModel = vm)
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("btn_rules").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("rules_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithText("Goldener Käsestein", substring = true).assertExists()
        composeTestRule.onNodeWithText("Letzte Chance", substring = true).assertExists()

        composeTestRule.onNodeWithTag("btn_close_rules").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("rules_dialog").assertDoesNotExist()
    }

    @Test
    fun levelUpShowsMissionDialogAndAcceptRevealsPersistentMissionCard() {
        val engine = GameEngine(Random(606))
        val nearLevel2 = putLettersInColumn(
            state = engine.newGame(),
            col = 0,
            startRow = 0,
            letters = listOf("H", "A", "U", "S")
        ).copy(score = 160, level = 1)

        val vm = createViewModel(seed = 606, initialSavedState = nearLevel2)
        composeTestRule.setContent {
            LeseRatteTheme {
                GameScreen(viewModel = vm)
            }
        }
        composeTestRule.waitForIdle()

        for (row in 0..3) {
            composeTestRule.onNodeWithTag("tile_0_$row").performClick()
        }
        composeTestRule.onNodeWithTag("btn_submit").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("level_up_mission_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("mission_dialog_title").assertTextContains("Level 2 erreicht!")
        composeTestRule.onNodeWithTag("mission_dialog_bonus").assertIsDisplayed()

        composeTestRule.onNodeWithTag("btn_accept_mission").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("level_up_mission_dialog").assertDoesNotExist()
        composeTestRule.onNodeWithTag("mission_status_card").assertIsDisplayed()
    }

    @Test
    fun portraitTabletLayoutShowsMissionStripAndCompletedStateWithoutClipping() {
        val engine = GameEngine(Random(707))
        val missionState = putLettersInColumn(
            state = engine.newGame(),
            col = 0,
            startRow = 0,
            letters = listOf("T", "A", "G")
        ).copy(
            score = 190,
            level = 2,
            activeMission = WordMission(
                targetWord = "TAG",
                complexity = MissionComplexity.EASY,
                bonusPoints = 100
            )
        )

        val vm = createViewModel(seed = 707, initialSavedState = missionState)
        composeTestRule.setContent {
            LeseRatteTheme {
                Box(modifier = Modifier.size(width = 720.dp, height = 1120.dp)) {
                    GameScreen(viewModel = vm)
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("mission_status_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("hex_board").assertIsDisplayed()

        for (row in 0..2) {
            composeTestRule.onNodeWithTag("tile_0_$row").performClick()
        }
        composeTestRule.onNodeWithTag("btn_submit").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("mission_completed_label").assertIsDisplayed()
        composeTestRule.onNodeWithText("Mission erfüllt!").assertIsDisplayed()
    }

    @Test
    fun boardBoundingBoxRemainsPixelStableInLandscapeAcrossFullTurnLifecycle() {
        assertBoardBoundingBoxStable(width = 1280.dp, height = 800.dp)
    }

    @Test
    fun boardBoundingBoxRemainsPixelStableInPortraitAcrossFullTurnLifecycle() {
        assertBoardBoundingBoxStable(width = 720.dp, height = 1120.dp)
    }

    private fun assertBoardBoundingBoxStable(
        width: androidx.compose.ui.unit.Dp,
        height: androidx.compose.ui.unit.Dp
    ) {
        val engine = GameEngine(Random(808))
        val initialState = putLettersInColumn(
            state = engine.newGame(),
            col = 0,
            startRow = 0,
            letters = listOf("B", "E", "E", "R", "E")
        ).withTileAt(BoardPosition(0, 0)) { it.copy(tileType = TileType.BONUS_CHEESE) }

        val vm = createViewModel(seed = 808, initialSavedState = initialState)
        composeTestRule.setContent {
            LeseRatteTheme {
                Box(modifier = Modifier.size(width = width, height = height)) {
                    GameScreen(viewModel = vm)
                }
            }
        }
        composeTestRule.waitForIdle()

        // 1. Empty selection baseline
        val baselineBounds = composeTestRule.onNodeWithTag("hex_board").getUnclippedBoundsInRoot()

        // 2. First letter selected
        composeTestRule.onNodeWithTag("tile_0_0").performClick()
        composeTestRule.waitForIdle()
        assertEquals(
            baselineBounds,
            composeTestRule.onNodeWithTag("hex_board").getUnclippedBoundsInRoot()
        )

        // 3. Full valid bonus word selected ("BEERE" with Cheese bonus)
        for (row in 1..4) {
            composeTestRule.onNodeWithTag("tile_0_$row").performClick()
        }
        composeTestRule.waitForIdle()
        assertEquals(
            baselineBounds,
            composeTestRule.onNodeWithTag("hex_board").getUnclippedBoundsInRoot()
        )

        // 4. Word submitted -> floating score feedback overlay active
        composeTestRule.onNodeWithTag("btn_submit").performClick()
        composeTestRule.waitForIdle()
        assertEquals(
            baselineBounds,
            composeTestRule.onNodeWithTag("hex_board").getUnclippedBoundsInRoot()
        )

        // 5. Immediately select next tile & clear -> back to empty
        composeTestRule.onNodeWithTag("tile_1_1").performClick()
        composeTestRule.waitForIdle()
        assertEquals(
            baselineBounds,
            composeTestRule.onNodeWithTag("hex_board").getUnclippedBoundsInRoot()
        )

        composeTestRule.onNodeWithTag("btn_clear").performClick()
        composeTestRule.waitForIdle()
        assertEquals(
            baselineBounds,
            composeTestRule.onNodeWithTag("hex_board").getUnclippedBoundsInRoot()
        )
    }

    private fun createViewModel(
        seed: Int,
        initialSavedState: GameState? = null
    ): GameViewModel = GameViewModel(
        dictionaryRepository = testDict,
        persistenceRepository = InMemoryPersistence(initialSavedState),
        gameEngine = GameEngine(Random(seed)),
        transientMoodDurationMs = 0L,
        gameOverWaveDurationMs = 0L,
        gameOverPostWavePauseMs = 0L
    )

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
