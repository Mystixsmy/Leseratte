package de.leseratte.game.domain.engine

import de.leseratte.game.domain.model.BoardPosition
import de.leseratte.game.domain.model.GameBalancing
import de.leseratte.game.domain.model.LetterConfig
import de.leseratte.game.domain.model.Tile
import de.leseratte.game.domain.model.TileType
import kotlin.random.Random

/**
 * Controls rotten tile ("Schimmel-Seiten") spawn probabilities, downward eating,
 * and the "Last Chance" (`isLastChance`) warning / Game Over mechanic.
 */
object RottenTileEngine {

    /**
     * Newly spawned rotten tiles (especially during board refresh) must never appear
     * in the bottom danger rows (`row < 4`).
     */
    const val SAFE_SPAWN_MIN_ROW: Int = GameBalancing.SAFE_ROTTEN_SPAWN_MIN_ROW

    /**
     * Probability that submitting a valid word of [wordLength] at [level] spawns a rotten tile,
     * configured centrally in [GameBalancing].
     */
    fun spawnProbability(wordLength: Int, level: Int): Double =
        GameBalancing.rottenSpawnProbability(wordLength, level)

    fun shouldSpawnRottenTile(wordLength: Int, level: Int, random: Random): Boolean {
        val probability = spawnProbability(wordLength, level)
        if (probability <= 0.0) return false
        return random.nextDouble() < probability
    }

    /**
     * Number of new rotten tiles added when the player triggers a board refresh.
     */
    fun refreshRottenCount(level: Int): Int =
        GameBalancing.refreshRottenCount(level)

    /**
     * Checks whether any rotten tile that was ALREADY in the Last Chance state (`isLastChance == true`)
     * before this turn survived because it was NOT included in [removedPositions].
     *
     * If non-null, the player failed to rescue that tile in time -> Game Over.
     */
    fun findIgnoredLastChanceTile(
        boardBeforeMove: List<List<Tile>>,
        removedPositions: Set<BoardPosition>
    ): Tile? {
        for (col in boardBeforeMove) {
            for (tile in col) {
                if (tile.isRotten && tile.isLastChance && tile.position !in removedPositions) {
                    return tile
                }
            }
        }
        return null
    }

    /**
     * Advances all pre-existing rotten tiles (those whose IDs are in [preExistingRottenIds])
     * after word removal and gravity have been applied.
     *
     * Rules:
     * - A rotten tile that is now on `row > 0` eats the tile directly below it (`row - 1`),
     *   moves down to `row - 1`, pulls all tiles above it down by 1, and spawns a fresh normal
     *   tile at the top of that column. (If the tile directly below is itself rotten, it does
     *   not destroy that other rotten tile.)
     * - If a rotten tile reaches `row == 0` for the first time (either by gravity during this
     *   turn or by eating down from `row == 1`), it does NOT immediately cause Game Over;
     *   instead it transitions to `isLastChance = true`.
     */
    fun advanceRottenTiles(
        board: List<List<Tile>>,
        preExistingRottenIds: Set<Long>,
        nextTileIdStart: Long,
        random: Random
    ): Pair<List<List<Tile>>, Long> {
        var nextTileId = nextTileIdStart
        val updatedColumns = ArrayList<List<Tile>>(BoardGeometry.COLUMN_COUNT)

        for (colIdx in 0 until BoardGeometry.COLUMN_COUNT) {
            val colTiles = board[colIdx].toMutableList()
            val processedIds = HashSet<Long>()
            val expectedHeight = BoardGeometry.columnHeight(colIdx)

            var rowIdx = 0
            while (rowIdx < colTiles.size) {
                val tile = colTiles[rowIdx]
                if (tile.isRotten && tile.id in preExistingRottenIds && processedIds.add(tile.id)) {
                    if (rowIdx == 0) {
                        // Landed on row 0 via gravity this turn -> enter Last Chance warning.
                        colTiles[0] = tile.copy(col = colIdx, row = 0, isLastChance = true)
                        rowIdx++
                    } else {
                        val tileBelow = colTiles[rowIdx - 1]
                        if (!tileBelow.isRotten) {
                            // Eat the tile directly underneath and move down 1 row.
                            colTiles.removeAt(rowIdx - 1)
                            val newRow = rowIdx - 1
                            colTiles[newRow] = tile.copy(
                                col = colIdx,
                                row = newRow,
                                isLastChance = (newRow == 0)
                            )
                            val spec = LetterConfig.drawRandomLetter(random)
                            colTiles.add(
                                Tile(
                                    id = nextTileId++,
                                    letter = spec.symbol,
                                    points = spec.points,
                                    tileType = TileType.NORMAL,
                                    col = colIdx,
                                    row = expectedHeight - 1,
                                    isLastChance = false
                                )
                            )
                            // Because index shifted left by 1, do not increment rowIdx so the
                            // tile originally at rowIdx + 1 (now at rowIdx) is inspected next.
                        } else {
                            rowIdx++
                        }
                    }
                } else {
                    rowIdx++
                }
            }

            // Re-sync coordinates for every tile in the column.
            val normalizedCol = colTiles.mapIndexed { idx, tile ->
                val lastChance = if (tile.isRotten && idx == 0) tile.isLastChance else false
                tile.copy(col = colIdx, row = idx, isLastChance = lastChance)
            }
            updatedColumns.add(normalizedCol)
        }

        return updatedColumns to nextTileId
    }

    /**
     * Converts up to [count] eligible `NORMAL` tiles in upper rows (`row >= SAFE_SPAWN_MIN_ROW`)
     * into `ROTTEN` tiles (never overwriting existing rotten or bonus tiles).
     *
     * When [preferTopRow] is true (standard post-word spawn), top-row normal tiles are preferred
     * first, falling back to remaining `row >= SAFE_SPAWN_MIN_ROW` normal tiles if needed.
     *
     * Returns the updated board and the exact number of newly converted rotten tiles.
     */
    fun spawnRottenTilesInUpperRows(
        board: List<List<Tile>>,
        count: Int,
        random: Random,
        preferTopRow: Boolean = true
    ): Pair<List<List<Tile>>, Int> {
        if (count <= 0) return board to 0

        val mutableBoard = board.map { it.toMutableList() }
        var spawned = 0

        repeat(count) {
            val topCandidates = ArrayList<BoardPosition>()
            val upperCandidates = ArrayList<BoardPosition>()

            for (col in 0 until BoardGeometry.COLUMN_COUNT) {
                val topRow = BoardGeometry.columnHeight(col) - 1
                for (row in SAFE_SPAWN_MIN_ROW..topRow) {
                    val tile = mutableBoard[col][row]
                    if (tile.tileType == TileType.NORMAL) {
                        if (row == topRow) {
                            topCandidates.add(BoardPosition(col, row))
                        }
                        upperCandidates.add(BoardPosition(col, row))
                    }
                }
            }

            val pool = if (preferTopRow && topCandidates.isNotEmpty()) {
                topCandidates
            } else {
                upperCandidates
            }

            if (pool.isEmpty()) return mutableBoard.map { it.toList() } to spawned

            val chosen = pool[random.nextInt(pool.size)]
            val original = mutableBoard[chosen.col][chosen.row]
            mutableBoard[chosen.col][chosen.row] = original.copy(
                tileType = TileType.ROTTEN,
                isLastChance = false
            )
            spawned++
        }

        return mutableBoard.map { it.toList() } to spawned
    }
}
