package de.leseratte.game.domain.engine

import de.leseratte.game.domain.model.BoardPosition

/**
 * Classic staggered 7-column word-puzzle geometry (column heights 7-8-7-8-7-8-7, 52 tiles total).
 *
 * Coordinate convention:
 * - [BoardPosition.col] in 0..6 (left to right)
 * - [BoardPosition.row] = 0 is the bottom row; `columnHeight(col) - 1` is the top row.
 *
 * Vertical centers (from bottom):
 * - Odd columns (height 8): `y = row + 0.5`
 * - Even columns (height 7): `y = row + 1.0`
 *
 * Two tiles in adjacent columns are neighbors iff `|y_a - y_b| == 0.5`, yielding up to 6
 * symmetric neighbors per tile (up, down, upper-left, lower-left, upper-right, lower-right).
 */
object BoardGeometry {
    const val COLUMN_COUNT: Int = 7
    const val TOTAL_TILES: Int = 52

    val COLUMN_HEIGHTS: List<Int> = listOf(7, 8, 7, 8, 7, 8, 7)

    fun columnHeight(col: Int): Int {
        require(col in 0 until COLUMN_COUNT) {
            "Column out of bounds: $col (expected 0..${COLUMN_COUNT - 1})"
        }
        return COLUMN_HEIGHTS[col]
    }

    fun isValidPosition(pos: BoardPosition): Boolean {
        if (pos.col !in 0 until COLUMN_COUNT) return false
        return pos.row in 0 until COLUMN_HEIGHTS[pos.col]
    }

    fun neighborsOf(pos: BoardPosition): List<BoardPosition> {
        if (!isValidPosition(pos)) return emptyList()
        val (col, row) = pos
        val isEvenCol = col % 2 == 0

        val candidates = if (isEvenCol) {
            listOf(
                BoardPosition(col, row + 1),
                BoardPosition(col, row - 1),
                BoardPosition(col - 1, row + 1),
                BoardPosition(col - 1, row),
                BoardPosition(col + 1, row + 1),
                BoardPosition(col + 1, row)
            )
        } else {
            listOf(
                BoardPosition(col, row + 1),
                BoardPosition(col, row - 1),
                BoardPosition(col - 1, row),
                BoardPosition(col - 1, row - 1),
                BoardPosition(col + 1, row),
                BoardPosition(col + 1, row - 1)
            )
        }
        return candidates.filter { isValidPosition(it) }
    }

    fun isAdjacent(a: BoardPosition, b: BoardPosition): Boolean {
        if (!isValidPosition(a) || !isValidPosition(b) || a == b) return false
        return b in neighborsOf(a)
    }

    fun canAppendToPath(currentPath: List<BoardPosition>, next: BoardPosition): Boolean {
        if (!isValidPosition(next)) return false
        if (next in currentPath) return false
        if (currentPath.isEmpty()) return true
        return isAdjacent(currentPath.last(), next)
    }

    fun isValidPath(path: List<BoardPosition>): Boolean {
        if (path.isEmpty()) return false
        val seen = HashSet<BoardPosition>(path.size)
        for (i in path.indices) {
            val pos = path[i]
            if (!isValidPosition(pos)) return false
            if (!seen.add(pos)) return false
            if (i > 0 && !isAdjacent(path[i - 1], pos)) return false
        }
        return true
    }

    fun allPositions(): List<BoardPosition> {
        val result = ArrayList<BoardPosition>(TOTAL_TILES)
        for (col in 0 until COLUMN_COUNT) {
            for (row in 0 until COLUMN_HEIGHTS[col]) {
                result.add(BoardPosition(col, row))
            }
        }
        return result
    }

    /**
     * Computes shortest-path BFS hop distances from [origin] across all 52 tiles of the
     * staggered 6-neighbor grid.
     *
     * Used for the Game-Over rot wave so the fatal bottom-row tile starts at distance 0
     * and distant tiles are reached last.
     */
    fun waveDistancesFrom(origin: BoardPosition): Map<BoardPosition, Int> {
        if (!isValidPosition(origin)) return emptyMap()
        val distances = LinkedHashMap<BoardPosition, Int>(TOTAL_TILES)
        val queue = ArrayDeque<BoardPosition>(TOTAL_TILES)
        distances[origin] = 0
        queue.addLast(origin)

        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val nextDist = distances.getValue(current) + 1
            for (neighbor in neighborsOf(current)) {
                if (!distances.containsKey(neighbor)) {
                    distances[neighbor] = nextDist
                    queue.addLast(neighbor)
                }
            }
        }
        return distances
    }
}
