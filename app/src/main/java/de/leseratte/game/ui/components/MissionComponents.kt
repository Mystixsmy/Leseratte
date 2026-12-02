package de.leseratte.game.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.leseratte.game.domain.model.LetterConfig
import de.leseratte.game.domain.model.MissionComplexity
import de.leseratte.game.domain.model.RatAppearanceTier
import de.leseratte.game.domain.model.RatMood
import de.leseratte.game.domain.model.WordMission
import de.leseratte.game.ui.theme.CheeseBorder
import de.leseratte.game.ui.theme.CheeseGold
import de.leseratte.game.ui.theme.CheeseGoldLight
import de.leseratte.game.ui.theme.InkDarkBrown
import de.leseratte.game.ui.theme.InkSoftBrown
import de.leseratte.game.ui.theme.LeatherGoldAccent
import de.leseratte.game.ui.theme.LeatherRich
import de.leseratte.game.ui.theme.ParchmentCream
import de.leseratte.game.ui.theme.ParchmentEdge
import de.leseratte.game.ui.theme.ParchmentLight
import de.leseratte.game.ui.theme.SelectionAmber
import de.leseratte.game.ui.theme.SelectionGlow
import de.leseratte.game.ui.theme.ValidGreen
import de.leseratte.game.ui.theme.ValidGreenBright
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val MissionCompletedSurface = Color(0xFFEAF5EB)
private val MissionCompletedTileTop = Color(0xFFF3FBF3)
private val MissionCompletedTileBottom = Color(0xFFD9EEDB)
private val MissionTileBevelHighlight = Color(0xFFFFFBF2)

val COMPACT_MISSION_BAR_HEIGHT: Dp = 54.dp

/**
 * Fixed-height placeholder strip rendered in Portrait at Level 1 (before missions unlock)
 * so the board bounding box never shifts when Level 2 activates the first mission.
 */
@Composable
fun MissionPlaceholderStrip(
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ParchmentLight.copy(alpha = 0.24f),
        border = BorderStroke(1.dp, LeatherGoldAccent.copy(alpha = 0.4f)),
        modifier = modifier
            .fillMaxWidth()
            .height(COMPACT_MISSION_BAR_HEIGHT)
            .testTag("mission_placeholder_strip")
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            MissionDifficultyStars(count = 1, starSize = 14.dp)
            Text(
                text = "Bibliotheks-Missionen starten ab Level 2",
                style = MaterialTheme.typography.labelLarge,
                color = ParchmentCream.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Splits a normalized German mission word into individual display tile symbols,
 * keeping `QU` combined as the Leseratte `"Qu"` tile.
 */
internal fun splitMissionWordIntoTiles(word: String): List<String> {
    if (word.isEmpty()) return emptyList()
    val result = ArrayList<String>(word.length)
    var index = 0
    while (index < word.length) {
        if (word[index] == 'Q' && index + 1 < word.length && word[index + 1] == 'U') {
            result.add("Qu")
            index += 2
        } else {
            result.add(word[index].toString())
            index += 1
        }
    }
    return result
}

internal fun complexityStarCount(complexity: MissionComplexity): Int = when (complexity) {
    MissionComplexity.EASY -> 1
    MissionComplexity.MEDIUM -> 2
    MissionComplexity.HARD -> 3
}

/**
 * Warm parchment / book-page overlay shown after every Level-Up to introduce the new
 * library word mission (and highlight newly unlocked Leseratte outfits).
 *
 * Dismissible both via the "Aufgabe annehmen" button and by tapping outside the dialog.
 */
@Composable
fun LevelUpMissionDialog(
    level: Int,
    mission: WordMission,
    unlockedOutfitTier: RatAppearanceTier?,
    onDismiss: () -> Unit
) {
    val effectiveOutfitTier = unlockedOutfitTier
        ?: RatAppearanceTier.fromLevel(level).takeIf { it.minLevel == level && level > 1 }
    val enterAnim = remember { Animatable(0f) }

    LaunchedEffect(level, mission.targetWord) {
        enterAnim.snapTo(0f)
        enterAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        val progress = enterAnim.value
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = ParchmentLight,
            border = BorderStroke(3.dp, LeatherGoldAccent),
            shadowElevation = 12.dp,
            modifier = Modifier
                .widthIn(max = 540.dp)
                .fillMaxWidth(0.90f)
                .graphicsLayer {
                    alpha = progress
                    scaleX = 0.93f + 0.07f * progress
                    scaleY = 0.93f + 0.07f * progress
                }
                .testTag("level_up_mission_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header: Celebratory Leseratte + "Level X erreicht!"
                LeseratteAvatar(
                    mood = RatMood.EXCITED,
                    level = level,
                    animate = true,
                    modifier = Modifier.size(90.dp)
                )

                Text(
                    text = "Level $level erreicht!",
                    style = MaterialTheme.typography.headlineMedium,
                    color = LeatherRich,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("mission_dialog_title")
                )

                if (effectiveOutfitTier != null) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = CheeseGoldLight.copy(alpha = 0.72f),
                        border = BorderStroke(1.2.dp, CheeseBorder.copy(alpha = 0.7f)),
                        modifier = Modifier.testTag("mission_dialog_outfit_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MissionDifficultyStars(count = 1, starSize = 15.dp)
                            Text(
                                text = "Neues Outfit: ${effectiveOutfitTier.outfitName}",
                                style = MaterialTheme.typography.labelLarge,
                                color = InkDarkBrown,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Inner book-page card for the mission details
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ParchmentCream,
                    border = BorderStroke(1.5.dp, ParchmentEdge),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Neue Bibliotheks-Mission",
                            style = MaterialTheme.typography.titleLarge,
                            color = InkDarkBrown,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )

                        Text(
                            text = "Bilde dieses Zielwort auf dem Brett, um den Bonus einzusammeln:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSoftBrown,
                            textAlign = TextAlign.Center
                        )

                        // Large crisp letter-tile display of the target word
                        val tileSymbols = remember(mission.targetWord) {
                            splitMissionWordIntoTiles(mission.targetWord)
                        }
                        val tileSize = if (tileSymbols.size >= 5) 52.dp else 58.dp
                        MissionWordTileRow(
                            word = mission.targetWord,
                            tileSize = tileSize,
                            spacing = 8.dp,
                            showPoints = true,
                            isCompleted = mission.isCompleted,
                            modifier = Modifier
                                .padding(vertical = 4.dp)
                                .testTag("mission_dialog_word")
                        )

                        // Complexity stars + "+XXX Bonuspunkte"
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = ParchmentLight,
                                border = BorderStroke(1.dp, ParchmentEdge),
                                modifier = Modifier.testTag("mission_dialog_complexity")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    MissionDifficultyStars(
                                        count = complexityStarCount(mission.complexity),
                                        starSize = 16.dp
                                    )
                                    Text(
                                        text = mission.complexity.displayLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = InkDarkBrown,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = CheeseGold,
                                border = BorderStroke(1.2.dp, CheeseBorder),
                                modifier = Modifier.testTag("mission_dialog_bonus")
                            ) {
                                Text(
                                    text = "+${mission.bonusPoints} Bonuspunkte",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = InkDarkBrown,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SelectionAmber,
                        contentColor = InkDarkBrown
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("btn_accept_mission")
                ) {
                    Text(
                        text = "Aufgabe annehmen",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

/**
 * Compact persistent parchment mission card displayed during gameplay:
 * - Landscape (`compact = false`): sleek two-row card inside the sidebar near Leseratte & score.
 * - Portrait (`compact = true`): single-row strip right above the board.
 */
@Composable
fun MissionStatusCard(
    mission: WordMission,
    compact: Boolean = false,
    celebrationTrigger: Int = 0,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val glowAnim = remember { Animatable(0f) }
    var lastCelebration by remember { mutableIntStateOf(celebrationTrigger) }
    var wasCompleted by remember(mission.targetWord) { mutableStateOf(mission.isCompleted) }

    LaunchedEffect(mission.isCompleted, celebrationTrigger) {
        val justCompleted = (mission.isCompleted && !wasCompleted) ||
            (celebrationTrigger > lastCelebration)
        if (justCompleted) {
            glowAnim.snapTo(0f)
            glowAnim.animateTo(1f, animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing))
            glowAnim.animateTo(0f, animationSpec = tween(durationMillis = 720, easing = FastOutSlowInEasing))
        }
        wasCompleted = mission.isCompleted
        lastCelebration = celebrationTrigger
    }

    val glow = glowAnim.value
    val baseSurfaceColor = if (mission.isCompleted) MissionCompletedSurface else ParchmentLight
    val animatedSurfaceColor = lerp(baseSurfaceColor, SelectionGlow.copy(alpha = 0.92f), glow * 0.45f)
    val baseBorderColor = if (mission.isCompleted) ValidGreenBright else LeatherGoldAccent
    val animatedBorderColor = lerp(baseBorderColor, CheeseGoldLight, glow * 0.65f)
    val starCount = complexityStarCount(mission.complexity)

    val cardModifier = modifier
        .fillMaxWidth()
        .then(if (compact) Modifier.height(COMPACT_MISSION_BAR_HEIGHT) else Modifier)
        .graphicsLayer {
            val scale = 1f + glow * 0.032f
            scaleX = scale
            scaleY = scale
        }
        .testTag("mission_status_card")
        .then(
            if (onClick != null) {
                Modifier.clickable(
                    role = Role.Button,
                    onClickLabel = "Missionsdetails anzeigen",
                    onClick = onClick
                )
            } else {
                Modifier
            }
        )

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = animatedSurfaceColor,
        border = BorderStroke(
            width = if (mission.isCompleted || glow > 0.05f) 2.dp else 1.5.dp,
            color = animatedBorderColor
        ),
        shadowElevation = if (glow > 0.05f) 6.dp else 1.dp,
        modifier = cardModifier
    ) {
        if (compact) {
            // Portrait: sleek single-row parchment strip above the board
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Status + Complexity
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (mission.isCompleted) {
                        MissionCheckmarkBadge(size = 20.dp)
                        Text(
                            text = "Mission erfüllt!",
                            style = MaterialTheme.typography.labelLarge,
                            color = ValidGreen,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            modifier = Modifier.testTag("mission_completed_label")
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = "MISSION",
                                style = MaterialTheme.typography.labelSmall,
                                color = LeatherRich,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                MissionDifficultyStars(count = starCount, starSize = 12.dp)
                                Text(
                                    text = mission.complexity.displayLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkSoftBrown,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Target word tiles centered in remaining space
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    MissionWordTileRow(
                        word = mission.targetWord,
                        tileSize = 29.dp,
                        spacing = 4.dp,
                        showPoints = false,
                        isCompleted = mission.isCompleted,
                        modifier = Modifier.testTag("mission_target_word")
                    )
                }

                // Bonus points pill
                MissionBonusPill(
                    bonusPoints = mission.bonusPoints,
                    isCompleted = mission.isCompleted
                )
            }
        } else {
            // Landscape: compact two-row parchment card inside the sidebar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (mission.isCompleted) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            MissionCheckmarkBadge(size = 18.dp)
                            Text(
                                text = "Mission erfüllt!",
                                style = MaterialTheme.typography.labelLarge,
                                color = ValidGreen,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("mission_completed_label")
                            )
                        }
                    } else {
                        Text(
                            text = "MISSION",
                            style = MaterialTheme.typography.labelLarge,
                            color = LeatherRich,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        MissionDifficultyStars(count = starCount, starSize = 13.dp)
                        Text(
                            text = mission.complexity.displayLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = InkSoftBrown,
                            maxLines = 1
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MissionWordTileRow(
                        word = mission.targetWord,
                        tileSize = 29.dp,
                        spacing = 4.dp,
                        showPoints = false,
                        isCompleted = mission.isCompleted,
                        modifier = Modifier.testTag("mission_target_word")
                    )

                    MissionBonusPill(
                        bonusPoints = mission.bonusPoints,
                        isCompleted = mission.isCompleted
                    )
                }
            }
        }
    }
}

/**
 * Floating celebratory toast shown briefly over the playfield when a word mission is completed.
 * Non-blocking so players can continue selecting tiles immediately.
 */
@Composable
fun MissionBonusToast(
    mission: WordMission?,
    celebrationId: Int,
    modifier: Modifier = Modifier
) {
    var displayedMission by remember { mutableStateOf<WordMission?>(null) }
    val alphaAnim = remember { Animatable(0f) }
    val offsetYAnim = remember { Animatable(18f) }

    LaunchedEffect(celebrationId) {
        if (celebrationId > 0 && mission != null) {
            displayedMission = mission
            alphaAnim.snapTo(0f)
            offsetYAnim.snapTo(18f)
            coroutineScope {
                launch {
                    alphaAnim.animateTo(1f, animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing))
                }
                launch {
                    offsetYAnim.animateTo(0f, animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing))
                }
            }
            delay(1_600L)
            coroutineScope {
                launch {
                    offsetYAnim.animateTo(-22f, animationSpec = tween(durationMillis = 460, easing = FastOutSlowInEasing))
                }
                launch {
                    alphaAnim.animateTo(0f, animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing))
                }
            }
            displayedMission = null
        } else if (celebrationId == 0) {
            alphaAnim.snapTo(0f)
            displayedMission = null
        }
    }

    val active = displayedMission ?: return
    if (alphaAnim.value <= 0.01f) return

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ParchmentCream,
        border = BorderStroke(2.5.dp, ValidGreenBright),
        shadowElevation = 10.dp,
        modifier = modifier
            .graphicsLayer {
                alpha = alphaAnim.value
                translationY = offsetYAnim.value * density
                val scale = 0.94f + 0.06f * alphaAnim.value
                scaleX = scale
                scaleY = scale
            }
            .testTag("mission_bonus_toast")
    ) {
        Row(
            modifier = Modifier
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            MissionCompletedSurface,
                            ParchmentCream,
                            CheeseGoldLight.copy(alpha = 0.45f)
                        )
                    )
                )
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MissionCheckmarkBadge(size = 28.dp)

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "+${active.bonusPoints} Missions-Bonus!",
                    style = MaterialTheme.typography.titleLarge,
                    color = InkDarkBrown,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Mission „${active.targetWord}“ erfüllt",
                    style = MaterialTheme.typography.labelLarge,
                    color = ValidGreen,
                    fontWeight = FontWeight.Bold
                )
            }

            MissionDifficultyStars(
                count = complexityStarCount(active.complexity),
                starSize = 17.dp
            )
        }
    }
}

@Composable
private fun MissionBonusPill(
    bonusPoints: Int,
    isCompleted: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (isCompleted) ValidGreen else CheeseGold,
        border = BorderStroke(
            width = 1.dp,
            color = if (isCompleted) ValidGreenBright else CheeseBorder
        ),
        modifier = modifier
    ) {
        Text(
            text = "+$bonusPoints Pkt",
            style = MaterialTheme.typography.labelMedium,
            color = if (isCompleted) ParchmentCream else InkDarkBrown,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun MissionWordTileRow(
    word: String,
    tileSize: Dp,
    spacing: Dp,
    showPoints: Boolean,
    isCompleted: Boolean,
    modifier: Modifier = Modifier
) {
    val symbols = remember(word) { splitMissionWordIntoTiles(word) }
    Row(
        modifier = modifier.semantics { contentDescription = word },
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (symbol in symbols) {
            MissionLetterTile(
                symbol = symbol,
                tileSize = tileSize,
                showPoints = showPoints,
                isCompleted = isCompleted
            )
        }
    }
}

@Composable
private fun MissionLetterTile(
    symbol: String,
    tileSize: Dp,
    showPoints: Boolean,
    isCompleted: Boolean
) {
    val density = LocalDensity.current
    val letterPoints = remember(symbol) {
        runCatching { LetterConfig.pointsForLetter(symbol) }.getOrNull()
    }
    val letterFontSize = with(density) {
        val ratio = if (symbol.length > 1) 0.44f else 0.54f
        (tileSize * ratio).toSp()
    }
    val pointFontSize = with(density) { (tileSize * 0.21f).toSp() }

    Box(
        modifier = Modifier.size(tileSize),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val corner = CornerRadius(size.minDimension * 0.18f)
            val shadowOffset = size.minDimension * 0.05f

            // Subtle warm tile drop shadow
            drawRoundRect(
                color = InkDarkBrown.copy(alpha = 0.22f),
                topLeft = Offset(0f, shadowOffset),
                size = Size(size.width, size.height - shadowOffset * 0.4f),
                cornerRadius = corner
            )

            // Parchment tile face gradient
            val topColor = if (isCompleted) MissionCompletedTileTop else MissionTileBevelHighlight
            val bottomColor = if (isCompleted) MissionCompletedTileBottom else ParchmentEdge
            drawRoundRect(
                brush = Brush.verticalGradient(colors = listOf(topColor, ParchmentLight, bottomColor)),
                topLeft = Offset.Zero,
                size = Size(size.width, size.height - shadowOffset),
                cornerRadius = corner
            )

            // Crisp warm border
            val borderColor = if (isCompleted) ValidGreenBright else LeatherGoldAccent
            drawRoundRect(
                color = borderColor,
                topLeft = Offset(1f, 1f),
                size = Size(size.width - 2f, size.height - shadowOffset - 2f),
                cornerRadius = corner,
                style = Stroke(width = (size.minDimension * 0.045f).coerceAtLeast(1.4f))
            )
        }

        Text(
            text = symbol,
            fontSize = letterFontSize,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.ExtraBold,
            color = if (isCompleted) ValidGreen else InkDarkBrown,
            maxLines = 1
        )

        if (showPoints && letterPoints != null) {
            Text(
                text = letterPoints.toString(),
                fontSize = pointFontSize,
                fontWeight = FontWeight.Bold,
                color = InkSoftBrown,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = tileSize * 0.11f, bottom = tileSize * 0.09f)
            )
        }
    }
}

@Composable
internal fun MissionDifficultyStars(
    count: Int,
    starSize: Dp,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(count.coerceIn(1, 3)) {
            Canvas(modifier = Modifier.size(starSize)) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val outerR = size.minDimension * 0.47f
                val innerR = outerR * 0.45f

                val starPath = Path()
                for (i in 0 until 10) {
                    val angleRad = (-90.0 + i * 36.0) * PI / 180.0
                    val radius = if (i % 2 == 0) outerR else innerR
                    val x = cx + (radius * cos(angleRad)).toFloat()
                    val y = cy + (radius * sin(angleRad)).toFloat()
                    if (i == 0) starPath.moveTo(x, y) else starPath.lineTo(x, y)
                }
                starPath.close()

                drawPath(
                    path = starPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(CheeseGoldLight, CheeseGold, SelectionAmber)
                    )
                )
                drawPath(
                    path = starPath,
                    color = CheeseBorder,
                    style = Stroke(
                        width = (size.minDimension * 0.08f).coerceAtLeast(1f),
                        join = StrokeJoin.Round
                    )
                )
            }
        }
    }
}

@Composable
internal fun MissionCheckmarkBadge(
    size: Dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val radius = this.size.minDimension / 2f
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        drawCircle(color = ValidGreen, radius = radius, center = center)
        drawCircle(
            color = ValidGreenBright,
            radius = radius - 1f,
            center = center,
            style = Stroke(width = (this.size.minDimension * 0.08f).coerceAtLeast(1f))
        )

        val checkPath = Path().apply {
            moveTo(this@Canvas.size.width * 0.27f, this@Canvas.size.height * 0.52f)
            lineTo(this@Canvas.size.width * 0.44f, this@Canvas.size.height * 0.69f)
            lineTo(this@Canvas.size.width * 0.74f, this@Canvas.size.height * 0.34f)
        }
        drawPath(
            path = checkPath,
            color = ParchmentCream,
            style = Stroke(
                width = (this.size.minDimension * 0.13f).coerceAtLeast(1.8f),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}
