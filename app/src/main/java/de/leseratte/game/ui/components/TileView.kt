package de.leseratte.game.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.leseratte.game.domain.model.Tile
import de.leseratte.game.domain.model.TileType
import de.leseratte.game.ui.theme.BerryLeafGreen
import de.leseratte.game.ui.theme.BerryRuby
import de.leseratte.game.ui.theme.BerryRubyDark
import de.leseratte.game.ui.theme.BerryRubyLight
import de.leseratte.game.ui.theme.CheeseBorder
import de.leseratte.game.ui.theme.CheeseGold
import de.leseratte.game.ui.theme.CheeseGoldLight
import de.leseratte.game.ui.theme.CheeseHoleGold
import de.leseratte.game.ui.theme.CrystalCrownGold
import de.leseratte.game.ui.theme.CrystalSapphire
import de.leseratte.game.ui.theme.CrystalSapphireDark
import de.leseratte.game.ui.theme.CrystalSapphireLight
import de.leseratte.game.ui.theme.DangerRed
import de.leseratte.game.ui.theme.DangerRedBright
import de.leseratte.game.ui.theme.InkDarkBrown
import de.leseratte.game.ui.theme.InkSoftBrown
import de.leseratte.game.ui.theme.ParchmentCream
import de.leseratte.game.ui.theme.ParchmentEdge
import de.leseratte.game.ui.theme.ParchmentLight
import de.leseratte.game.ui.theme.RottenCrackColor
import de.leseratte.game.ui.theme.RottenLetterLight
import de.leseratte.game.ui.theme.RottenMoldBrown
import de.leseratte.game.ui.theme.RottenMoldDark
import de.leseratte.game.ui.theme.RottenSporeOlive
import de.leseratte.game.ui.theme.SelectionAmber
import de.leseratte.game.ui.theme.SelectionGlow
import kotlin.math.PI
import kotlin.math.sin

private val RotWaveGreenBrownTop = Color(0xFF3F4C2A)
private val RotWaveDarkMid = Color(0xFF2B261C)
private val RotWaveDarkBottom = Color(0xFF191611)
private val RotWaveMoldPatch = Color(0xFF6B823E)
private val RotWaveMoldDeep = Color(0xFF445426)

/**
 * Renders a single Leseratte tile completely via Jetpack Compose Canvas & Text:
 * - NORMAL: Warm parchment tile with dark brown letter and point value
 * - BONUS_CHEESE: Golden Emmentaler cheese tile with edge holes (x1.5)
 * - BONUS_BERRY: Ruby berry tile with drawn berry cluster emblem (x2.0)
 * - BONUS_CRYSTAL: Sapphire crystal tile with facet sparkle & golden crown (x3.0)
 * - ROTTEN: Cracked moldy tile with hazard icon and red pulse animation on Last Chance
 * - [rotWaveProgress]: 0f..1f animation progress during the Game-Over rot wave
 */
@Composable
fun TileView(
    tile: Tile,
    tileSize: Dp,
    isSelected: Boolean,
    shufflePulseScale: Float = 1f,
    rotWaveProgress: Float = 0f,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clampedRotWave = rotWaveProgress.coerceIn(0f, 1f)
    val selectionScale by animateFloatAsState(
        targetValue = if (isSelected && clampedRotWave == 0f) 1.07f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "tileSelectionScale"
    )

    // Only instantiate infinite transition when a tile is in Last Chance danger during active play
    val lastChancePulse: Float
    val lastChanceWobble: Float
    if (tile.isRotten && tile.isLastChance && clampedRotWave == 0f) {
        val transition = rememberInfiniteTransition(label = "lastChancePulse")
        val pulse by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dangerGlow"
        )
        val wobble by transition.animateFloat(
            initialValue = -2.2f,
            targetValue = 2.2f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dangerWobble"
        )
        lastChancePulse = pulse
        lastChanceWobble = wobble
    } else {
        lastChancePulse = 0f
        lastChanceWobble = 0f
    }

    val waveShiverDeg = if (clampedRotWave in 0.01f..0.99f) {
        sin(clampedRotWave * 4.0 * PI).toFloat() * (1f - clampedRotWave) * 5.5f
    } else {
        0f
    }
    val waveSinkScale = 1f - 0.055f * clampedRotWave

    val effectiveScale = selectionScale * (if (tile.isRotten) 1f else shufflePulseScale) * waveSinkScale
    val density = LocalDensity.current
    val tileSizePx = with(density) { tileSize.toPx() }
    val waveSinkTranslationY = tileSizePx * 0.05f * clampedRotWave
    val letterFontSp = with(density) {
        val factor = if (tile.letter.length > 1) 0.37f else 0.47f
        (tileSizePx * factor).toSp()
    }
    val pointsFontSp = with(density) { (tileSizePx * 0.19f).toSp() }
    val badgeFontSp = with(density) { (tileSizePx * 0.165f).toSp() }

    val baseLetterColor = when (tile.tileType) {
        TileType.NORMAL, TileType.BONUS_CHEESE -> InkDarkBrown
        TileType.BONUS_BERRY, TileType.BONUS_CRYSTAL -> ParchmentCream
        TileType.ROTTEN -> RottenLetterLight
    }
    val basePointsColor = when (tile.tileType) {
        TileType.NORMAL -> InkSoftBrown
        TileType.BONUS_CHEESE -> Color(0xFF5A3904)
        TileType.BONUS_BERRY, TileType.BONUS_CRYSTAL -> ParchmentCream.copy(alpha = 0.92f)
        TileType.ROTTEN -> RottenLetterLight.copy(alpha = 0.8f)
    }
    val letterColor = lerp(baseLetterColor, RottenLetterLight.copy(alpha = 0.56f), clampedRotWave)
    val pointsColor = lerp(basePointsColor, RottenLetterLight.copy(alpha = 0.42f), clampedRotWave)

    val tileAccessibilityLabel = buildString {
        append("Buchstabe ${tile.letter}, ${tile.points} Punkte")
        when (tile.tileType) {
            TileType.BONUS_CHEESE -> append(", Goldener Käsestein Mal 1,5")
            TileType.BONUS_BERRY -> append(", Beeren-Stein Mal 2")
            TileType.BONUS_CRYSTAL -> append(", Mäuse-Kristall Mal 3")
            TileType.ROTTEN -> {
                append(", Verfaulter Stein")
                if (tile.isLastChance) append(", Letzte Chance Gefahr")
            }
            TileType.NORMAL -> Unit
        }
        if (isSelected) append(", ausgewählt")
    }

    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .size(tileSize)
            .graphicsLayer {
                scaleX = effectiveScale
                scaleY = effectiveScale
                rotationZ = lastChanceWobble + waveShiverDeg
                translationY = waveSinkTranslationY
            }
            .testTag("tile_${tile.col}_${tile.row}")
            .semantics { contentDescription = tileAccessibilityLabel }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawTileBody(
                tile = tile,
                isSelected = isSelected && clampedRotWave == 0f,
                lastChancePulse = lastChancePulse,
                rotWaveProgress = clampedRotWave
            )
        }

        // Main letter
        Text(
            text = tile.letter,
            color = letterColor,
            fontSize = letterFontSp,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1
        )

        // Small multiplier tag in top-right for bonus tiles
        val multiplierLabel = when (tile.tileType) {
            TileType.BONUS_CHEESE -> "×1,5"
            TileType.BONUS_BERRY -> "×2"
            TileType.BONUS_CRYSTAL -> "×3"
            else -> null
        }
        if (multiplierLabel != null) {
            Text(
                text = multiplierLabel,
                color = if (tile.tileType == TileType.BONUS_CHEESE) InkDarkBrown else CrystalCrownGold,
                fontSize = badgeFontSp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 3.dp, end = 4.dp)
            )
        }

        // Point value in bottom-right corner
        Text(
            text = tile.points.toString(),
            color = pointsColor,
            fontSize = pointsFontSp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 3.dp, end = 5.dp)
        )
    }
}

private fun DrawScope.drawTileBody(
    tile: Tile,
    isSelected: Boolean,
    lastChancePulse: Float,
    rotWaveProgress: Float
) {
    val w = size.width
    val h = size.height
    val inset = w * 0.045f
    val rectSize = Size(w - inset * 2f, h - inset * 2f)
    val topLeft = Offset(inset, inset)
    val corner = CornerRadius(w * 0.20f, h * 0.20f)

    // Pulsing outer danger halo for Last Chance rotten tile
    if (tile.isRotten && tile.isLastChance && rotWaveProgress == 0f) {
        drawRoundRect(
            color = DangerRedBright.copy(alpha = 0.28f + 0.42f * lastChancePulse),
            topLeft = Offset(0f, 0f),
            size = Size(w, h),
            cornerRadius = CornerRadius(w * 0.24f, h * 0.24f)
        )
    }

    // Subtle tile drop shadow
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.34f),
        topLeft = Offset(inset, inset + h * 0.04f),
        size = rectSize,
        cornerRadius = corner
    )

    // Base fill & specialized artwork per TileType
    when (tile.tileType) {
        TileType.NORMAL -> drawNormalParchmentTile(topLeft, rectSize, corner)
        TileType.BONUS_CHEESE -> drawCheeseTile(topLeft, rectSize, corner)
        TileType.BONUS_BERRY -> drawBerryTile(topLeft, rectSize, corner)
        TileType.BONUS_CRYSTAL -> drawCrystalTile(topLeft, rectSize, corner)
        TileType.ROTTEN -> drawRottenTile(topLeft, rectSize, corner, tile.isLastChance, lastChancePulse)
    }

    // Top inner gloss rim for tactile depth (fades as mold overtakes the tile)
    if (rotWaveProgress < 1f) {
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.28f * (1f - rotWaveProgress)), Color.Transparent),
                startY = topLeft.y,
                endY = topLeft.y + rectSize.height * 0.32f
            ),
            topLeft = topLeft,
            size = rectSize,
            cornerRadius = corner
        )
    }

    // Spreading Game-Over mold overlay (dark greenish-brown gradient + organic mold spots & cracks)
    if (rotWaveProgress > 0f) {
        drawGameOverMoldOverlay(
            topLeft = topLeft,
            rectSize = rectSize,
            corner = corner,
            progress = rotWaveProgress
        )
    }

    // Selection amber highlight & border (highest visual priority when selected)
    if (isSelected) {
        drawRoundRect(
            color = SelectionGlow.copy(alpha = 0.22f),
            topLeft = topLeft,
            size = rectSize,
            cornerRadius = corner
        )
        drawRoundRect(
            color = SelectionAmber,
            topLeft = topLeft,
            size = rectSize,
            cornerRadius = corner,
            style = Stroke(width = w * 0.075f)
        )
        drawRoundRect(
            color = SelectionGlow,
            topLeft = Offset(inset + w * 0.03f, inset + h * 0.03f),
            size = Size(rectSize.width - w * 0.06f, rectSize.height - h * 0.06f),
            cornerRadius = CornerRadius(w * 0.16f, h * 0.16f),
            style = Stroke(width = w * 0.024f)
        )
    } else if (tile.isRotten && tile.isLastChance && rotWaveProgress == 0f) {
        drawRoundRect(
            color = if (lastChancePulse > 0.5f) DangerRedBright else DangerRed,
            topLeft = topLeft,
            size = rectSize,
            cornerRadius = corner,
            style = Stroke(width = w * (0.06f + 0.03f * lastChancePulse))
        )
    }
}

private fun DrawScope.drawGameOverMoldOverlay(
    topLeft: Offset,
    rectSize: Size,
    corner: CornerRadius,
    progress: Float
) {
    val w = rectSize.width
    val h = rectSize.height

    // Dark greenish-brown mold wash
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(
                RotWaveGreenBrownTop.copy(alpha = 0.90f * progress),
                RotWaveDarkMid.copy(alpha = 0.93f * progress),
                RotWaveDarkBottom.copy(alpha = 0.95f * progress)
            ),
            start = topLeft,
            end = Offset(topLeft.x + w, topLeft.y + h)
        ),
        topLeft = topLeft,
        size = rectSize,
        cornerRadius = corner
    )

    // Spreading organic mold patches & spore clusters
    val patches = listOf(
        Triple(0.20f, 0.24f, 0.15f),
        Triple(0.80f, 0.22f, 0.12f),
        Triple(0.18f, 0.78f, 0.14f),
        Triple(0.76f, 0.76f, 0.16f),
        Triple(0.52f, 0.16f, 0.09f)
    )
    for ((idx, patch) in patches.withIndex()) {
        val (fx, fy, fr) = patch
        val radius = w * fr * (0.35f + 0.65f * progress)
        drawCircle(
            color = (if (idx % 2 == 0) RotWaveMoldPatch else RotWaveMoldDeep).copy(alpha = 0.52f * progress),
            radius = radius,
            center = Offset(topLeft.x + w * fx, topLeft.y + h * fy)
        )
    }

    // Creeping dark cracks
    val crackStroke = Stroke(width = w * 0.028f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val crack = Path().apply {
        moveTo(topLeft.x + w * 0.12f, topLeft.y)
        lineTo(topLeft.x + w * 0.24f, topLeft.y + h * 0.24f * progress)
        lineTo(topLeft.x + w * 0.16f, topLeft.y + h * 0.42f * progress)
    }
    drawPath(crack, color = RottenCrackColor.copy(alpha = 0.85f * progress), style = crackStroke)

    // Murky decayed rim border
    drawRoundRect(
        color = RotWaveMoldDeep.copy(alpha = 0.85f * progress),
        topLeft = topLeft,
        size = rectSize,
        cornerRadius = corner,
        style = Stroke(width = w * 0.042f)
    )
}

private fun DrawScope.drawNormalParchmentTile(
    topLeft: Offset,
    rectSize: Size,
    corner: CornerRadius
) {
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(ParchmentCream, ParchmentLight, Color(0xFFEBD9BA)),
            startY = topLeft.y,
            endY = topLeft.y + rectSize.height
        ),
        topLeft = topLeft,
        size = rectSize,
        cornerRadius = corner
    )
    drawRoundRect(
        color = ParchmentEdge,
        topLeft = topLeft,
        size = rectSize,
        cornerRadius = corner,
        style = Stroke(width = rectSize.width * 0.035f)
    )
}

private fun DrawScope.drawCheeseTile(
    topLeft: Offset,
    rectSize: Size,
    corner: CornerRadius
) {
    val w = rectSize.width
    val h = rectSize.height

    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(CheeseGoldLight, CheeseGold, Color(0xFFE5AE1C)),
            start = topLeft,
            end = Offset(topLeft.x + w, topLeft.y + h)
        ),
        topLeft = topLeft,
        size = rectSize,
        cornerRadius = corner
    )

    // Emmentaler holes positioned near edges/corners so the central letter stays crisp & legible
    val holes = listOf(
        Triple(0.18f, 0.22f, 0.105f),
        Triple(0.15f, 0.77f, 0.095f),
        Triple(0.84f, 0.45f, 0.075f),
        Triple(0.50f, 0.14f, 0.065f),
        Triple(0.36f, 0.85f, 0.060f)
    )
    for ((fx, fy, fr) in holes) {
        val center = Offset(topLeft.x + w * fx, topLeft.y + h * fy)
        val radius = w * fr
        // Deep golden hole fill
        drawCircle(
            color = CheeseHoleGold.copy(alpha = 0.85f),
            radius = radius,
            center = center
        )
        // Inner darker shadow crescent at top-left of hole
        drawCircle(
            color = CheeseBorder.copy(alpha = 0.55f),
            radius = radius * 0.78f,
            center = Offset(center.x - radius * 0.14f, center.y - radius * 0.14f)
        )
        // Re-fill inner bottom-right for 3D Emmentaler crater effect
        drawCircle(
            color = CheeseHoleGold,
            radius = radius * 0.72f,
            center = Offset(center.x + radius * 0.1f, center.y + radius * 0.1f)
        )
    }

    drawRoundRect(
        color = CheeseBorder,
        topLeft = topLeft,
        size = rectSize,
        cornerRadius = corner,
        style = Stroke(width = w * 0.045f)
    )
}

private fun DrawScope.drawBerryTile(
    topLeft: Offset,
    rectSize: Size,
    corner: CornerRadius
) {
    val w = rectSize.width
    val h = rectSize.height

    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(BerryRubyLight, BerryRuby, BerryRubyDark),
            start = topLeft,
            end = Offset(topLeft.x + w, topLeft.y + h)
        ),
        topLeft = topLeft,
        size = rectSize,
        cornerRadius = corner
    )

    // Subtle decorative berry cluster emblem in top-left corner
    val bx = topLeft.x + w * 0.19f
    val by = topLeft.y + h * 0.21f
    val r = w * 0.058f

    // Tiny green leaves above the berry cluster
    drawOval(
        color = BerryLeafGreen,
        topLeft = Offset(bx - r * 1.4f, by - r * 2.1f),
        size = Size(r * 1.5f, r * 0.9f)
    )
    drawOval(
        color = BerryLeafGreen,
        topLeft = Offset(bx + r * 0.1f, by - r * 2.0f),
        size = Size(r * 1.4f, r * 0.85f)
    )
    // 3 little glossy berries
    val berries = listOf(
        Offset(bx - r * 0.65f, by - r * 0.1f),
        Offset(bx + r * 0.65f, by - r * 0.1f),
        Offset(bx, by + r * 0.85f)
    )
    for (pos in berries) {
        drawCircle(color = Color(0xFF6B0F2E), radius = r * 1.05f, center = pos)
        drawCircle(color = Color(0xFFFF6E9B), radius = r * 0.82f, center = pos)
        drawCircle(
            color = Color.White.copy(alpha = 0.75f),
            radius = r * 0.28f,
            center = Offset(pos.x - r * 0.25f, pos.y - r * 0.25f)
        )
    }

    drawRoundRect(
        color = Color(0xFFF5A3BE).copy(alpha = 0.75f),
        topLeft = topLeft,
        size = rectSize,
        cornerRadius = corner,
        style = Stroke(width = w * 0.042f)
    )
}

private fun DrawScope.drawCrystalTile(
    topLeft: Offset,
    rectSize: Size,
    corner: CornerRadius
) {
    val w = rectSize.width
    val h = rectSize.height

    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(CrystalSapphireLight, CrystalSapphire, CrystalSapphireDark),
            start = topLeft,
            end = Offset(topLeft.x + w, topLeft.y + h)
        ),
        topLeft = topLeft,
        size = rectSize,
        cornerRadius = corner
    )

    // Subtle geometric sapphire facet highlights
    val facetPath = Path().apply {
        moveTo(topLeft.x + w * 0.15f, topLeft.y)
        lineTo(topLeft.x + w * 0.60f, topLeft.y)
        lineTo(topLeft.x + w * 0.22f, topLeft.y + h * 0.55f)
        close()
    }
    drawPath(facetPath, color = Color.White.copy(alpha = 0.14f))

    val facetPath2 = Path().apply {
        moveTo(topLeft.x + w, topLeft.y + h * 0.35f)
        lineTo(topLeft.x + w, topLeft.y + h * 0.82f)
        lineTo(topLeft.x + w * 0.58f, topLeft.y + h)
        close()
    }
    drawPath(facetPath2, color = CrystalSapphireLight.copy(alpha = 0.22f))

    // Tiny golden crown emblem in top-left corner ("Mäuse-Kristall")
    val cx = topLeft.x + w * 0.12f
    val cy = topLeft.y + h * 0.26f
    val cw = w * 0.24f
    val ch = h * 0.15f
    val crownPath = Path().apply {
        moveTo(cx, cy)
        lineTo(cx + cw * 0.08f, cy - ch * 0.85f)
        lineTo(cx + cw * 0.34f, cy - ch * 0.35f)
        lineTo(cx + cw * 0.50f, cy - ch)
        lineTo(cx + cw * 0.66f, cy - ch * 0.35f)
        lineTo(cx + cw * 0.92f, cy - ch * 0.85f)
        lineTo(cx + cw, cy)
        close()
    }
    drawPath(crownPath, color = CrystalCrownGold)

    // Sparkle star in bottom-left
    drawSparkle(
        center = Offset(topLeft.x + w * 0.18f, topLeft.y + h * 0.80f),
        radius = w * 0.08f,
        color = Color.White.copy(alpha = 0.88f)
    )

    drawRoundRect(
        color = CrystalSapphireLight.copy(alpha = 0.9f),
        topLeft = topLeft,
        size = rectSize,
        cornerRadius = corner,
        style = Stroke(width = w * 0.045f)
    )
}

private fun DrawScope.drawRottenTile(
    topLeft: Offset,
    rectSize: Size,
    corner: CornerRadius,
    isLastChance: Boolean,
    lastChancePulse: Float
) {
    val w = rectSize.width
    val h = rectSize.height

    val baseTop = if (isLastChance) Color(0xFF6B2A26) else RottenMoldBrown
    val baseBottom = if (isLastChance) Color(0xFF3A1514) else RottenMoldDark

    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(baseTop, baseBottom),
            startY = topLeft.y,
            endY = topLeft.y + h
        ),
        topLeft = topLeft,
        size = rectSize,
        cornerRadius = corner
    )

    // Cracked paper/mold lines from edges (kept away from center letter)
    val crackStroke = Stroke(
        width = w * 0.032f,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round
    )
    val crack1 = Path().apply {
        moveTo(topLeft.x + w * 0.72f, topLeft.y)
        lineTo(topLeft.x + w * 0.64f, topLeft.y + h * 0.18f)
        lineTo(topLeft.x + w * 0.76f, topLeft.y + h * 0.30f)
    }
    val crack2 = Path().apply {
        moveTo(topLeft.x, topLeft.y + h * 0.62f)
        lineTo(topLeft.x + w * 0.17f, topLeft.y + h * 0.68f)
        lineTo(topLeft.x + w * 0.12f, topLeft.y + h * 0.84f)
    }
    val crack3 = Path().apply {
        moveTo(topLeft.x + w * 0.95f, topLeft.y + h * 0.64f)
        lineTo(topLeft.x + w * 0.80f, topLeft.y + h * 0.70f)
    }
    drawPath(crack1, color = RottenCrackColor, style = crackStroke)
    drawPath(crack2, color = RottenCrackColor, style = crackStroke)
    drawPath(crack3, color = RottenCrackColor, style = crackStroke)

    // Muted olive mold spore dots
    val spores = listOf(
        Triple(0.82f, 0.18f, 0.042f),
        Triple(0.88f, 0.28f, 0.028f),
        Triple(0.18f, 0.84f, 0.038f),
        Triple(0.28f, 0.88f, 0.025f)
    )
    for ((fx, fy, fr) in spores) {
        drawCircle(
            color = RottenSporeOlive.copy(alpha = 0.75f),
            radius = w * fr,
            center = Offset(topLeft.x + w * fx, topLeft.y + h * fy)
        )
    }

    // Top-left hazard warning badge ("!" inside circle/triangle)
    val badgeCenter = Offset(topLeft.x + w * 0.18f, topLeft.y + h * 0.19f)
    val badgeRadius = w * 0.115f
    drawCircle(
        color = if (isLastChance) {
            DangerRedBright.copy(alpha = 0.85f + 0.15f * lastChancePulse)
        } else {
            DangerRed.copy(alpha = 0.88f)
        },
        radius = badgeRadius,
        center = badgeCenter
    )
    // Exclamation mark bar + dot
    drawLine(
        color = ParchmentCream,
        start = Offset(badgeCenter.x, badgeCenter.y - badgeRadius * 0.52f),
        end = Offset(badgeCenter.x, badgeCenter.y + badgeRadius * 0.12f),
        strokeWidth = w * 0.038f,
        cap = StrokeCap.Round
    )
    drawCircle(
        color = ParchmentCream,
        radius = w * 0.022f,
        center = Offset(badgeCenter.x, badgeCenter.y + badgeRadius * 0.48f)
    )

    drawRoundRect(
        color = Color(0xFF77665B),
        topLeft = topLeft,
        size = rectSize,
        cornerRadius = corner,
        style = Stroke(width = w * 0.036f)
    )
}

private fun DrawScope.drawSparkle(center: Offset, radius: Float, color: Color) {
    drawLine(
        color = color,
        start = Offset(center.x - radius, center.y),
        end = Offset(center.x + radius, center.y),
        strokeWidth = radius * 0.28f,
        cap = StrokeCap.Round
    )
    drawLine(
        color = color,
        start = Offset(center.x, center.y - radius),
        end = Offset(center.x, center.y + radius),
        strokeWidth = radius * 0.28f,
        cap = StrokeCap.Round
    )
}
