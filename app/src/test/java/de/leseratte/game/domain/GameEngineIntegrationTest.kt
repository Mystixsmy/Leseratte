package de.leseratte.game.domain

import de.leseratte.game.data.dictionary.CompactDawg
import de.leseratte.game.data.dictionary.DawgDictionaryRepository
import de.leseratte.game.domain.engine.BoardGeometry
import de.leseratte.game.domain.engine.GameEngine
import de.leseratte.game.domain.model.BoardPosition
import de.leseratte.game.domain.model.InvalidWordReason
import de.leseratte.game.domain.model.LastMoveEvent
import de.leseratte.game.domain.model.LetterConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.random.Random

class GameEngineIntegrationTest {

    @Test
    fun `seeded GameEngine produces 100 percent deterministic boards and maintains vowel balance`() {
        val stateA = GameEngine(Random(4242)).newGame()
        val stateB = GameEngine(Random(4242)).newGame()

        assertEquals(stateA.board, stateB.board)
        assertEquals(BoardGeometry.TOTAL_TILES, stateA.allTiles().size)

        val vowelCount = stateA.allTiles().count { LetterConfig.isVowel(it.letter) }
        assertTrue(vowelCount in 17..28, "Expected balanced vowels (17..28), got $vowelCount")
    }

    @Test
    fun `invalid word submission keeps board unchanged and reports InvalidWord reason`() {
        val dict = DawgDictionaryRepository.fromPreloaded(CompactDawg.fromWords(listOf("HAUS", "BUCH")))
        val engine = GameEngine(Random(77))
        val initial = engine.newGame()

        // Too short (2 tiles)
        val shortState = initial.copy(selectedPath = listOf(BoardPosition(0, 0), BoardPosition(0, 1)))
        val afterShort = engine.submitWord(shortState, dict)
        assertEquals(initial.board, afterShort.board)
        assertEquals(0, afterShort.score)
        val shortEvent = afterShort.lastMoveEvent as LastMoveEvent.InvalidWord
        assertEquals(InvalidWordReason.TOO_SHORT, shortEvent.reason)

        // Unknown 3-letter word
        val unknownBoard = initial.board.mapIndexed { c, col ->
            if (c != 0) col else col.mapIndexed { r, tile ->
                if (r < 3) tile.copy(letter = "X", points = 8) else tile
            }
        }
        val unknownState = initial.copy(
            board = unknownBoard,
            selectedPath = listOf(BoardPosition(0, 0), BoardPosition(0, 1), BoardPosition(0, 2))
        )
        val afterUnknown = engine.submitWord(unknownState, dict)
        assertEquals(unknownState.board, afterUnknown.board)
        val unknownEvent = afterUnknown.lastMoveEvent as LastMoveEvent.InvalidWord
        assertEquals(InvalidWordReason.NOT_IN_DICTIONARY, unknownEvent.reason)
    }

    @Test
    fun `DAWG prefix search finds a valid playable word path on a generated board`() {
        val assetFile = listOf(
            File("src/main/assets/dictionary_de.bin"),
            File("app/src/main/assets/dictionary_de.bin")
        ).first { it.exists() }
        val dawg = assetFile.inputStream().use { CompactDawg.readFrom(it) }
        val dict = DawgDictionaryRepository.fromPreloaded(dawg)

        val engine = GameEngine(Random(2026))
        val state = engine.newGame()

        val foundPath = engine.findAnyValidWordPath(state.board, dict)
        assertNotNull(foundPath, "Expected at least one valid German word on generated board")
        assertTrue(BoardGeometry.isValidPath(foundPath!!))

        val eval = engine.evaluateSelection(state.copy(selectedPath = foundPath), dict)
        assertTrue(eval.isValid, "Expected found path '${eval.word}' to be valid")
        assertTrue(eval.scoreBreakdown!!.totalPoints > 0)
    }
}
