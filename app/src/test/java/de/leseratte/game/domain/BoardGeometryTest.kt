package de.leseratte.game.domain

import de.leseratte.game.domain.engine.BoardGeometry
import de.leseratte.game.domain.engine.GameEngine
import de.leseratte.game.domain.model.BoardPosition
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

class BoardGeometryTest {

    @Test
    fun `board has 7 columns with alternating 7-8-7-8-7-8-7 heights totaling 52 tiles`() {
        assertEquals(7, BoardGeometry.COLUMN_COUNT)
        assertEquals(listOf(7, 8, 7, 8, 7, 8, 7), BoardGeometry.COLUMN_HEIGHTS)
        assertEquals(52, BoardGeometry.TOTAL_TILES)
        assertEquals(52, BoardGeometry.allPositions().size)
        assertEquals(52, BoardGeometry.allPositions().toSet().size)
    }

    @Test
    fun `center tile in 7-tile even column has exact 6 staggered neighbors`() {
        val center = BoardPosition(col = 2, row = 3)
        val expected = setOf(
            BoardPosition(2, 4), // up
            BoardPosition(2, 2), // down
            BoardPosition(1, 4), // upper-left
            BoardPosition(1, 3), // lower-left
            BoardPosition(3, 4), // upper-right
            BoardPosition(3, 3)  // lower-right
        )
        assertEquals(expected, BoardGeometry.neighborsOf(center).toSet())
    }

    @Test
    fun `center tile in 8-tile odd column has exact 6 staggered neighbors`() {
        val center = BoardPosition(col = 3, row = 4)
        val expected = setOf(
            BoardPosition(3, 5), // up
            BoardPosition(3, 3), // down
            BoardPosition(2, 4), // upper-left
            BoardPosition(2, 3), // lower-left
            BoardPosition(4, 4), // upper-right
            BoardPosition(4, 3)  // lower-right
        )
        assertEquals(expected, BoardGeometry.neighborsOf(center).toSet())
    }

    @Test
    fun `corner and edge tiles have no out-of-bounds neighbors`() {
        // Bottom-left of even col 0
        assertEquals(
            setOf(BoardPosition(0, 1), BoardPosition(1, 1), BoardPosition(1, 0)),
            BoardGeometry.neighborsOf(BoardPosition(0, 0)).toSet()
        )
        // Top-left of even col 0
        assertEquals(
            setOf(BoardPosition(0, 5), BoardPosition(1, 7), BoardPosition(1, 6)),
            BoardGeometry.neighborsOf(BoardPosition(0, 6)).toSet()
        )
        // Bottom of odd col 1
        assertEquals(
            setOf(BoardPosition(1, 1), BoardPosition(0, 0), BoardPosition(2, 0)),
            BoardGeometry.neighborsOf(BoardPosition(1, 0)).toSet()
        )
        // Top of odd col 1
        assertEquals(
            setOf(BoardPosition(1, 6), BoardPosition(0, 6), BoardPosition(2, 6)),
            BoardGeometry.neighborsOf(BoardPosition(1, 7)).toSet()
        )
        // Bottom-right of even col 6
        assertEquals(
            setOf(BoardPosition(6, 1), BoardPosition(5, 1), BoardPosition(5, 0)),
            BoardGeometry.neighborsOf(BoardPosition(6, 0)).toSet()
        )
        // Top-right of even col 6
        assertEquals(
            setOf(BoardPosition(6, 5), BoardPosition(5, 7), BoardPosition(5, 6)),
            BoardGeometry.neighborsOf(BoardPosition(6, 6)).toSet()
        )

        // All neighbors of all 52 positions are valid
        for (pos in BoardGeometry.allPositions()) {
            val neighbors = BoardGeometry.neighborsOf(pos)
            assertTrue(neighbors.all { BoardGeometry.isValidPosition(it) })
            assertTrue(neighbors.size in 3..6)
        }
    }

    @Test
    fun `adjacency is strictly symmetric across all 52 positions`() {
        for (a in BoardGeometry.allPositions()) {
            for (b in BoardGeometry.neighborsOf(a)) {
                assertTrue(
                    BoardGeometry.isAdjacent(b, a),
                    "Expected symmetry between $a and $b"
                )
            }
        }
    }

    @Test
    fun `path validation rejects non-adjacent, duplicate, and out-of-bounds tiles`() {
        val p1 = BoardPosition(2, 3)
        val p2 = BoardPosition(3, 4) // adjacent to (2,3)
        val pNonAdj = BoardPosition(5, 5)
        val pOutOfBounds = BoardPosition(0, 7) // col 0 only has rows 0..6

        assertTrue(BoardGeometry.canAppendToPath(emptyList(), p1))
        assertTrue(BoardGeometry.canAppendToPath(listOf(p1), p2))
        assertFalse(BoardGeometry.canAppendToPath(listOf(p1), p1))
        assertFalse(BoardGeometry.canAppendToPath(listOf(p1), pNonAdj))
        assertFalse(BoardGeometry.canAppendToPath(listOf(p1), pOutOfBounds))
        assertFalse(BoardGeometry.canAppendToPath(listOf(p1, p2), p1))

        assertTrue(BoardGeometry.isValidPath(listOf(p1, p2)))
        assertFalse(BoardGeometry.isValidPath(listOf(p1, pNonAdj)))
        assertFalse(BoardGeometry.isValidPath(listOf(p1, p2, p1)))
        assertFalse(BoardGeometry.isValidPath(emptyList()))
    }

    @Test
    fun `GameEngine selectTile switches single tile on non-neighbor tap, protects size 2+, and trims earlier tiles`() {
        val engine = GameEngine(Random(42))
        var state = engine.newGame()

        val pF = BoardPosition(0, 0)
        val pA = BoardPosition(0, 1)
        val pB = BoardPosition(0, 2)
        val pE = BoardPosition(0, 3)
        val pL = BoardPosition(0, 4)
        val pNonAdj = BoardPosition(6, 0)

        // Single tile selected -> tapping non-neighbor immediately switches to [pNonAdj]
        state = engine.selectTile(state, pF)
        assertEquals(listOf(pF), state.selectedPath)

        state = engine.selectTile(state, pNonAdj)
        assertEquals(listOf(pNonAdj), state.selectedPath)

        // Switch back to pF and append pA (size == 2) -> tapping non-neighbor is ignored!
        state = engine.selectTile(state, pF)
        assertEquals(listOf(pF), state.selectedPath)
        state = engine.selectTile(state, pA)
        assertEquals(listOf(pF, pA), state.selectedPath)

        state = engine.selectTile(state, pNonAdj)
        assertEquals(listOf(pF, pA), state.selectedPath)

        // Build "FABEL" (size == 5) -> tapping non-neighbor is ignored
        state = engine.selectTile(state, pB)
        state = engine.selectTile(state, pE)
        state = engine.selectTile(state, pL)
        assertEquals(listOf(pF, pA, pB, pE, pL), state.selectedPath)

        state = engine.selectTile(state, pNonAdj)
        assertEquals(listOf(pF, pA, pB, pE, pL), state.selectedPath)

        // Tap "A" (index 1 < lastIndex 4) -> trims to "FA" ("A" stays selected!)
        state = engine.selectTile(state, pA)
        assertEquals(listOf(pF, pA), state.selectedPath)

        // Second tap on "A" (now lastIndex 1) -> deselects "A", leaving "F"
        state = engine.selectTile(state, pA)
        assertEquals(listOf(pF), state.selectedPath)

        // Rebuild "FABEL" and tap "F" (index 0) -> trims to "F", second tap on "F" clears selection
        state = engine.selectTile(state, pA)
        state = engine.selectTile(state, pB)
        state = engine.selectTile(state, pE)
        state = engine.selectTile(state, pL)
        assertEquals(listOf(pF, pA, pB, pE, pL), state.selectedPath)

        state = engine.selectTile(state, pF)
        assertEquals(listOf(pF), state.selectedPath)

        state = engine.selectTile(state, pF)
        assertTrue(state.selectedPath.isEmpty())
    }

    @Test
    fun `waveDistancesFrom computes BFS wave order across all 52 tiles with fatal tile first and farthest tiles last`() {
        val origin = BoardPosition(col = 0, row = 0)
        val distances = BoardGeometry.waveDistancesFrom(origin)

        assertEquals(BoardGeometry.TOTAL_TILES, distances.size)
        assertEquals(0, distances[origin])

        // Direct neighbors are hit in wave step 1
        for (neighbor in BoardGeometry.neighborsOf(origin)) {
            assertEquals(1, distances[neighbor], "Expected direct neighbor $neighbor at distance 1")
        }

        // Far opposite corner is hit much later than near tiles
        val nearTile = BoardPosition(1, 1)
        val midTile = BoardPosition(3, 3)
        val farTile = BoardPosition(6, 6)
        assertTrue(distances.getValue(origin) < distances.getValue(nearTile))
        assertTrue(distances.getValue(nearTile) < distances.getValue(midTile))
        assertTrue(distances.getValue(midTile) < distances.getValue(farTile))

        // Wavefront is contiguous: any two adjacent tiles differ by at most 1 step
        for (a in BoardGeometry.allPositions()) {
            for (b in BoardGeometry.neighborsOf(a)) {
                assertTrue(
                    kotlin.math.abs(distances.getValue(a) - distances.getValue(b)) <= 1,
                    "Expected contiguous BFS distances between $a and $b"
                )
            }
        }
    }
}
