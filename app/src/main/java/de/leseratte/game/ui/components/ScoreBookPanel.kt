package de.leseratte.game.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.leseratte.game.domain.engine.RottenTileEngine
import de.leseratte.game.domain.model.GamePhase
import de.leseratte.game.domain.model.RatMood
import de.leseratte.game.ui.theme.CheeseGold
import de.leseratte.game.ui.theme.DangerRed
import de.leseratte.game.ui.theme.DangerRedBright
import de.leseratte.game.ui.theme.InkDarkBrown
import de.leseratte.game.ui.theme.InkSoftBrown
import de.leseratte.game.ui.theme.LeatherDark
import de.leseratte.game.ui.theme.LeatherGoldAccent
import de.leseratte.game.ui.theme.LeatherGoldLight
import de.leseratte.game.ui.theme.LeatherRich
import de.leseratte.game.ui.theme.LibraryOakDeep
import de.leseratte.game.ui.theme.LibraryOakHighlight
import de.leseratte.game.ui.theme.LibraryWoodTrim
import de.leseratte.game.ui.theme.ParchmentCream
import de.leseratte.game.ui.theme.ParchmentEdge
import de.leseratte.game.ui.theme.ParchmentLight
import de.leseratte.game.ui.theme.SelectionAmber
import de.leseratte.game.ui.viewmodel.GameUiState

/**
 * Left split-screen sidebar containing:
 * - Animated [LeseratteAvatar] with live mood caption
 * - Leather-bound Score Book (points, high score, level + library rank, best word)
 * - Prominent "Neu mischen" refresh button + Tipp, Ton, Regeln, and Neu buttons
 */
@Composable
fun ScoreBookPanel(
    uiState: GameUiState,
    onRefreshBoard: () -> Unit,
    onHintRequested: () -> Unit,
    onToggleSound: () -> Unit,
    onOpenRules: () -> Unit,
    onNewGame: () -> Unit,
    onOpenMission: () -> Unit = {},
    onRefreshBlockedHint: () -> Unit = {},
    onHintBlockedHint: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val animatedProgress by animateFloatAsState(
        targetValue = uiState.levelProgress,
        label = "levelProgress"
    )
    val rottenPenalty = RottenTileEngine.refreshRottenCount(uiState.level)
    val hasMission = uiState.activeMission != null

    Column(
        modifier = modifier
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(if (hasMission) 10.dp else 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1. Leseratte Avatar + Mood Status Banner
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = LibraryOakDeep.copy(alpha = 0.72f),
            border = BorderStroke(
                width = 1.5.dp,
                color = if (uiState.hasLastChanceDanger) DangerRedBright else LibraryWoodTrim
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = if (hasMission) 8.dp else 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                LeseratteAvatar(
                    mood = uiState.ratMood,
                    level = uiState.level,
                    celebrationTrigger = uiState.missionCelebrationId,
                    modifier = Modifier.size(if (hasMission) 104.dp else 124.dp),
                    onClick = when {
                        uiState.canRefresh -> onRefreshBoard
                        uiState.phase == GamePhase.PLAYING -> onRefreshBlockedHint
                        else -> null
                    }
                )
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = moodCaption(uiState.ratMood),
                    style = MaterialTheme.typography.labelLarge,
                    color = when (uiState.ratMood) {
                        RatMood.PANIC, RatMood.GAME_OVER -> DangerRedBright
                        RatMood.EXCITED -> CheeseGold
                        RatMood.WORRIED -> SelectionAmber
                        else -> ParchmentCream
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 2
                )
            }
        }

        // 2. Leather-Bound Score Book ("Leder-Punktebuch")
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(LeatherRich, LeatherDark)
                    )
                )
                .border(
                    width = 2.dp,
                    color = LeatherGoldAccent,
                    shape = RoundedCornerShape(18.dp)
                )
                .padding(12.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header with Title & Level Badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "LESERATTE",
                        style = MaterialTheme.typography.titleLarge,
                        color = LeatherGoldLight,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = LeatherGoldAccent.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, LeatherGoldAccent)
                    ) {
                        Text(
                            text = "Level ${uiState.level}",
                            style = MaterialTheme.typography.labelLarge,
                            color = LeatherGoldLight,
                            modifier = Modifier
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .testTag("level_badge")
                        )
                    }
                }

                // Parchment inner ledger page for crisp score readability
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ParchmentLight,
                    border = BorderStroke(1.dp, ParchmentEdge),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column {
                                Text(
                                    text = "PUNKTE",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = InkSoftBrown
                                )
                                Text(
                                    text = uiState.score.toString(),
                                    style = MaterialTheme.typography.displaySmall,
                                    color = InkDarkBrown,
                                    modifier = Modifier.testTag("score_value")
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "HIGHSCORE",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = InkSoftBrown
                                )
                                Text(
                                    text = uiState.highScore.toString(),
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = LeatherRich,
                                    modifier = Modifier.testTag("highscore_value")
                                )
                            }
                        }

                        // Rank & Level progress bar
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = libraryRankTitle(uiState.level),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = InkDarkBrown
                                )
                                Text(
                                    text = "Ziel: ${uiState.nextLevelScore}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = InkSoftBrown
                                )
                            }
                            LinearProgressIndicator(
                                progress = { animatedProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = SelectionAmber,
                                trackColor = ParchmentEdge
                            )
                        }

                        // Round stats highlight (Best word & words played)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (uiState.stats.bestWord.isNotEmpty()) {
                                    "Bestes Wort: ${uiState.stats.bestWord} (${uiState.stats.bestWordScore})"
                                } else {
                                    "Wörter: ${uiState.stats.wordsPlayed}"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkSoftBrown,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 2b. Persistent Compact Mission Card (visible whenever a Level-Up mission is active)
        val activeMission = uiState.activeMission
        if (activeMission != null) {
            MissionStatusCard(
                mission = activeMission,
                compact = false,
                celebrationTrigger = uiState.missionCelebrationId,
                onClick = if (uiState.phase == GamePhase.PLAYING) onOpenMission else null,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 3. Primary Refresh Action ("Neu mischen") – fixed slot, dimmed when blocked by bottom rotten tile
        val refreshBlockedInPlay = !uiState.canRefresh && uiState.phase == GamePhase.PLAYING && !uiState.isLoading
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (refreshBlockedInPlay) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onRefreshBlockedHint
                        )
                    } else {
                        Modifier
                    }
                )
        ) {
            Button(
                onClick = onRefreshBoard,
                enabled = uiState.canRefresh,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SelectionAmber,
                    contentColor = InkDarkBrown,
                    disabledContainerColor = LibraryOakDeep.copy(alpha = 0.55f),
                    disabledContentColor = ParchmentCream.copy(alpha = 0.52f)
                ),
                border = if (!uiState.canRefresh) {
                    BorderStroke(1.2.dp, LibraryWoodTrim.copy(alpha = 0.45f))
                } else {
                    null
                },
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (uiState.canRefresh) 1f else 0.72f)
                    .testTag("btn_refresh")
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Neu mischen",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                    Text(
                        text = if (refreshBlockedInPlay) {
                            "Schimmelstein unten erst entfernen!"
                        } else {
                            "+$rottenPenalty Schimmel oben • bestehende 1 tiefer"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (uiState.canRefresh) {
                            InkDarkBrown.copy(alpha = 0.82f)
                        } else {
                            ParchmentCream.copy(alpha = 0.72f)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 4. Secondary Controls (2x2 clean grid for generous tablet touch targets)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val hintBlockedInPlay = !uiState.canUseHint && uiState.phase == GamePhase.PLAYING && !uiState.isLoading
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (hintBlockedInPlay) {
                                Modifier.clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = onHintBlockedHint
                                )
                            } else {
                                Modifier
                            }
                        )
                ) {
                    LibraryUtilityButton(
                        label = "Tipp (${uiState.hintsRemaining}/${uiState.maxHints})",
                        onClick = onHintRequested,
                        enabled = uiState.canUseHint,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_hint")
                    )
                }
                LibraryUtilityButton(
                    label = if (uiState.isSoundEnabled) "Ton: An" else "Ton: Aus",
                    onClick = onToggleSound,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("btn_sound")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LibraryUtilityButton(
                    label = "Regeln",
                    onClick = onOpenRules,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("btn_rules")
                )
                LibraryUtilityButton(
                    label = "Neues Spiel",
                    onClick = onNewGame,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("btn_new_game")
                )
            }
        }

        // Danger legend badge when Last Chance is active
        if (uiState.hasLastChanceDanger && uiState.phase == GamePhase.PLAYING) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = DangerRed.copy(alpha = 0.9f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("last_chance_banner")
            ) {
                Text(
                    text = "Letzte Chance! Verbaue den rot blinkenden Stein in diesem Zug!",
                    style = MaterialTheme.typography.labelLarge,
                    color = ParchmentCream,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun LibraryUtilityButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = 1.2.dp,
            color = if (enabled) LibraryWoodTrim else LibraryWoodTrim.copy(alpha = 0.4f)
        ),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = LibraryOakDeep.copy(alpha = 0.55f),
            contentColor = ParchmentCream,
            disabledContainerColor = LibraryOakDeep.copy(alpha = 0.35f),
            disabledContentColor = ParchmentCream.copy(alpha = 0.42f)
        ),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Compact responsive header bar for Portrait tablet layouts so score, Leseratte avatar,
 * level progress, and primary controls stay crisp with zero clipping.
 */
@Composable
fun PortraitInfoHeader(
    uiState: GameUiState,
    onRefreshBoard: () -> Unit,
    onHintRequested: () -> Unit,
    onOpenRules: () -> Unit,
    onNewGame: () -> Unit,
    onRefreshBlockedHint: () -> Unit = {},
    onHintBlockedHint: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val animatedProgress by animateFloatAsState(
        targetValue = uiState.levelProgress,
        label = "portraitLevelProgress"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Compact Leseratte Avatar card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = LibraryOakDeep.copy(alpha = 0.72f),
                border = BorderStroke(
                    width = 1.5.dp,
                    color = if (uiState.hasLastChanceDanger) DangerRedBright else LibraryWoodTrim
                ),
                modifier = Modifier.size(86.dp)
            ) {
                Box(
                    modifier = Modifier.padding(6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    LeseratteAvatar(
                        mood = uiState.ratMood,
                        level = uiState.level,
                        celebrationTrigger = uiState.missionCelebrationId,
                        modifier = Modifier.size(72.dp),
                        onClick = when {
                            uiState.canRefresh -> onRefreshBoard
                            uiState.phase == GamePhase.PLAYING -> onRefreshBlockedHint
                            else -> null
                        }
                    )
                }
            }

            // Compact Leather Score Book (fixed height matching avatar row for zero layout shift)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.verticalGradient(colors = listOf(LeatherRich, LeatherDark))
                    )
                    .border(
                        width = 1.8.dp,
                        color = LeatherGoldAccent,
                        shape = RoundedCornerShape(16.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column {
                                Text(
                                    text = "PUNKTE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LeatherGoldLight.copy(alpha = 0.85f)
                                )
                                Text(
                                    text = uiState.score.toString(),
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = ParchmentCream,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.testTag("score_value")
                                )
                            }
                            Column {
                                Text(
                                    text = "HIGHSCORE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LeatherGoldLight.copy(alpha = 0.85f)
                                )
                                Text(
                                    text = uiState.highScore.toString(),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = LeatherGoldLight,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.testTag("highscore_value")
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = LeatherGoldAccent.copy(alpha = 0.24f),
                            border = BorderStroke(1.dp, LeatherGoldAccent)
                        ) {
                            Text(
                                text = "Level ${uiState.level}",
                                style = MaterialTheme.typography.labelLarge,
                                color = LeatherGoldLight,
                                modifier = Modifier
                                    .padding(horizontal = 10.dp, vertical = 3.dp)
                                    .testTag("level_badge")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = libraryRankTitle(uiState.level),
                            style = MaterialTheme.typography.labelMedium,
                            color = ParchmentCream,
                            maxLines = 1
                        )
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            modifier = Modifier
                                .weight(1f)
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = SelectionAmber,
                            trackColor = LibraryOakDeep.copy(alpha = 0.65f)
                        )
                        Text(
                            text = "Ziel: ${uiState.nextLevelScore}",
                            style = MaterialTheme.typography.labelSmall,
                            color = LeatherGoldLight,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Compact horizontal utility bar for Portrait (fixed height for zero layout shift)
        val refreshBlockedInPlay = !uiState.canRefresh && uiState.phase == GamePhase.PLAYING && !uiState.isLoading
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1.3f)
                    .fillMaxHeight()
                    .then(
                        if (refreshBlockedInPlay) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onRefreshBlockedHint
                            )
                        } else {
                            Modifier
                        }
                    )
            ) {
                Button(
                    onClick = onRefreshBoard,
                    enabled = uiState.canRefresh,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SelectionAmber,
                        contentColor = InkDarkBrown,
                        disabledContainerColor = LibraryOakDeep.copy(alpha = 0.55f),
                        disabledContentColor = ParchmentCream.copy(alpha = 0.52f)
                    ),
                    border = if (!uiState.canRefresh) {
                        BorderStroke(1.2.dp, LibraryWoodTrim.copy(alpha = 0.45f))
                    } else {
                        null
                    },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .alpha(if (uiState.canRefresh) 1f else 0.72f)
                        .testTag("btn_refresh")
                ) {
                    Text(
                        text = "Neu mischen",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val hintBlockedInPlay = !uiState.canUseHint && uiState.phase == GamePhase.PLAYING && !uiState.isLoading
            Box(
                modifier = Modifier
                    .weight(1.05f)
                    .fillMaxHeight()
                    .then(
                        if (hintBlockedInPlay) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onHintBlockedHint
                            )
                        } else {
                            Modifier
                        }
                    )
            ) {
                LibraryUtilityButton(
                    label = "Tipp (${uiState.hintsRemaining}/${uiState.maxHints})",
                    onClick = onHintRequested,
                    enabled = uiState.canUseHint,
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .testTag("btn_hint")
                )
            }
            LibraryUtilityButton(
                label = "Regeln",
                onClick = onOpenRules,
                modifier = Modifier
                    .weight(0.90f)
                    .fillMaxHeight()
                    .testTag("btn_rules")
            )
            LibraryUtilityButton(
                label = "Neues Spiel",
                onClick = onNewGame,
                modifier = Modifier
                    .weight(1.05f)
                    .fillMaxHeight()
                    .testTag("btn_new_game")
            )
        }
    }
}

private fun moodCaption(mood: RatMood): String = when (mood) {
    RatMood.CALM -> "Schmökert gemütlich"
    RatMood.EXCITED -> "Käse-starkes Wort!"
    RatMood.WORRIED -> "Schimmel rückt näher …"
    RatMood.PANIC -> "Achtung – Letzte Chance!"
    RatMood.SHUFFLING -> "Regal wird neu geordnet!"
    RatMood.GAME_OVER -> "Die Seiten sind angeknabbert …"
}

private fun libraryRankTitle(level: Int): String = when (level) {
    1 -> "Büchermaus"
    2 -> "Seitenwender"
    3 -> "Regalhüter"
    4 -> "Schriftgelehrter"
    5 -> "Bibliothekar"
    else -> "Meister-Leseratte"
}
