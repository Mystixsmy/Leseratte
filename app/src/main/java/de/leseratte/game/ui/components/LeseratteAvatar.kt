package de.leseratte.game.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import de.leseratte.game.domain.model.RatAppearanceTier
import de.leseratte.game.domain.model.RatMood
import de.leseratte.game.ui.theme.BerryRuby
import de.leseratte.game.ui.theme.CheeseGold
import de.leseratte.game.ui.theme.CheeseGoldLight
import de.leseratte.game.ui.theme.CrystalCrownGold
import de.leseratte.game.ui.theme.CrystalSapphire
import de.leseratte.game.ui.theme.DangerRedBright
import de.leseratte.game.ui.theme.InkDarkBrown
import de.leseratte.game.ui.theme.InkSoftBrown
import de.leseratte.game.ui.theme.LeatherDark
import de.leseratte.game.ui.theme.LeatherGoldAccent
import de.leseratte.game.ui.theme.LeatherRich
import de.leseratte.game.ui.theme.LibraryOakDeep
import de.leseratte.game.ui.theme.LibraryOakHighlight
import de.leseratte.game.ui.theme.ParchmentCream
import de.leseratte.game.ui.theme.ParchmentEdge
import de.leseratte.game.ui.theme.RatEarPink
import de.leseratte.game.ui.theme.RatFurLight
import de.leseratte.game.ui.theme.RatFurMid
import de.leseratte.game.ui.theme.RatFurShadow
import de.leseratte.game.ui.theme.RatNosePink
import de.leseratte.game.ui.theme.RatSweatBlue
import de.leseratte.game.ui.theme.RottenSporeOlive
import de.leseratte.game.ui.theme.SelectionAmber
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Cozy classic library outfit colors
private val SimpleGlassesBronze = Color(0xFF5D4636)
private val BowTieBurgundy = Color(0xFF8C1D2E)
private val BowTieShadow = Color(0xFF5A101C)
private val TweedBrown = Color(0xFF6E4B32)
private val TweedPineGreen = Color(0xFF2E543B)
private val TweedBrimDark = Color(0xFF432C1D)
private val HornFrameDark = Color(0xFF382215)
private val HornFrameAmber = Color(0xFF7B4D28)
private val ScarfWine = Color(0xFF8E2432)
private val ScarfMustard = Color(0xFFDDA73F)
private val ScarfForest = Color(0xFF2F5B40)
private val MortarboardNavy = Color(0xFF252A38)
private val MortarboardEdge = Color(0xFF424B61)
private val VelvetCrimson = Color(0xFF7C1425)
private val VelvetCrimsonDeep = Color(0xFF4D0B16)

/**
 * Pure Jetpack Compose Canvas avatar of the Leseratte (cute library rat with progressive
 * classic library outfits unlocked via [level] and expressive facial animations per [mood]).
 *
 * Includes a celebratory golden glow, sparkle burst, and gentle hop whenever [level] increases.
 */
@Composable
fun LeseratteAvatar(
    mood: RatMood,
    modifier: Modifier = Modifier,
    level: Int = 1,
    animate: Boolean = true,
    celebrationTrigger: Int = 0,
    onClick: (() -> Unit)? = null
) {
    val appearanceTier = remember(level) { RatAppearanceTier.fromLevel(level) }

    // Level-up / mission celebration burst (fires whenever level increases or celebrationTrigger increments)
    var lastObservedLevel by remember { mutableIntStateOf(level) }
    var lastObservedCelebration by remember { mutableIntStateOf(celebrationTrigger) }
    val levelUpBurst = remember { Animatable(0f) }

    LaunchedEffect(level, celebrationTrigger, animate) {
        val shouldCelebrate = animate &&
            (level > lastObservedLevel || celebrationTrigger > lastObservedCelebration)
        if (shouldCelebrate) {
            levelUpBurst.snapTo(0f)
            levelUpBurst.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 950, easing = FastOutSlowInEasing)
            )
            levelUpBurst.snapTo(0f)
        }
        lastObservedLevel = level
        lastObservedCelebration = celebrationTrigger
    }

    val phase: Float
    val quickPhase: Float
    if (animate) {
        val transition = rememberInfiniteTransition(label = "leseratteMotion")
        val p by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "slowCycle"
        )
        val qp by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 360, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "quickCycle"
        )
        phase = p
        quickPhase = qp
    } else {
        phase = 0.25f
        quickPhase = 0.5f
    }

    val burstVal = levelUpBurst.value
    val celebrationScale = if (burstVal > 0f) {
        1f + 0.08f * sin(burstVal * PI).toFloat()
    } else {
        1f
    }

    val moodDescription = when (mood) {
        RatMood.CALM -> "Leseratte liest gemütlich"
        RatMood.EXCITED -> "Leseratte jubelt begeistert"
        RatMood.WORRIED -> "Leseratte schaut besorgt über ihre Brille"
        RatMood.PANIC -> "Leseratte ist in Panik wegen Letzter Chance"
        RatMood.SHUFFLING -> "Leseratte mischt fröhlich die Buchseiten"
        RatMood.GAME_OVER -> "Leseratte sitzt traurig vor angeknabberten Seiten"
    }
    val fullDescription = "$moodDescription, Outfit: ${appearanceTier.outfitName}"

    val interactionSource = remember { MutableInteractionSource() }
    val clickableModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            role = Role.Button,
            onClick = onClick
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = celebrationScale
                scaleY = celebrationScale
            }
            .testTag("leseratte_avatar")
            .semantics { contentDescription = fullDescription }
            .then(clickableModifier)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawLeseratte(
                mood = mood,
                tier = appearanceTier,
                phase = phase,
                quickPhase = quickPhase,
                levelUpBurst = burstVal
            )
        }
    }
}

private fun DrawScope.drawLeseratte(
    mood: RatMood,
    tier: RatAppearanceTier,
    phase: Float,
    quickPhase: Float,
    levelUpBurst: Float
) {
    val side = minOf(size.width, size.height)
    val cx = size.width / 2f
    val cy = size.height / 2f

    // 1. Mood-reactive ambient medallion background (+ golden level-up flash)
    val levelUpGlowAlpha = if (levelUpBurst > 0f) sin(levelUpBurst * PI).toFloat() * 0.55f else 0f
    val haloColor = when {
        levelUpBurst > 0f -> CheeseGoldLight.copy(alpha = 0.55f + levelUpGlowAlpha * 0.4f)
        mood == RatMood.CALM -> LibraryOakHighlight.copy(alpha = 0.72f)
        mood == RatMood.EXCITED -> CheeseGold.copy(alpha = 0.42f + 0.16f * quickPhase)
        mood == RatMood.WORRIED -> SelectionAmber.copy(alpha = 0.34f)
        mood == RatMood.PANIC -> DangerRedBright.copy(alpha = 0.36f + 0.30f * quickPhase)
        mood == RatMood.SHUFFLING -> LeatherGoldAccent.copy(alpha = 0.44f)
        else -> Color(0xFF423632).copy(alpha = 0.65f)
    }
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(haloColor, LibraryOakDeep.copy(alpha = 0.9f)),
            center = Offset(cx, cy),
            radius = side * 0.49f
        ),
        radius = side * 0.48f,
        center = Offset(cx, cy)
    )
    drawCircle(
        color = when {
            levelUpBurst > 0f -> CrystalCrownGold
            mood == RatMood.PANIC -> DangerRedBright
            mood == RatMood.EXCITED -> CheeseGoldLight
            else -> LeatherGoldAccent.copy(alpha = 0.75f)
        },
        radius = side * 0.475f,
        center = Offset(cx, cy),
        style = Stroke(width = side * (if (levelUpBurst > 0f) 0.032f else 0.022f))
    )

    // Motion offsets per mood + celebratory level-up hop
    val breathe = sin(phase * 2.0 * PI).toFloat()
    val levelUpHopY = if (levelUpBurst > 0f) -sin(levelUpBurst * PI).toFloat() * side * 0.06f else 0f
    val bobY = levelUpHopY + when (mood) {
        RatMood.EXCITED -> -side * 0.032f * quickPhase
        RatMood.PANIC -> side * 0.008f * (quickPhase - 0.5f)
        RatMood.GAME_OVER -> side * 0.025f
        else -> side * 0.012f * breathe
    }
    val jitterX = when (mood) {
        RatMood.PANIC -> side * 0.022f * (quickPhase - 0.5f)
        RatMood.SHUFFLING -> side * 0.014f * sin(phase * 4.0 * PI).toFloat()
        else -> 0f
    }

    val headCx = cx + jitterX
    val headCy = cy - side * 0.065f + bobY

    // 2. Ears (perk up on EXCITED, droop on GAME_OVER)
    val earDropY = when (mood) {
        RatMood.GAME_OVER -> side * 0.045f
        RatMood.WORRIED -> side * 0.016f
        RatMood.EXCITED -> -side * 0.015f
        else -> 0f
    }
    val earRadius = side * 0.142f
    val leftEarCenter = Offset(headCx - side * 0.21f, headCy - side * 0.16f + earDropY)
    val rightEarCenter = Offset(headCx + side * 0.21f, headCy - side * 0.16f + earDropY)

    for (earCenter in listOf(leftEarCenter, rightEarCenter)) {
        drawCircle(color = RatFurShadow, radius = earRadius, center = earCenter)
        drawCircle(
            color = RatFurMid,
            radius = earRadius * 0.90f,
            center = Offset(earCenter.x, earCenter.y + earRadius * 0.05f)
        )
        drawCircle(
            color = RatEarPink,
            radius = earRadius * 0.62f,
            center = Offset(earCenter.x, earCenter.y + earRadius * 0.08f)
        )
    }

    // 3. Shoulders / library vest
    drawOval(
        color = if (tier == RatAppearanceTier.LIBRARY_MONARCH) VelvetCrimsonDeep else LeatherRich,
        topLeft = Offset(headCx - side * 0.24f, headCy + side * 0.15f),
        size = Size(side * 0.48f, side * 0.30f)
    )

    // 4. Head (rounded mouse silhouette)
    drawOval(
        brush = Brush.verticalGradient(
            colors = listOf(RatFurLight, RatFurMid),
            startY = headCy - side * 0.21f,
            endY = headCy + side * 0.20f
        ),
        topLeft = Offset(headCx - side * 0.215f, headCy - side * 0.195f),
        size = Size(side * 0.43f, side * 0.375f)
    )
    // Soft cheek muzzle area
    drawOval(
        color = ParchmentCream.copy(alpha = 0.55f),
        topLeft = Offset(headCx - side * 0.145f, headCy - side * 0.01f),
        size = Size(side * 0.29f, side * 0.17f)
    )

    // 5. Modular Neckwear / Collar layer (below chin, clearly visible above book)
    drawOutfitNeckwear(tier = tier, headCx = headCx, neckY = headCy + side * 0.185f, side = side)

    // 6. Whiskers (3 per side)
    val whiskerStrokeWidth = side * 0.010f
    val whiskerY = headCy + side * 0.06f
    for (dir in listOf(-1f, 1f)) {
        drawLine(
            color = RatFurShadow,
            start = Offset(headCx + dir * side * 0.09f, whiskerY - side * 0.015f),
            end = Offset(headCx + dir * side * 0.275f, whiskerY - side * 0.044f),
            strokeWidth = whiskerStrokeWidth,
            cap = StrokeCap.Round
        )
        drawLine(
            color = RatFurShadow,
            start = Offset(headCx + dir * side * 0.10f, whiskerY),
            end = Offset(headCx + dir * side * 0.295f, whiskerY + side * 0.004f),
            strokeWidth = whiskerStrokeWidth,
            cap = StrokeCap.Round
        )
        drawLine(
            color = RatFurShadow,
            start = Offset(headCx + dir * side * 0.09f, whiskerY + side * 0.018f),
            end = Offset(headCx + dir * side * 0.265f, whiskerY + side * 0.050f),
            strokeWidth = whiskerStrokeWidth,
            cap = StrokeCap.Round
        )
    }

    // 7. Eyes (all 6 RatMood expressions preserved cleanly across every tier)
    val eyeY = headCy - side * 0.045f
    val eyeDx = side * 0.084f
    val isBlinking = mood == RatMood.CALM && phase > 0.93f

    drawRatEyes(
        mood = mood,
        leftEye = Offset(headCx - eyeDx, eyeY),
        rightEye = Offset(headCx + eyeDx, eyeY),
        side = side,
        isBlinking = isBlinking
    )

    // 8. Modular Eyewear per RatAppearanceTier (respects WORRIED lowering & PANIC tilt)
    val glassesOffsetY = when (mood) {
        RatMood.WORRIED -> side * 0.032f
        RatMood.PANIC -> side * 0.012f
        else -> 0f
    }
    val glassesTilt = when (mood) {
        RatMood.PANIC -> -6f + 12f * quickPhase
        RatMood.GAME_OVER -> 7f
        else -> 0f
    }
    drawOutfitEyewear(
        tier = tier,
        headCx = headCx,
        eyeY = eyeY,
        eyeDx = eyeDx,
        glassesOffsetY = glassesOffsetY,
        glassesTilt = glassesTilt,
        side = side
    )

    // 9. Pink nose & expressive mouth
    val noseCenter = Offset(headCx, headCy + side * 0.052f)
    drawOval(
        color = RatNosePink,
        topLeft = Offset(noseCenter.x - side * 0.035f, noseCenter.y - side * 0.024f),
        size = Size(side * 0.070f, side * 0.046f)
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.55f),
        radius = side * 0.011f,
        center = Offset(noseCenter.x - side * 0.012f, noseCenter.y - side * 0.008f)
    )

    drawRatMouth(mood = mood, mouthCenter = Offset(headCx, headCy + side * 0.108f), side = side)

    // 10. Modular Headwear per RatAppearanceTier (nestled cleanly between ears above eyes)
    drawOutfitHeadwear(
        tier = tier,
        headCx = headCx,
        headTopY = headCy - side * 0.19f,
        side = side,
        phase = phase
    )

    // 11. Open leather-bound book & paws
    val bookTopY = cy + side * 0.195f + bobY * 0.35f
    drawOpenBook(
        cx = cx,
        bookTopY = bookTopY,
        side = side,
        mood = mood,
        phase = phase
    )
    val pawY = bookTopY + side * 0.075f
    drawOval(
        color = RatEarPink,
        topLeft = Offset(cx - side * 0.255f, pawY),
        size = Size(side * 0.082f, side * 0.052f)
    )
    drawOval(
        color = RatEarPink,
        topLeft = Offset(cx + side * 0.173f, pawY),
        size = Size(side * 0.082f, side * 0.052f)
    )

    // 12. Mood-specific floating props + Level-Up sparkle burst
    drawMoodProps(mood = mood, cx = cx, cy = cy, side = side, phase = phase, quickPhase = quickPhase)
    if (levelUpBurst > 0f) {
        drawLevelUpCelebration(burst = levelUpBurst, cx = cx, cy = cy, side = side)
    }
}

// =================================================================================================
// Modular Outfit Accessories (Eyewear, Neckwear, Headwear)
// =================================================================================================

private fun DrawScope.drawOutfitEyewear(
    tier: RatAppearanceTier,
    headCx: Float,
    eyeY: Float,
    eyeDx: Float,
    glassesOffsetY: Float,
    glassesTilt: Float,
    side: Float
) {
    val pivot = Offset(headCx, eyeY + glassesOffsetY)
    rotate(degrees = glassesTilt, pivot = pivot) {
        val leftLens = Offset(headCx - eyeDx, eyeY + glassesOffsetY)
        val rightLens = Offset(headCx + eyeDx, eyeY + glassesOffsetY)

        when (tier) {
            RatAppearanceTier.READER_NOVICE ->
                drawSimpleSmallGlasses(leftLens, rightLens, side)

            RatAppearanceTier.BOW_TIE_SCHOLAR,
            RatAppearanceTier.LIBRARY_MONARCH ->
                drawRoundGoldGlasses(leftLens, rightLens, side)

            RatAppearanceTier.TWEED_CAP_KEEPER ->
                drawHornRimmedGlasses(leftLens, rightLens, side)

            RatAppearanceTier.SCARF_ARCHIVIST ->
                drawHalfMoonGoldGlasses(leftLens, rightLens, side)

            RatAppearanceTier.DOCTOR_MONOCLE ->
                drawGoldMonocleWithChain(rightLens, side)
        }
    }
}

/** Level 1–2: Simple petite bronze-dark reading glasses. */
private fun DrawScope.drawSimpleSmallGlasses(
    leftLens: Offset,
    rightLens: Offset,
    side: Float
) {
    val lensR = side * 0.057f
    val strokeW = side * 0.012f
    for (lens in listOf(leftLens, rightLens)) {
        drawCircle(color = Color.White.copy(alpha = 0.16f), radius = lensR, center = lens)
        drawCircle(color = SimpleGlassesBronze, radius = lensR, center = lens, style = Stroke(width = strokeW))
    }
    drawLine(
        color = SimpleGlassesBronze,
        start = Offset(leftLens.x + lensR, leftLens.y),
        end = Offset(rightLens.x - lensR, rightLens.y),
        strokeWidth = strokeW,
        cap = StrokeCap.Round
    )
}

/** Level 3–4 (and Level 11+): Polished round golden reading glasses. */
private fun DrawScope.drawRoundGoldGlasses(
    leftLens: Offset,
    rightLens: Offset,
    side: Float
) {
    val lensR = side * 0.070f
    val strokeW = side * 0.016f
    for (lens in listOf(leftLens, rightLens)) {
        drawCircle(color = Color.White.copy(alpha = 0.22f), radius = lensR, center = lens)
        drawCircle(color = LeatherGoldAccent, radius = lensR, center = lens, style = Stroke(width = strokeW))
        drawCircle(
            color = Color.White.copy(alpha = 0.65f),
            radius = lensR * 0.22f,
            center = Offset(lens.x - lensR * 0.32f, lens.y - lensR * 0.32f)
        )
    }
    drawLine(
        color = LeatherGoldAccent,
        start = Offset(leftLens.x + lensR, leftLens.y),
        end = Offset(rightLens.x - lensR, rightLens.y),
        strokeWidth = strokeW,
        cap = StrokeCap.Round
    )
}

/** Level 5–6: Classic dark tortoiseshell horn-rimmed glasses. */
private fun DrawScope.drawHornRimmedGlasses(
    leftLens: Offset,
    rightLens: Offset,
    side: Float
) {
    val w = side * 0.145f
    val h = side * 0.115f
    val corner = CornerRadius(side * 0.036f, side * 0.036f)
    val frameStroke = Stroke(width = side * 0.022f, join = StrokeJoin.Round)

    for (lens in listOf(leftLens, rightLens)) {
        val tl = Offset(lens.x - w / 2f, lens.y - h / 2f)
        drawRoundRect(
            color = Color.White.copy(alpha = 0.18f),
            topLeft = tl,
            size = Size(w, h),
            cornerRadius = corner
        )
        drawRoundRect(
            color = HornFrameDark,
            topLeft = tl,
            size = Size(w, h),
            cornerRadius = corner,
            style = frameStroke
        )
        // Subtle warm tortoiseshell corner accent
        drawCircle(
            color = HornFrameAmber,
            radius = side * 0.012f,
            center = Offset(tl.x + w * 0.15f, tl.y + h * 0.18f)
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.55f),
            radius = side * 0.012f,
            center = Offset(lens.x - w * 0.22f, lens.y - h * 0.16f)
        )
    }
    // Thick horn bridge
    drawLine(
        color = HornFrameDark,
        start = Offset(leftLens.x + w / 2f, leftLens.y - h * 0.12f),
        end = Offset(rightLens.x - w / 2f, rightLens.y - h * 0.12f),
        strokeWidth = side * 0.020f,
        cap = StrokeCap.Round
    )
}

/** Level 7–8: Golden half-moon librarian reading glasses. */
private fun DrawScope.drawHalfMoonGoldGlasses(
    leftLens: Offset,
    rightLens: Offset,
    side: Float
) {
    val lensR = side * 0.068f
    val strokeW = side * 0.015f
    val shiftY = side * 0.012f

    for (lens in listOf(leftLens, rightLens)) {
        val centerY = lens.y + shiftY
        val rect = Rect(
            left = lens.x - lensR,
            top = centerY - lensR * 0.65f,
            right = lens.x + lensR,
            bottom = centerY + lensR * 0.95f
        )
        val halfMoon = Path().apply {
            moveTo(rect.left, centerY)
            lineTo(rect.right, centerY)
            arcTo(
                rect = Rect(lens.x - lensR, centerY - lensR, lens.x + lensR, centerY + lensR),
                startAngleDegrees = 0f,
                sweepAngleDegrees = 180f,
                forceMoveTo = false
            )
            close()
        }
        drawPath(halfMoon, color = Color.White.copy(alpha = 0.24f))
        drawPath(halfMoon, color = LeatherGoldAccent, style = Stroke(width = strokeW, join = StrokeJoin.Round))
    }

    drawLine(
        color = LeatherGoldAccent,
        start = Offset(leftLens.x + lensR, leftLens.y + shiftY),
        end = Offset(rightLens.x - lensR, rightLens.y + shiftY),
        strokeWidth = strokeW,
        cap = StrokeCap.Round
    )
}

/** Level 9–10: Gleaming golden monocle on the right eye with a delicate draped chain. */
private fun DrawScope.drawGoldMonocleWithChain(
    rightLens: Offset,
    side: Float
) {
    val lensR = side * 0.072f
    val strokeW = side * 0.017f

    drawCircle(color = Color.White.copy(alpha = 0.24f), radius = lensR, center = rightLens)
    drawCircle(color = CrystalCrownGold, radius = lensR, center = rightLens, style = Stroke(width = strokeW))
    drawCircle(
        color = Color.White.copy(alpha = 0.72f),
        radius = lensR * 0.24f,
        center = Offset(rightLens.x - lensR * 0.30f, rightLens.y - lensR * 0.30f)
    )

    // Delicate curved golden chain draping from the monocle's outer rim to her collar
    val chainStart = Offset(rightLens.x + lensR, rightLens.y + lensR * 0.15f)
    val chainPath = Path().apply {
        moveTo(chainStart.x, chainStart.y)
        quadraticTo(
            chainStart.x + side * 0.065f,
            chainStart.y + side * 0.115f,
            rightLens.x + side * 0.01f,
            rightLens.y + side * 0.225f
        )
    }
    drawPath(
        path = chainPath,
        color = LeatherGoldAccent,
        style = Stroke(width = side * 0.009f, cap = StrokeCap.Round)
    )
    drawCircle(color = CrystalCrownGold, radius = side * 0.013f, center = chainStart)
}

private fun DrawScope.drawOutfitNeckwear(
    tier: RatAppearanceTier,
    headCx: Float,
    neckY: Float,
    side: Float
) {
    when (tier) {
        RatAppearanceTier.BOW_TIE_SCHOLAR -> drawBurgundyBowTie(headCx, neckY, side)
        RatAppearanceTier.SCARF_ARCHIVIST -> drawStripedScarf(headCx, neckY, side)
        RatAppearanceTier.LIBRARY_MONARCH -> drawVelvetCollar(headCx, neckY, side)
        else -> Unit
    }
}

/** Level 3–4: Classic small burgundy bow tie under the chin. */
private fun DrawScope.drawBurgundyBowTie(cx: Float, y: Float, side: Float) {
    val wingW = side * 0.088f
    val wingH = side * 0.044f

    val leftWing = Path().apply {
        moveTo(cx, y)
        lineTo(cx - wingW, y - wingH)
        quadraticTo(cx - wingW * 1.12f, y, cx - wingW, y + wingH)
        close()
    }
    val rightWing = Path().apply {
        moveTo(cx, y)
        lineTo(cx + wingW, y - wingH)
        quadraticTo(cx + wingW * 1.12f, y, cx + wingW, y + wingH)
        close()
    }
    drawPath(leftWing, color = BowTieBurgundy)
    drawPath(rightWing, color = BowTieBurgundy)
    drawPath(leftWing, color = BowTieShadow, style = Stroke(width = side * 0.009f, join = StrokeJoin.Round))
    drawPath(rightWing, color = BowTieShadow, style = Stroke(width = side * 0.009f, join = StrokeJoin.Round))

    // Center knot
    drawRoundRect(
        color = BowTieShadow,
        topLeft = Offset(cx - side * 0.022f, y - side * 0.024f),
        size = Size(side * 0.044f, side * 0.048f),
        cornerRadius = CornerRadius(side * 0.012f, side * 0.012f)
    )
    drawCircle(color = LeatherGoldAccent, radius = side * 0.008f, center = Offset(cx, y))
}

/** Level 7–8: Cozy warm striped library scarf draped around the neck. */
private fun DrawScope.drawStripedScarf(cx: Float, y: Float, side: Float) {
    val scarfW = side * 0.34f
    val scarfH = side * 0.072f
    val topLeft = Offset(cx - scarfW / 2f, y - scarfH * 0.48f)

    // Hanging scarf tail on left shoulder
    val tail = Path().apply {
        moveTo(cx - scarfW * 0.32f, y + scarfH * 0.1f)
        lineTo(cx - scarfW * 0.42f, y + side * 0.115f)
        lineTo(cx - scarfW * 0.14f, y + side * 0.115f)
        lineTo(cx - scarfW * 0.10f, y + scarfH * 0.1f)
        close()
    }
    drawPath(tail, color = ScarfWine)
    drawLine(
        color = ScarfMustard,
        start = Offset(cx - scarfW * 0.39f, y + side * 0.082f),
        end = Offset(cx - scarfW * 0.15f, y + side * 0.082f),
        strokeWidth = side * 0.016f
    )

    // Main wrapped neck band
    drawRoundRect(
        color = ScarfWine,
        topLeft = topLeft,
        size = Size(scarfW, scarfH),
        cornerRadius = CornerRadius(side * 0.032f, side * 0.032f)
    )
    // Cozy diagonal/vertical stripes (mustard & forest green)
    val stripePositions = listOf(0.18f, 0.38f, 0.60f, 0.80f)
    stripePositions.forEachIndexed { idx, frac ->
        val sx = topLeft.x + scarfW * frac
        drawLine(
            color = if (idx % 2 == 0) ScarfMustard else ScarfForest,
            start = Offset(sx, topLeft.y + side * 0.006f),
            end = Offset(sx - side * 0.012f, topLeft.y + scarfH - side * 0.006f),
            strokeWidth = side * 0.022f,
            cap = StrokeCap.Round
        )
    }
    drawRoundRect(
        color = BowTieShadow.copy(alpha = 0.7f),
        topLeft = topLeft,
        size = Size(scarfW, scarfH),
        cornerRadius = CornerRadius(side * 0.032f, side * 0.032f),
        style = Stroke(width = side * 0.010f)
    )
}

/** Level 11+: Regal dark-crimson velvet collar with warm cream trim & golden clasp. */
private fun DrawScope.drawVelvetCollar(cx: Float, y: Float, side: Float) {
    val collarW = side * 0.44f
    val collarH = side * 0.11f

    val capeCollar = Path().apply {
        moveTo(cx - collarW / 2f, y - side * 0.02f)
        quadraticTo(cx, y + collarH * 0.95f, cx + collarW / 2f, y - side * 0.02f)
        lineTo(cx + collarW * 0.42f, y + collarH)
        quadraticTo(cx, y + collarH * 1.45f, cx - collarW * 0.42f, y + collarH)
        close()
    }
    drawPath(
        path = capeCollar,
        brush = Brush.verticalGradient(
            colors = listOf(VelvetCrimson, VelvetCrimsonDeep),
            startY = y - side * 0.02f,
            endY = y + collarH * 1.3f
        )
    )
    // Soft cream ermine upper trim
    val trimPath = Path().apply {
        moveTo(cx - collarW * 0.46f, y - side * 0.012f)
        quadraticTo(cx, y + collarH * 0.78f, cx + collarW * 0.46f, y - side * 0.012f)
    }
    drawPath(
        path = trimPath,
        color = ParchmentCream,
        style = Stroke(width = side * 0.026f, cap = StrokeCap.Round)
    )
    // Golden royal clasp in center
    drawCircle(color = CrystalCrownGold, radius = side * 0.025f, center = Offset(cx, y + side * 0.032f))
    drawCircle(color = BerryRuby, radius = side * 0.012f, center = Offset(cx, y + side * 0.032f))
}

private fun DrawScope.drawOutfitHeadwear(
    tier: RatAppearanceTier,
    headCx: Float,
    headTopY: Float,
    side: Float,
    phase: Float
) {
    when (tier) {
        RatAppearanceTier.TWEED_CAP_KEEPER -> drawTweedFlatCap(headCx, headTopY, side)
        RatAppearanceTier.DOCTOR_MONOCLE -> drawMortarboardCap(headCx, headTopY, side, phase)
        RatAppearanceTier.LIBRARY_MONARCH -> drawLibraryCrown(headCx, headTopY, side)
        else -> Unit
    }
}

/** Level 5–6: Cozy tweed-brown & pine-green flat cap ("Schiebermütze"). */
private fun DrawScope.drawTweedFlatCap(cx: Float, topY: Float, side: Float) {
    val capW = side * 0.34f
    val capH = side * 0.13f

    // Curved front brim
    drawOval(
        color = TweedBrimDark,
        topLeft = Offset(cx - capW * 0.46f, topY - capH * 0.20f),
        size = Size(capW * 1.02f, capH * 0.45f)
    )

    // Rounded tweed crown
    val dome = Path().apply {
        moveTo(cx - capW * 0.50f, topY + capH * 0.10f)
        quadraticTo(cx - capW * 0.42f, topY - capH * 0.95f, cx + capW * 0.06f, topY - capH * 0.88f)
        quadraticTo(cx + capW * 0.52f, topY - capH * 0.72f, cx + capW * 0.50f, topY + capH * 0.08f)
        quadraticTo(cx, topY + capH * 0.22f, cx - capW * 0.50f, topY + capH * 0.10f)
        close()
    }
    drawPath(
        path = dome,
        brush = Brush.linearGradient(
            colors = listOf(TweedBrown, TweedPineGreen),
            start = Offset(cx - capW * 0.5f, topY - capH),
            end = Offset(cx + capW * 0.5f, topY + capH * 0.2f)
        )
    )
    // Subtle pine-green & warm tweed check accent lines
    drawLine(
        color = TweedPineGreen.copy(alpha = 0.7f),
        start = Offset(cx - capW * 0.22f, topY - capH * 0.76f),
        end = Offset(cx - capW * 0.14f, topY + capH * 0.06f),
        strokeWidth = side * 0.012f,
        cap = StrokeCap.Round
    )
    drawLine(
        color = LeatherGoldAccent.copy(alpha = 0.55f),
        start = Offset(cx + capW * 0.14f, topY - capH * 0.74f),
        end = Offset(cx + capW * 0.20f, topY + capH * 0.06f),
        strokeWidth = side * 0.010f,
        cap = StrokeCap.Round
    )
    drawPath(dome, color = TweedBrimDark, style = Stroke(width = side * 0.012f, join = StrokeJoin.Round))

    // Little tweed top button
    drawCircle(color = TweedBrimDark, radius = side * 0.016f, center = Offset(cx, topY - capH * 0.84f))
}

/** Level 9–10: Classic academic mortarboard ("Doktorhut") with swaying golden tassel. */
private fun DrawScope.drawMortarboardCap(cx: Float, topY: Float, side: Float, phase: Float) {
    val skullW = side * 0.24f
    val skullH = side * 0.075f

    // Fitted skullcap band
    drawRoundRect(
        color = MortarboardNavy,
        topLeft = Offset(cx - skullW / 2f, topY - skullH * 0.65f),
        size = Size(skullW, skullH),
        cornerRadius = CornerRadius(side * 0.02f, side * 0.02f)
    )

    // Flat diamond academic board
    val boardY = topY - skullH * 0.75f
    val boardHalfW = side * 0.23f
    val boardHalfH = side * 0.062f
    val board = Path().apply {
        moveTo(cx, boardY - boardHalfH)
        lineTo(cx + boardHalfW, boardY)
        lineTo(cx, boardY + boardHalfH)
        lineTo(cx - boardHalfW, boardY)
        close()
    }
    drawPath(board, color = MortarboardNavy)
    drawPath(board, color = MortarboardEdge, style = Stroke(width = side * 0.011f, join = StrokeJoin.Round))

    // Golden center button & gently swaying tassel ("Quaste") hanging over right corner
    val buttonCenter = Offset(cx, boardY)
    val edgeAnchor = Offset(cx + boardHalfW * 0.86f, boardY + boardHalfH * 0.12f)
    val sway = sin(phase * 2.0 * PI).toFloat() * side * 0.014f
    val tasselEnd = Offset(edgeAnchor.x + side * 0.024f + sway, edgeAnchor.y + side * 0.105f)

    drawLine(
        color = CrystalCrownGold,
        start = buttonCenter,
        end = edgeAnchor,
        strokeWidth = side * 0.011f,
        cap = StrokeCap.Round
    )
    drawLine(
        color = CrystalCrownGold,
        start = edgeAnchor,
        end = tasselEnd,
        strokeWidth = side * 0.012f,
        cap = StrokeCap.Round
    )
    // Tassel fringe drop
    drawOval(
        color = CheeseGold,
        topLeft = Offset(tasselEnd.x - side * 0.016f, tasselEnd.y - side * 0.008f),
        size = Size(side * 0.032f, side * 0.042f)
    )
    drawCircle(color = CrystalCrownGold, radius = side * 0.014f, center = buttonCenter)
}

/** Level 11+: Small golden library crown nestled between the ears. */
private fun DrawScope.drawLibraryCrown(cx: Float, topY: Float, side: Float) {
    val cw = side * 0.26f
    val ch = side * 0.135f
    val baseY = topY + side * 0.012f

    val crown = Path().apply {
        moveTo(cx - cw * 0.44f, baseY)
        lineTo(cx - cw * 0.50f, baseY - ch * 0.78f)
        lineTo(cx - cw * 0.22f, baseY - ch * 0.36f)
        lineTo(cx, baseY - ch)
        lineTo(cx + cw * 0.22f, baseY - ch * 0.36f)
        lineTo(cx + cw * 0.50f, baseY - ch * 0.78f)
        lineTo(cx + cw * 0.44f, baseY)
        close()
    }
    drawPath(
        path = crown,
        brush = Brush.verticalGradient(
            colors = listOf(CheeseGoldLight, CrystalCrownGold, LeatherGoldAccent),
            startY = baseY - ch,
            endY = baseY
        )
    )
    drawPath(
        path = crown,
        color = Color(0xFF9E6E0B),
        style = Stroke(width = side * 0.011f, join = StrokeJoin.Round)
    )

    // Crown peak pearls & tiny library jewels (ruby + sapphires)
    drawCircle(color = CheeseGoldLight, radius = side * 0.013f, center = Offset(cx, baseY - ch))
    drawCircle(color = CheeseGoldLight, radius = side * 0.011f, center = Offset(cx - cw * 0.50f, baseY - ch * 0.78f))
    drawCircle(color = CheeseGoldLight, radius = side * 0.011f, center = Offset(cx + cw * 0.50f, baseY - ch * 0.78f))
    drawCircle(color = BerryRuby, radius = side * 0.014f, center = Offset(cx, baseY - ch * 0.28f))
    drawCircle(color = CrystalSapphire, radius = side * 0.011f, center = Offset(cx - cw * 0.24f, baseY - ch * 0.24f))
    drawCircle(color = CrystalSapphire, radius = side * 0.011f, center = Offset(cx + cw * 0.24f, baseY - ch * 0.24f))
}

/** Celebratory golden glow ring & sparkle burst when leveling up. */
private fun DrawScope.drawLevelUpCelebration(
    burst: Float,
    cx: Float,
    cy: Float,
    side: Float
) {
    val fade = (1f - burst).coerceIn(0f, 1f)
    val ringRadius = side * (0.34f + 0.16f * burst)
    drawCircle(
        color = CrystalCrownGold.copy(alpha = fade * 0.85f),
        radius = ringRadius,
        center = Offset(cx, cy),
        style = Stroke(width = side * (0.028f * fade + 0.006f))
    )

    val starCount = 8
    val orbitRadius = side * (0.28f + 0.19f * burst)
    val starSize = side * (0.042f * sin(burst * PI).toFloat())
    if (starSize > 0.5f) {
        for (i in 0 until starCount) {
            val angle = (i * (2.0 * PI / starCount)) + burst * 0.8
            val sx = cx + cos(angle).toFloat() * orbitRadius
            val sy = cy + sin(angle).toFloat() * orbitRadius
            val starColor = if (i % 2 == 0) CheeseGoldLight else ParchmentCream
            drawLine(
                color = starColor.copy(alpha = fade),
                start = Offset(sx - starSize, sy),
                end = Offset(sx + starSize, sy),
                strokeWidth = starSize * 0.36f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = starColor.copy(alpha = fade),
                start = Offset(sx, sy - starSize),
                end = Offset(sx, sy + starSize),
                strokeWidth = starSize * 0.36f,
                cap = StrokeCap.Round
            )
        }
    }
}

// =================================================================================================
// Base Facial Expressions, Open Book & Mood Props
// =================================================================================================

private fun DrawScope.drawRatEyes(
    mood: RatMood,
    leftEye: Offset,
    rightEye: Offset,
    side: Float,
    isBlinking: Boolean
) {
    val stroke = Stroke(width = side * 0.018f, cap = StrokeCap.Round)
    when {
        isBlinking -> {
            for (e in listOf(leftEye, rightEye)) {
                drawLine(
                    color = InkDarkBrown,
                    start = Offset(e.x - side * 0.032f, e.y),
                    end = Offset(e.x + side * 0.032f, e.y),
                    strokeWidth = stroke.width,
                    cap = StrokeCap.Round
                )
            }
        }

        mood == RatMood.EXCITED -> {
            for (e in listOf(leftEye, rightEye)) {
                val arc = Path().apply {
                    moveTo(e.x - side * 0.035f, e.y + side * 0.01f)
                    quadraticTo(e.x, e.y - side * 0.042f, e.x + side * 0.035f, e.y + side * 0.01f)
                }
                drawPath(arc, color = InkDarkBrown, style = stroke)
            }
        }

        mood == RatMood.PANIC -> {
            for (e in listOf(leftEye, rightEye)) {
                drawCircle(color = Color.White, radius = side * 0.040f, center = e)
                drawCircle(color = InkDarkBrown, radius = side * 0.018f, center = e)
            }
            drawLine(
                color = RatFurShadow,
                start = Offset(leftEye.x - side * 0.04f, leftEye.y - side * 0.064f),
                end = Offset(leftEye.x + side * 0.025f, leftEye.y - side * 0.084f),
                strokeWidth = stroke.width,
                cap = StrokeCap.Round
            )
            drawLine(
                color = RatFurShadow,
                start = Offset(rightEye.x + side * 0.04f, rightEye.y - side * 0.064f),
                end = Offset(rightEye.x - side * 0.025f, rightEye.y - side * 0.084f),
                strokeWidth = stroke.width,
                cap = StrokeCap.Round
            )
        }

        mood == RatMood.GAME_OVER -> {
            for (e in listOf(leftEye, rightEye)) {
                val sad = Path().apply {
                    moveTo(e.x - side * 0.032f, e.y - side * 0.01f)
                    quadraticTo(e.x, e.y + side * 0.032f, e.x + side * 0.032f, e.y - side * 0.01f)
                }
                drawPath(sad, color = InkDarkBrown, style = stroke)
            }
        }

        else -> {
            for (e in listOf(leftEye, rightEye)) {
                drawCircle(color = InkDarkBrown, radius = side * 0.029f, center = e)
                drawCircle(
                    color = Color.White,
                    radius = side * 0.011f,
                    center = Offset(e.x - side * 0.010f, e.y - side * 0.010f)
                )
            }
            if (mood == RatMood.WORRIED) {
                drawLine(
                    color = RatFurShadow,
                    start = Offset(leftEye.x - side * 0.04f, leftEye.y - side * 0.042f),
                    end = Offset(leftEye.x + side * 0.03f, leftEye.y - side * 0.060f),
                    strokeWidth = side * 0.015f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = RatFurShadow,
                    start = Offset(rightEye.x + side * 0.04f, rightEye.y - side * 0.042f),
                    end = Offset(rightEye.x - side * 0.03f, rightEye.y - side * 0.060f),
                    strokeWidth = side * 0.015f,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

private fun DrawScope.drawRatMouth(
    mood: RatMood,
    mouthCenter: Offset,
    side: Float
) {
    val stroke = Stroke(width = side * 0.016f, cap = StrokeCap.Round)
    when (mood) {
        RatMood.EXCITED, RatMood.SHUFFLING -> {
            val grin = Path().apply {
                moveTo(mouthCenter.x - side * 0.052f, mouthCenter.y - side * 0.008f)
                quadraticTo(
                    mouthCenter.x,
                    mouthCenter.y + side * 0.050f,
                    mouthCenter.x + side * 0.052f,
                    mouthCenter.y - side * 0.008f
                )
            }
            drawPath(grin, color = InkDarkBrown, style = stroke)
        }

        RatMood.PANIC -> {
            drawOval(
                color = Color(0xFF8B2327),
                topLeft = Offset(mouthCenter.x - side * 0.028f, mouthCenter.y - side * 0.010f),
                size = Size(side * 0.056f, side * 0.048f)
            )
            drawOval(
                color = InkDarkBrown,
                topLeft = Offset(mouthCenter.x - side * 0.028f, mouthCenter.y - side * 0.010f),
                size = Size(side * 0.056f, side * 0.048f),
                style = Stroke(width = side * 0.012f)
            )
        }

        RatMood.WORRIED, RatMood.GAME_OVER -> {
            val frown = Path().apply {
                moveTo(mouthCenter.x - side * 0.040f, mouthCenter.y + side * 0.018f)
                quadraticTo(
                    mouthCenter.x,
                    mouthCenter.y - side * 0.020f,
                    mouthCenter.x + side * 0.040f,
                    mouthCenter.y + side * 0.018f
                )
            }
            drawPath(frown, color = InkDarkBrown, style = stroke)
        }

        RatMood.CALM -> {
            val smile = Path().apply {
                moveTo(mouthCenter.x - side * 0.040f, mouthCenter.y - side * 0.004f)
                quadraticTo(
                    mouthCenter.x,
                    mouthCenter.y + side * 0.030f,
                    mouthCenter.x + side * 0.040f,
                    mouthCenter.y - side * 0.004f
                )
            }
            drawPath(smile, color = InkDarkBrown, style = stroke)
        }
    }
}

private fun DrawScope.drawOpenBook(
    cx: Float,
    bookTopY: Float,
    side: Float,
    mood: RatMood,
    phase: Float
) {
    val bookW = side * 0.54f
    val bookH = side * 0.20f
    val leftX = cx - bookW / 2f

    drawRoundRect(
        color = LeatherDark,
        topLeft = Offset(leftX - side * 0.02f, bookTopY + side * 0.015f),
        size = Size(bookW + side * 0.04f, bookH + side * 0.018f),
        cornerRadius = CornerRadius(side * 0.03f, side * 0.03f)
    )

    val leftPage = Path().apply {
        moveTo(cx, bookTopY + side * 0.018f)
        quadraticTo(cx - bookW * 0.25f, bookTopY - side * 0.022f, leftX, bookTopY + side * 0.014f)
        lineTo(leftX, bookTopY + bookH)
        quadraticTo(cx - bookW * 0.25f, bookTopY + bookH - side * 0.022f, cx, bookTopY + bookH + side * 0.008f)
        close()
    }
    val rightPage = Path().apply {
        moveTo(cx, bookTopY + side * 0.018f)
        quadraticTo(cx + bookW * 0.25f, bookTopY - side * 0.022f, leftX + bookW, bookTopY + side * 0.014f)
        lineTo(leftX + bookW, bookTopY + bookH)
        quadraticTo(cx + bookW * 0.25f, bookTopY + bookH - side * 0.022f, cx, bookTopY + bookH + side * 0.008f)
        close()
    }

    drawPath(leftPage, color = ParchmentCream)
    drawPath(rightPage, color = Color(0xFFF3E6CE))
    drawPath(leftPage, color = ParchmentEdge, style = Stroke(width = side * 0.010f, join = StrokeJoin.Round))
    drawPath(rightPage, color = ParchmentEdge, style = Stroke(width = side * 0.010f, join = StrokeJoin.Round))

    drawLine(
        color = InkSoftBrown.copy(alpha = 0.6f),
        start = Offset(cx, bookTopY + side * 0.018f),
        end = Offset(cx, bookTopY + bookH + side * 0.008f),
        strokeWidth = side * 0.012f
    )

    for (row in 0..2) {
        val ly = bookTopY + side * (0.055f + row * 0.038f)
        drawLine(
            color = InkSoftBrown.copy(alpha = 0.45f),
            start = Offset(leftX + side * 0.042f, ly),
            end = Offset(cx - side * 0.032f, ly),
            strokeWidth = side * 0.009f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = InkSoftBrown.copy(alpha = 0.45f),
            start = Offset(cx + side * 0.032f, ly),
            end = Offset(leftX + bookW - side * 0.042f, ly),
            strokeWidth = side * 0.009f,
            cap = StrokeCap.Round
        )
    }

    if (mood == RatMood.GAME_OVER) {
        drawCircle(
            color = LibraryOakDeep,
            radius = side * 0.035f,
            center = Offset(leftX + bookW - side * 0.01f, bookTopY + side * 0.038f)
        )
        drawCircle(
            color = RottenSporeOlive.copy(alpha = 0.8f),
            radius = side * 0.020f,
            center = Offset(leftX + bookW - side * 0.075f, bookTopY + side * 0.085f)
        )
        drawCircle(
            color = RottenSporeOlive.copy(alpha = 0.7f),
            radius = side * 0.017f,
            center = Offset(leftX + side * 0.068f, bookTopY + side * 0.13f)
        )
    }

    if (mood == RatMood.SHUFFLING) {
        val flutter = sin(phase * 6.0 * PI).toFloat()
        rotate(degrees = -18f + 16f * flutter, pivot = Offset(cx, bookTopY + side * 0.018f)) {
            drawRoundRect(
                color = ParchmentCream.copy(alpha = 0.92f),
                topLeft = Offset(cx - side * 0.15f, bookTopY - side * 0.095f),
                size = Size(side * 0.14f, side * 0.11f),
                cornerRadius = CornerRadius(4f, 4f)
            )
        }
        rotate(degrees = 18f - 16f * flutter, pivot = Offset(cx, bookTopY + side * 0.018f)) {
            drawRoundRect(
                color = ParchmentCream.copy(alpha = 0.92f),
                topLeft = Offset(cx + side * 0.02f, bookTopY - side * 0.085f),
                size = Size(side * 0.135f, side * 0.105f),
                cornerRadius = CornerRadius(4f, 4f)
            )
        }
    }
}

private fun DrawScope.drawMoodProps(
    mood: RatMood,
    cx: Float,
    cy: Float,
    side: Float,
    phase: Float,
    quickPhase: Float
) {
    when (mood) {
        RatMood.EXCITED -> {
            val stars = listOf(
                Triple(cx - side * 0.34f, cy - side * 0.25f, 0.044f + 0.014f * quickPhase),
                Triple(cx + side * 0.34f, cy - side * 0.22f, 0.048f - 0.012f * quickPhase),
                Triple(cx + side * 0.31f, cy + side * 0.04f, 0.034f + 0.012f * quickPhase)
            )
            for ((sx, sy, sr) in stars) {
                val r = side * sr
                drawLine(CheeseGoldLight, Offset(sx - r, sy), Offset(sx + r, sy), strokeWidth = r * 0.35f, cap = StrokeCap.Round)
                drawLine(CheeseGoldLight, Offset(sx, sy - r), Offset(sx, sy + r), strokeWidth = r * 0.35f, cap = StrokeCap.Round)
            }
        }

        RatMood.PANIC -> {
            val dropShift = side * 0.032f * quickPhase
            val drop1 = Offset(cx + side * 0.27f, cy - side * 0.18f + dropShift)
            val drop2 = Offset(cx - side * 0.28f, cy - side * 0.13f + dropShift * 0.7f)
            for (d in listOf(drop1, drop2)) {
                val dropPath = Path().apply {
                    moveTo(d.x, d.y - side * 0.042f)
                    quadraticTo(d.x + side * 0.032f, d.y + side * 0.014f, d.x, d.y + side * 0.036f)
                    quadraticTo(d.x - side * 0.032f, d.y + side * 0.014f, d.x, d.y - side * 0.042f)
                    close()
                }
                drawPath(dropPath, color = RatSweatBlue)
            }
            // Positioned slightly upper-left so it never overlaps hats/crowns on top center!
            val alertX = cx - side * 0.34f
            val alertY = cy - side * 0.29f
            drawLine(
                color = DangerRedBright,
                start = Offset(alertX, alertY - side * 0.052f),
                end = Offset(alertX, alertY + side * 0.014f),
                strokeWidth = side * 0.028f,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = DangerRedBright,
                radius = side * 0.018f,
                center = Offset(alertX, alertY + side * 0.046f)
            )
        }

        RatMood.SHUFFLING -> {
            val angle = phase * 2.0 * PI
            val sx = cx + cos(angle).toFloat() * side * 0.34f
            val sy = cy - side * 0.20f + sin(angle).toFloat() * side * 0.08f
            drawCircle(color = CheeseGoldLight, radius = side * 0.026f, center = Offset(sx, sy))
        }

        else -> Unit
    }
}
