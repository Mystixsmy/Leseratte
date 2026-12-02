package de.leseratte.game.domain.engine

import de.leseratte.game.domain.model.BoardPosition
import de.leseratte.game.domain.model.LetterConfig
import de.leseratte.game.domain.model.Tile
import de.leseratte.game.domain.model.TileType
import kotlin.random.Random

data class BoardRefreshResult(
    val board: List<List<Tile>>,
    val nextTileId: Long,
    val addedRottenCount: Int
)

/**
 * Responsible for generating the initial 52-tile board with balanced vowels,
 * applying gravity and spawning bonus tiles after word submission, and executing
 * the safe Refresh ("Neu mischen") mechanic.
 */
object BoardGenerator {

    private const val MIN_VOWEL_RATIO: Double = 0.34
    private const val MAX_VOWEL_RATIO: Double = 0.54

    fun generateInitialBoard(
        nextTileIdStart: Long = 1L,
        random: Random = Random.Default
    ): Pair<List<List<Tile>>, Long> {
        var nextId = nextTileIdStart
        val mutableCols = ArrayList<MutableList<Tile>>(BoardGeometry.COLUMN_COUNT)

        for (col in 0 until BoardGeometry.COLUMN_COUNT) {
            val height = BoardGeometry.columnHeight(col)
            val colTiles = ArrayList<Tile>(height)
            for (row in 0 until height) {
                val spec = LetterConfig.drawRandomLetter(random)
                colTiles.add(
                    Tile(
                        id = nextId++,
                        letter = spec.symbol,
                        points = spec.points,
                        tileType = TileType.NORMAL,
                        col = col,
                        row = row,
                        isLastChance = false
                    )
                )
            }
            mutableCols.add(colTiles)
        }

        val allMutablePositions = BoardGeometry.allPositions()
        balanceVowels(mutableCols, allMutablePositions, random)

        return mutableCols.map { it.toList() } to nextId
    }

    /**
     * Removes [removedPositions], lets tiles above drop down (gravity), fills the tops
     * of columns with new normal tiles, and transforms one of the newly spawned top tiles
     * into [bonusTypeToSpawn] when non-null (earned by 5, 6, or 7+ letter words).
     */
    fun refillAfterRemoval(
        board: List<List<Tile>>,
        removedPositions: Set<BoardPosition>,
        bonusTypeToSpawn: TileType?,
        nextTileIdStart: Long,
        random: Random
    ): Pair<List<List<Tile>>, Long> {
        var nextId = nextTileIdStart
        val mutableCols = ArrayList<MutableList<Tile>>(BoardGeometry.COLUMN_COUNT)
        val newlySpawnedPositions = ArrayList<BoardPosition>()

        for (col in 0 until BoardGeometry.COLUMN_COUNT) {
            val expectedHeight = BoardGeometry.columnHeight(col)
            val surviving = ArrayList<Tile>(expectedHeight)

            for (tile in board[col]) {
                if (tile.position !in removedPositions) {
                    surviving.add(tile.copy(col = col, row = surviving.size))
                }
            }

            while (surviving.size < expectedHeight) {
                val newRow = surviving.size
                val spec = LetterConfig.drawRandomLetter(random)
                surviving.add(
                    Tile(
                        id = nextId++,
                        letter = spec.symbol,
                        points = spec.points,
                        tileType = TileType.NORMAL,
                        col = col,
                        row = newRow,
                        isLastChance = false
                    )
                )
                newlySpawnedPositions.add(BoardPosition(col, newRow))
            }

            mutableCols.add(surviving)
        }

        if (newlySpawnedPositions.isNotEmpty()) {
            balanceVowels(mutableCols, newlySpawnedPositions, random)
        }

        if (bonusTypeToSpawn != null && bonusTypeToSpawn.isBonus && newlySpawnedPositions.isNotEmpty()) {
            val bonusPos = newlySpawnedPositions[random.nextInt(newlySpawnedPositions.size)]
            val target = mutableCols[bonusPos.col][bonusPos.row]
            mutableCols[bonusPos.col][bonusPos.row] = target.copy(tileType = bonusTypeToSpawn)
        }

        return mutableCols.map { it.toList() } to nextId
    }

    /**
     * Executes the Refresh ("Neu mischen") mechanic (caller must ensure `canRefresh == true`):
     * 1. Processes each column from bottom to top (`row = 1 until height`), dropping every existing
     *    ROTTEN tile down by exactly 1 row (`row -> row - 1`) without overwriting stacked rotten tiles.
     *    Any rotten tile landing on `row == 0` enters Last Chance (`isLastChance = true`) without
     *    triggering immediate Game Over.
     * 2. All remaining unoccupied positions are freshly rolled / refilled (unmoved bonus tiles keep
     *    their bonus type; vacated rotten slots receive fresh NORMAL tiles with unique IDs).
     * 3. Additional rotten tiles are spawned (2 in levels 1–3, 3 in levels 4+), strictly on free
     *    NORMAL tiles in upper rows (`row >= SAFE_SPAWN_MIN_ROW`, never on `row == 0`).
     */
    fun refreshBoard(
        board: List<List<Tile>>,
        level: Int,
        nextTileIdStart: Long,
        random: Random
    ): BoardRefreshResult {
        var nextId = nextTileIdStart
        val mutableCols = ArrayList<MutableList<Tile>>(BoardGeometry.COLUMN_COUNT)
        val refreshedPositions = ArrayList<BoardPosition>()

        for (col in 0 until BoardGeometry.COLUMN_COUNT) {
            val height = BoardGeometry.columnHeight(col)
            val nextCol = arrayOfNulls<Tile>(height)

            // 1. Move existing rotten tiles down 1 row (bottom-to-top so stacked rotten tiles stay intact).
            for (row in 0 until height) {
                val existing = board[col][row]
                if (existing.isRotten) {
                    val targetRow = (row - 1).coerceAtLeast(0)
                    nextCol[targetRow] = existing.copy(
                        col = col,
                        row = targetRow,
                        isLastChance = (targetRow == 0)
                    )
                }
            }

            // 2. Roll fresh letters for all remaining positions not occupied by a dropped rotten tile.
            val colTiles = ArrayList<Tile>(height)
            for (row in 0 until height) {
                val movedRotten = nextCol[row]
                if (movedRotten != null) {
                    colTiles.add(movedRotten)
                } else {
                    val original = board[col][row]
                    val spec = drawDifferentLetter(original.letter, random)
                    val refreshedTile = if (original.isRotten) {
                        // Original rotten tile moved down and kept its id; mint a fresh NORMAL tile here.
                        Tile(
                            id = nextId++,
                            letter = spec.symbol,
                            points = spec.points,
                            tileType = TileType.NORMAL,
                            col = col,
                            row = row,
                            isLastChance = false
                        )
                    } else {
                        original.copy(
                            letter = spec.symbol,
                            points = spec.points,
                            col = col,
                            row = row,
                            isLastChance = false
                        )
                    }
                    colTiles.add(refreshedTile)
                    refreshedPositions.add(BoardPosition(col, row))
                }
            }
            mutableCols.add(colTiles)
        }

        if (refreshedPositions.isNotEmpty()) {
            balanceVowels(mutableCols, refreshedPositions, random)
        }

        val rottenToAdd = RottenTileEngine.refreshRottenCount(level)
        val (boardWithNewRotten, addedCount) = RottenTileEngine.spawnRottenTilesInUpperRows(
            board = mutableCols.map { it.toList() },
            count = rottenToAdd,
            random = random,
            preferTopRow = false
        )

        return BoardRefreshResult(
            board = boardWithNewRotten,
            nextTileId = nextId,
            addedRottenCount = addedCount
        )
    }

    private fun drawDifferentLetter(previousLetter: String, random: Random) =
        generateSequence { LetterConfig.drawRandomLetter(random) }
            .take(4)
            .firstOrNull { it.symbol != previousLetter }
            ?: LetterConfig.drawRandomLetter(random)

    private fun balanceVowels(
        mutableCols: List<MutableList<Tile>>,
        adjustablePositions: List<BoardPosition>,
        random: Random
    ) {
        val totalTiles = BoardGeometry.TOTAL_TILES
        val minVowels = (totalTiles * MIN_VOWEL_RATIO).toInt()
        val maxVowels = (totalTiles * MAX_VOWEL_RATIO).toInt()

        var vowelCount = 0
        for (col in mutableCols) {
            for (tile in col) {
                if (LetterConfig.isVowel(tile.letter)) vowelCount++
            }
        }

        if (vowelCount < minVowels) {
            val consonantCandidates = adjustablePositions
                .filter { pos -> !LetterConfig.isVowel(mutableCols[pos.col][pos.row].letter) }
                .toMutableList()
            while (vowelCount < minVowels && consonantCandidates.isNotEmpty()) {
                val pickIdx = random.nextInt(consonantCandidates.size)
                val pos = consonantCandidates.removeAt(pickIdx)
                val vowelSpec = LetterConfig.drawRandomPrimaryVowel(random)
                val old = mutableCols[pos.col][pos.row]
                mutableCols[pos.col][pos.row] = old.copy(
                    letter = vowelSpec.symbol,
                    points = vowelSpec.points
                )
                vowelCount++
            }
        } else if (vowelCount > maxVowels) {
            val vowelCandidates = adjustablePositions
                .filter { pos -> LetterConfig.isVowel(mutableCols[pos.col][pos.row].letter) }
                .toMutableList()
            while (vowelCount > maxVowels && vowelCandidates.isNotEmpty()) {
                val pickIdx = random.nextInt(vowelCandidates.size)
                val pos = vowelCandidates.removeAt(pickIdx)
                val consonantSpec = LetterConfig.drawRandomConsonant(random)
                val old = mutableCols[pos.col][pos.row]
                mutableCols[pos.col][pos.row] = old.copy(
                    letter = consonantSpec.symbol,
                    points = consonantSpec.points
                )
                vowelCount--
            }
        }
    }
}
