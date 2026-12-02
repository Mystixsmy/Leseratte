package de.leseratte.game.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import de.leseratte.game.domain.engine.BoardGeometry
import de.leseratte.game.domain.model.BoardPosition
import de.leseratte.game.domain.model.GamePhase
import de.leseratte.game.domain.model.Tile
import de.leseratte.game.ui.theme.DangerRed
import de.leseratte.game.ui.theme.DangerRedBright
import de.leseratte.game.ui.theme.LibraryOakDark
import de.leseratte.game.ui.theme.LibraryOakDeep
import de.leseratte.game.ui.theme.LibraryOakMedium
import de.leseratte.game.ui.theme.LibraryWoodTrim
import de.leseratte.game.ui.theme.SelectionAmber
import de.leseratte.game.ui.theme.SelectionGlow
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Classic staggered 7-column word-puzzle board (column heights 7-8-7-8-7-8-7, 52 tiles total).
 *
 * Features:
 * - Supports both tapping individual tiles and smooth drag/swipe selection with backtracking
 * - Glowing amber connection lines between selected tiles
 * - Smooth spring falling animations (keyed by stable `tile.id`) and shuffle pulse animation
 * - Warm oak bookshelf frame with danger floor indicator when a Last Chance tile sits on `row == 0`
 */
@Composable
fun HexBoardView(
    board: List<List<Tile>>,
    selectedPath: List<BoardPosition>,
    hasLastChanceDanger: Boolean,
    refreshCount: Int,
    onTileTapped: (BoardPosition) -> Unit,
    onTileDragEnter: (BoardPosition) -> Unit,
    modifier: Modifier = Modifier,
    phase: GamePhase = GamePhase.PLAYING,
    rotWaveDistances: Map<BoardPosition, Int> = emptyMap(),
    maxRotWaveDistance: Int = 0,
    rotWaveDurationMs: Long = 1_800L,
    onSkipGameOverAnimation: () -> Unit = {}
) {
    val latestOnDragEnter by rememberUpdatedState(onTileDragEnter)
    val latestOnTileTapped by rememberUpdatedState(onTileTapped)
    val latestOnSkip by rememberUpdatedState(onSkipGameOverAnimation)
    val latestPhase by rememberUpdatedState(phase)

    // Synchronized Game-Over rot wave progress (0f -> 1f over ~1.8s, resets cleanly on PLAYING)
    val rotWaveProgress = remember { Animatable(0f) }
    LaunchedEffect(phase, rotWaveDurationMs) {
        when (phase) {
            GamePhase.PLAYING -> rotWaveProgress.snapTo(0f)
            GamePhase.GAME_OVER_ANIMATING -> {
                rotWaveProgress.snapTo(0f)
                val duration = rotWaveDurationMs.toInt().coerceAtLeast(1)
                rotWaveProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = duration, easing = LinearEasing)
                )
            }
            GamePhase.GAME_OVER -> rotWaveProgress.snapTo(1f)
        }
    }

    // Gentle shuffle bounce when board is refreshed
    val shuffleScale = remember { Animatable(1f) }
    LaunchedEffect(refreshCount) {
        if (refreshCount > 0) {
            shuffleScale.snapTo(0.84f)
            shuffleScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium)
            )
        }
    }

    // Bottom danger strip glow when any rotten tile is in Last Chance state
    val dangerStripAlpha: Float = if (hasLastChanceDanger) {
        val transition = rememberInfiniteTransition(label = "shelfDangerFloor")
        val alpha by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.92f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 550, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dangerFloorAlpha"
        )
        alpha
    } else {
        0f
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("hex_board")
    ) {
        val density = LocalDensity.current
        val containerWidthPx = with(density) { maxWidth.toPx() }
        val containerHeightPx = with(density) { maxHeight.toPx() }

        val framePadPx = minOf(containerWidthPx, containerHeightPx) * 0.032f
        val innerWidthPx = (containerWidthPx - framePadPx * 2f).coerceAtLeast(1f)
        val innerHeightPx = (containerHeightPx - framePadPx * 2f).coerceAtLeast(1f)

        val colStepRatio = 1.045f
        val rowStepRatio = 1.02f
        val totalGridUnitsX = (BoardGeometry.COLUMN_COUNT - 1) * colStepRatio + 1f
        val totalGridUnitsY = 7f * rowStepRatio + 1f

        val tileSizePx = minOf(
            innerWidthPx / totalGridUnitsX,
            innerHeightPx / totalGridUnitsY
        ).coerceAtLeast(24f)

        val tileSizeDp = with(density) { tileSizePx.toDp() }
        val colStepPx = tileSizePx * colStepRatio
        val rowStepPx = tileSizePx * rowStepRatio

        val gridWidthPx = (BoardGeometry.COLUMN_COUNT - 1) * colStepPx + tileSizePx
        val gridHeightPx = 7f * rowStepPx + tileSizePx

        val originX = (containerWidthPx - gridWidthPx) / 2f
        val originY = (containerHeightPx - gridHeightPx) / 2f

        val metrics = remember(originX, originY, tileSizePx, colStepPx, rowStepPx) {
            BoardLayoutMetrics(
                originX = originX,
                originY = originY,
                tileSizePx = tileSizePx,
                colStepPx = colStepPx,
                rowStepPx = rowStepPx
            )
        }

        val selectedSet = remember(selectedPath) { selectedPath.toSet() }

        // Background wooden shelf frame + bottom danger floor strip
        Canvas(modifier = Modifier.fillMaxSize()) {
            val outerCorner = CornerRadius(24f, 24f)
            val innerCorner = CornerRadius(18f, 18f)

            // Outer oak trim
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(LibraryOakMedium, LibraryOakDark, LibraryOakDeep)
                ),
                cornerRadius = outerCorner
            )
            drawRoundRect(
                color = LibraryWoodTrim,
                cornerRadius = outerCorner,
                style = Stroke(width = 4f)
            )

            // Recessed dark library tray
            val trayMargin = (framePadPx * 0.65f).coerceAtLeast(8f)
            drawRoundRect(
                color = LibraryOakDeep,
                topLeft = Offset(trayMargin, trayMargin),
                size = Size(size.width - trayMargin * 2f, size.height - trayMargin * 2f),
                cornerRadius = innerCorner
            )

            // Subtle bookshelf back-panel plank lines
            val plankCount = 5
            for (i in 1 until plankCount) {
                val y = trayMargin + ((size.height - trayMargin * 2f) / plankCount) * i
                drawLine(
                    color = LibraryOakDark.copy(alpha = 0.55f),
                    start = Offset(trayMargin + 6f, y),
                    end = Offset(size.width - trayMargin - 6f, y),
                    strokeWidth = 2f
                )
            }

            // Bottom shelf floor bar (glows red on Last Chance danger!)
            val floorY = size.height - trayMargin - 4f
            if (hasLastChanceDanger) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            DangerRed.copy(alpha = dangerStripAlpha * 0.4f),
                            DangerRedBright.copy(alpha = dangerStripAlpha),
                            DangerRed.copy(alpha = dangerStripAlpha * 0.4f)
                        )
                    ),
                    topLeft = Offset(trayMargin + 8f, floorY - 6f),
                    size = Size(size.width - (trayMargin + 8f) * 2f, 10f),
                    cornerRadius = CornerRadius(5f, 5f)
                )
            } else {
                drawLine(
                    color = LibraryWoodTrim.copy(alpha = 0.45f),
                    start = Offset(trayMargin + 12f, floorY),
                    end = Offset(size.width - trayMargin - 12f, floorY),
                    strokeWidth = 3f,
                    cap = StrokeCap.Round
                )
            }
        }

        // Drag gesture layer covering the board without interfering with single-tap TileView clicks
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(metrics) {
                    detectDragGestures(
                        onDragStart = { startOffset ->
                            if (latestPhase != GamePhase.PLAYING) return@detectDragGestures
                            metrics.hitTest(startOffset, radiusFraction = 0.48f)?.let { pos ->
                                latestOnDragEnter(pos)
                            }
                        },
                        onDrag = { change, _ ->
                            if (latestPhase != GamePhase.PLAYING) return@detectDragGestures
                            metrics.hitTest(change.position, radiusFraction = 0.43f)?.let { pos ->
                                latestOnDragEnter(pos)
                            }
                        }
                    )
                }
        ) {
            // Render all 52 tiles with smooth vertical fall animation keyed by stable tile ID
            val allTiles = remember(board) { board.flatten() }
            val currentWave = rotWaveProgress.value
            for (tile in allTiles) {
                key(tile.id) {
                    val targetTopLeft = metrics.topLeftOf(tile.position)
                    val animatedY by animateFloatAsState(
                        targetValue = targetTopLeft.y,
                        animationSpec = spring(
                            dampingRatio = 0.72f,
                            stiffness = Spring.StiffnessMediumLow
                        ),
                        label = "tileFallY_${tile.id}"
                    )

                    val tileRotProgress = if (phase == GamePhase.PLAYING) {
                        0f
                    } else {
                        val dist = rotWaveDistances[tile.position] ?: maxRotWaveDistance
                        val tileStart = if (maxRotWaveDistance <= 0) {
                            0f
                        } else {
                            (dist.toFloat() / maxRotWaveDistance.toFloat()) * 0.78f
                        }
                        val tileSpan = 0.22f
                        ((currentWave - tileStart) / tileSpan).coerceIn(0f, 1f)
                    }

                    TileView(
                        tile = tile,
                        tileSize = tileSizeDp,
                        isSelected = tile.position in selectedSet,
                        shufflePulseScale = shuffleScale.value,
                        rotWaveProgress = tileRotProgress,
                        onClick = { latestOnTileTapped(tile.position) },
                        modifier = Modifier.offset {
                            IntOffset(
                                x = targetTopLeft.x.roundToInt(),
                                y = animatedY.roundToInt()
                            )
                        }
                    )
                }
            }

            // Visible glowing amber connection lines drawn over tile edges along selectedPath
            if (selectedPath.size >= 2 && phase == GamePhase.PLAYING) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    for (i in 0 until selectedPath.lastIndex) {
                        val start = metrics.centerOf(selectedPath[i])
                        val end = metrics.centerOf(selectedPath[i + 1])

                        // Shorten segment slightly so letters in tile centers stay 100% unobstructed
                        val dx = end.x - start.x
                        val dy = end.y - start.y
                        val dist = hypot(dx, dy).coerceAtLeast(1f)
                        val trim = metrics.tileSizePx * 0.30f
                        val segStart = Offset(start.x + dx / dist * trim, start.y + dy / dist * trim)
                        val segEnd = Offset(end.x - dx / dist * trim, end.y - dy / dist * trim)

                        // Soft golden outer glow
                        drawLine(
                            color = SelectionGlow.copy(alpha = 0.45f),
                            start = segStart,
                            end = segEnd,
                            strokeWidth = metrics.tileSizePx * 0.16f,
                            cap = StrokeCap.Round
                        )
                        // Crisp amber core connector
                        drawLine(
                            color = SelectionAmber,
                            start = segStart,
                            end = segEnd,
                            strokeWidth = metrics.tileSizePx * 0.085f,
                            cap = StrokeCap.Round
                        )
                    }
                }
            }

            // Full-board tap-to-skip overlay active only during the Game-Over rot wave
            if (phase == GamePhase.GAME_OVER_ANIMATING) {
                val skipInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("skip_game_over_overlay")
                        .clickable(
                            interactionSource = skipInteraction,
                            indication = null,
                            onClick = { latestOnSkip() }
                        )
                )
            }
        }
    }
}

private data class BoardLayoutMetrics(
    val originX: Float,
    val originY: Float,
    val tileSizePx: Float,
    val colStepPx: Float,
    val rowStepPx: Float
) {
    fun topLeftOf(pos: BoardPosition): Offset {
        val x = originX + pos.col * colStepPx
        val yRowsFromTop = if (pos.col % 2 == 1) {
            (7 - pos.row).toFloat()
        } else {
            6.5f - pos.row
        }
        val y = originY + yRowsFromTop * rowStepPx
        return Offset(x, y)
    }

    fun centerOf(pos: BoardPosition): Offset {
        val tl = topLeftOf(pos)
        return Offset(tl.x + tileSizePx / 2f, tl.y + tileSizePx / 2f)
    }

    fun hitTest(pointer: Offset, radiusFraction: Float): BoardPosition? {
        val maxRadius = tileSizePx * radiusFraction
        var bestPos: BoardPosition? = null
        var bestDist = maxRadius
        for (col in 0 until BoardGeometry.COLUMN_COUNT) {
            val height = BoardGeometry.columnHeight(col)
            for (row in 0 until height) {
                val pos = BoardPosition(col, row)
                val center = centerOf(pos)
                val dist = hypot(pointer.x - center.x, pointer.y - center.y)
                if (dist <= bestDist) {
                    bestDist = dist
                    bestPos = pos
                }
            }
        }
        return bestPos
    }
}
