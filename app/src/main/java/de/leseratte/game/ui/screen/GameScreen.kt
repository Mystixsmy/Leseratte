package de.leseratte.game.ui.screen

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.leseratte.game.domain.model.BoardPosition
import de.leseratte.game.domain.model.GamePhase
import de.leseratte.game.domain.model.InvalidWordReason
import de.leseratte.game.domain.model.RatMood
import de.leseratte.game.domain.model.TileType
import de.leseratte.game.ui.components.COMPACT_MISSION_BAR_HEIGHT
import de.leseratte.game.ui.components.HexBoardView
import de.leseratte.game.ui.components.LeseratteAvatar
import de.leseratte.game.ui.components.LevelUpMissionDialog
import de.leseratte.game.ui.components.MissionBonusToast
import de.leseratte.game.ui.components.MissionPlaceholderStrip
import de.leseratte.game.ui.components.MissionStatusCard
import de.leseratte.game.ui.components.PortraitInfoHeader
import de.leseratte.game.ui.components.ScoreBookPanel
import de.leseratte.game.ui.theme.BerryRuby
import de.leseratte.game.ui.theme.CheeseGold
import de.leseratte.game.ui.theme.CrystalSapphire
import de.leseratte.game.ui.theme.DangerRed
import de.leseratte.game.ui.theme.DangerRedBright
import de.leseratte.game.ui.theme.InkDarkBrown
import de.leseratte.game.ui.theme.InkSoftBrown
import de.leseratte.game.ui.theme.LeatherGoldAccent
import de.leseratte.game.ui.theme.LeatherRich
import de.leseratte.game.ui.theme.LibraryOakDark
import de.leseratte.game.ui.theme.LibraryOakDeep
import de.leseratte.game.ui.theme.LibraryOakHighlight
import de.leseratte.game.ui.theme.LibraryOakMedium
import de.leseratte.game.ui.theme.LibraryWoodTrim
import de.leseratte.game.ui.theme.ParchmentCream
import de.leseratte.game.ui.theme.ParchmentEdge
import de.leseratte.game.ui.theme.ParchmentLight
import de.leseratte.game.ui.theme.SelectionAmber
import de.leseratte.game.ui.theme.ValidGreen
import de.leseratte.game.ui.theme.ValidGreenBright
import de.leseratte.game.ui.viewmodel.FeedbackType
import de.leseratte.game.ui.viewmodel.GameUiState
import de.leseratte.game.ui.viewmodel.GameViewModel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private val WORD_CONTROL_BAR_HEIGHT = 84.dp

/**
 * Stateful Tablet Landscape game screen connected to [GameViewModel].
 */
@Composable
fun GameScreen(
    viewModel: GameViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()

    GameScreenContent(
        uiState = uiState,
        onTileTapped = viewModel::onTileTapped,
        onTileDragEnter = viewModel::onTileDragEnter,
        onSubmitWord = viewModel::onSubmitWord,
        onClearSelection = viewModel::onClearSelection,
        onRefreshBoard = viewModel::onRefreshBoard,
        onRefreshBlockedHint = viewModel::onRefreshBlockedHint,
        onHintRequested = viewModel::onHintRequested,
        onHintBlockedHint = viewModel::onHintBlockedHint,
        onToggleSound = viewModel::onToggleSound,
        onShowRulesDialog = viewModel::onShowRulesDialog,
        onShowMissionPanel = viewModel::onShowMissionPanel,
        onDismissMissionPanel = viewModel::onDismissMissionPanel,
        onNewGame = viewModel::onNewGame,
        onSkipGameOverAnimation = viewModel::onSkipGameOverAnimation,
        modifier = modifier
    )
}

/**
 * Stateless responsive tablet game layout (Landscape & Portrait compatible):
 * - Landscape (`maxWidth >= maxHeight`): Split-Screen with [ScoreBookPanel] (~35%) and board (~65%)
 * - Portrait (`maxHeight > maxWidth`): [PortraitInfoHeader] + compact [MissionStatusCard] + board
 */
@Composable
fun GameScreenContent(
    uiState: GameUiState,
    onTileTapped: (BoardPosition) -> Unit,
    onTileDragEnter: (BoardPosition) -> Unit,
    onSubmitWord: () -> Unit,
    onClearSelection: () -> Unit,
    onRefreshBoard: () -> Unit,
    onHintRequested: () -> Unit,
    onToggleSound: () -> Unit,
    onShowRulesDialog: (Boolean) -> Unit,
    onNewGame: () -> Unit,
    onRefreshBlockedHint: () -> Unit = {},
    onHintBlockedHint: () -> Unit = {},
    onShowMissionPanel: (Boolean) -> Unit = {},
    onDismissMissionPanel: () -> Unit = {},
    onSkipGameOverAnimation: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        // Warm library oak bookshelf background
        LibraryOakBackground(modifier = Modifier.fillMaxSize())

        if (uiState.isLoading) {
            LoadingLibraryOverlay(modifier = Modifier.align(Alignment.Center))
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
            ) {
                val isLandscape = maxWidth >= maxHeight
                if (isLandscape) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        // Left column (~35% width): Leseratte Avatar, Leather Score Book, Mission Card, Controls
                        ScoreBookPanel(
                            uiState = uiState,
                            onRefreshBoard = onRefreshBoard,
                            onHintRequested = onHintRequested,
                            onToggleSound = onToggleSound,
                            onOpenRules = { onShowRulesDialog(true) },
                            onNewGame = onNewGame,
                            onOpenMission = { onShowMissionPanel(true) },
                            onRefreshBlockedHint = onRefreshBlockedHint,
                            onHintBlockedHint = onHintBlockedHint,
                            modifier = Modifier.weight(0.35f)
                        )

                        // Right column (~65% width): Fixed-height Word Preview Bar + 7-Column Word-Puzzle Board
                        Column(
                            modifier = Modifier
                                .weight(0.65f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            WordControlBar(
                                uiState = uiState,
                                onSubmitWord = onSubmitWord,
                                onClearSelection = onClearSelection,
                                onToggleSound = onToggleSound,
                                modifier = Modifier.fillMaxWidth()
                            )

                            BoardWithFloatingOverlays(
                                uiState = uiState,
                                onTileTapped = onTileTapped,
                                onTileDragEnter = onTileDragEnter,
                                onSkipGameOverAnimation = onSkipGameOverAnimation,
                                showLastChanceOverlay = false,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            )
                        }
                    }
                } else {
                    // Portrait Tablet layout: Fixed-height Top Info Bar -> Fixed-height Mission Slot -> Fixed-height Word Bar -> Board
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PortraitInfoHeader(
                            uiState = uiState,
                            onRefreshBoard = onRefreshBoard,
                            onHintRequested = onHintRequested,
                            onOpenRules = { onShowRulesDialog(true) },
                            onNewGame = onNewGame,
                            onRefreshBlockedHint = onRefreshBlockedHint,
                            onHintBlockedHint = onHintBlockedHint,
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Permanent fixed-height Mission slot so Level 1 -> Level 2 never shifts the board
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(COMPACT_MISSION_BAR_HEIGHT)
                        ) {
                            val activeMission = uiState.activeMission
                            if (activeMission != null) {
                                MissionStatusCard(
                                    mission = activeMission,
                                    compact = true,
                                    celebrationTrigger = uiState.missionCelebrationId,
                                    onClick = if (uiState.phase == GamePhase.PLAYING) {
                                        { onShowMissionPanel(true) }
                                    } else {
                                        null
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                MissionPlaceholderStrip(modifier = Modifier.fillMaxSize())
                            }
                        }

                        WordControlBar(
                            uiState = uiState,
                            onSubmitWord = onSubmitWord,
                            onClearSelection = onClearSelection,
                            onToggleSound = onToggleSound,
                            modifier = Modifier.fillMaxWidth()
                        )

                        BoardWithFloatingOverlays(
                            uiState = uiState,
                            onTileTapped = onTileTapped,
                            onTileDragEnter = onTileDragEnter,
                            onSkipGameOverAnimation = onSkipGameOverAnimation,
                            showLastChanceOverlay = true,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }
                }
            }
        }

        val activeMission = uiState.activeMission
        if (uiState.showMissionPanel &&
            activeMission != null &&
            uiState.phase == GamePhase.PLAYING &&
            !uiState.isLoading
        ) {
            LevelUpMissionDialog(
                level = uiState.level,
                mission = activeMission,
                unlockedOutfitTier = uiState.unlockedOutfitTier,
                onDismiss = onDismissMissionPanel
            )
        }

        if (uiState.showRulesDialog) {
            RulesDialog(onDismiss = { onShowRulesDialog(false) })
        }

        if (uiState.phase == GamePhase.GAME_OVER && !uiState.isLoading) {
            GameOverDialog(
                score = uiState.score,
                highScore = uiState.highScore,
                level = uiState.level,
                stats = uiState.stats,
                onRestart = onNewGame
            )
        }
    }
}

/**
 * Hosts [HexBoardView] together with non-blocking floating overlays (score feedback toast,
 * mission bonus toast, and optional Portrait Last Chance banner) so status messages never
 * alter the board's bounding box or intercept tile touches.
 */
@Composable
private fun BoardWithFloatingOverlays(
    uiState: GameUiState,
    onTileTapped: (BoardPosition) -> Unit,
    onTileDragEnter: (BoardPosition) -> Unit,
    onSkipGameOverAnimation: () -> Unit,
    showLastChanceOverlay: Boolean,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        HexBoardView(
            board = uiState.board,
            selectedPath = uiState.selectedPath,
            hasLastChanceDanger = uiState.hasLastChanceDanger,
            refreshCount = uiState.stats.refreshCount,
            onTileTapped = onTileTapped,
            onTileDragEnter = onTileDragEnter,
            phase = uiState.phase,
            rotWaveDistances = uiState.rotWaveDistances,
            maxRotWaveDistance = uiState.maxRotWaveDistance,
            rotWaveDurationMs = uiState.gameOverWaveDurationMs,
            onSkipGameOverAnimation = onSkipGameOverAnimation,
            modifier = Modifier.fillMaxSize()
        )

        // Non-blocking floating feedback & mission bonus stack over the top edge of the board
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp, start = 12.dp, end = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FloatingFeedbackOverlay(
                message = uiState.feedbackMessage,
                feedbackId = uiState.feedbackId,
                feedbackType = uiState.feedbackType
            )

            MissionBonusToast(
                mission = uiState.lastCompletedMission,
                celebrationId = uiState.missionCelebrationId
            )
        }

        // Non-blocking Portrait Last Chance warning pinned near the bottom danger shelf
        if (showLastChanceOverlay && uiState.hasLastChanceDanger && uiState.phase == GamePhase.PLAYING) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = DangerRed.copy(alpha = 0.92f),
                border = BorderStroke(1.5.dp, DangerRedBright),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag("last_chance_banner")
            ) {
                Text(
                    text = "Letzte Chance! Verbaue den rot blinkenden Stein in diesem Zug!",
                    style = MaterialTheme.typography.labelLarge,
                    color = ParchmentCream,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }
    }
}

/**
 * Non-blocking floating overlay for post-submit score, invalid word, shuffle, and hint messages.
 * Smoothly fades in, drifts gently upward via [graphicsLayer], and fades out after ~1.1s without
 * shifting any surrounding layout or intercepting touches on the board underneath.
 */
@Composable
private fun FloatingFeedbackOverlay(
    message: String?,
    feedbackId: Int,
    feedbackType: FeedbackType,
    modifier: Modifier = Modifier
) {
    var displayedMessage by remember { mutableStateOf<String?>(null) }
    var displayedType by remember { mutableStateOf(FeedbackType.INFO) }
    val alphaAnim = remember { Animatable(0f) }
    val offsetYAnim = remember { Animatable(12f) }

    LaunchedEffect(feedbackId) {
        if (feedbackId > 0 && !message.isNullOrBlank()) {
            displayedMessage = message
            displayedType = feedbackType
            alphaAnim.snapTo(0f)
            offsetYAnim.snapTo(12f)
            coroutineScope {
                launch {
                    alphaAnim.animateTo(1f, animationSpec = tween(durationMillis = 170, easing = FastOutSlowInEasing))
                }
                launch {
                    offsetYAnim.animateTo(0f, animationSpec = tween(durationMillis = 170, easing = FastOutSlowInEasing))
                }
            }
            delay(850L)
            coroutineScope {
                launch {
                    offsetYAnim.animateTo(-18f, animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing))
                }
                launch {
                    alphaAnim.animateTo(0f, animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing))
                }
            }
            displayedMessage = null
        } else if (feedbackId == 0) {
            alphaAnim.snapTo(0f)
            displayedMessage = null
        }
    }

    val text = displayedMessage ?: return
    if (alphaAnim.value <= 0.01f) return

    val borderColor = when (displayedType) {
        FeedbackType.WORD_ACCEPTED -> ValidGreenBright
        FeedbackType.INVALID_WORD -> DangerRed
        FeedbackType.INFO -> LeatherGoldAccent
    }
    val textColor = when (displayedType) {
        FeedbackType.WORD_ACCEPTED -> ValidGreen
        FeedbackType.INVALID_WORD -> LeatherRich
        FeedbackType.INFO -> InkDarkBrown
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = ParchmentCream.copy(alpha = 0.96f),
        border = BorderStroke(2.dp, borderColor),
        shadowElevation = 8.dp,
        modifier = modifier
            .graphicsLayer {
                alpha = alphaAnim.value
                translationY = offsetYAnim.value * density
            }
            .testTag("feedback_banner")
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.ExtraBold,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

/**
 * Fixed-height word preview & action bar ([WORD_CONTROL_BAR_HEIGHT]) that never changes size
 * between 0 tiles, 1 tile, multi-tile bonus previews, or post-submit states.
 */
@Composable
private fun WordControlBar(
    uiState: GameUiState,
    onSubmitWord: () -> Unit,
    onClearSelection: () -> Unit,
    onToggleSound: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ParchmentLight,
        border = BorderStroke(
            width = 2.dp,
            color = if (uiState.isCurrentWordValid) ValidGreenBright else LeatherGoldAccent
        ),
        modifier = modifier
            .fillMaxWidth()
            .height(WORD_CONTROL_BAR_HEIGHT)
            .testTag("word_control_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Fixed two-slot column: Row 1 = Word + Live Points, Row 2 = Reserved Hints/Badges slot
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = uiState.currentWord.ifEmpty { "Buchstaben wählen …" },
                        style = MaterialTheme.typography.headlineMedium,
                        color = if (uiState.currentWord.isNotEmpty()) {
                            InkDarkBrown
                        } else {
                            InkSoftBrown.copy(alpha = 0.65f)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .testTag("current_word_text")
                    )

                    if (uiState.isCurrentWordValid) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = ValidGreen
                        ) {
                            Text(
                                text = "✓ +${uiState.previewPoints} Pkt",
                                style = MaterialTheme.typography.labelLarge,
                                color = ParchmentCream,
                                maxLines = 1,
                                modifier = Modifier
                                    .padding(horizontal = 10.dp, vertical = 3.dp)
                                    .testTag("word_preview_points")
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Permanently reserved second row (fixed 24.dp height -> 0 px layout shift on 1st tile tap)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (uiState.currentWord.isEmpty()) {
                        Text(
                            text = "Tippe oder wische über Nachbarsteine",
                            style = MaterialTheme.typography.labelMedium,
                            color = InkSoftBrown,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.alpha(0.62f)
                        )
                    } else if (uiState.isCurrentWordValid) {
                        val matchingMission = uiState.activeMission?.takeIf {
                            !it.isCompleted && it.targetWord == uiState.currentWord
                        }
                        if (matchingMission != null) {
                            PreviewBadge(
                                text = "★ Mission +${matchingMission.bonusPoints}",
                                background = ValidGreen,
                                contentColor = ParchmentCream,
                                modifier = Modifier.testTag("word_mission_match_badge")
                            )
                        }
                        if (uiState.previewBonusMultiplier > 1.0) {
                            val multText = String.format(Locale.GERMAN, "Bonus ×%.1f", uiState.previewBonusMultiplier)
                            PreviewBadge(
                                text = multText,
                                background = SelectionAmber,
                                contentColor = InkDarkBrown,
                                modifier = Modifier.testTag("word_bonus_badge")
                            )
                        }
                        when (uiState.previewSpawnedBonus) {
                            TileType.BONUS_CHEESE -> PreviewBadge(
                                text = "→ Goldener Käse",
                                background = CheeseGold,
                                contentColor = InkDarkBrown
                            )
                            TileType.BONUS_BERRY -> PreviewBadge(
                                text = "→ Rubin-Beere",
                                background = BerryRuby,
                                contentColor = ParchmentCream
                            )
                            TileType.BONUS_CRYSTAL -> PreviewBadge(
                                text = "→ Saphir-Kristall",
                                background = CrystalSapphire,
                                contentColor = ParchmentCream
                            )
                            else -> Unit
                        }
                    } else {
                        val hint = when (uiState.invalidWordReason) {
                            InvalidWordReason.TOO_SHORT -> "Noch zu kurz (mind. 3 Buchstaben)"
                            InvalidWordReason.NOT_IN_DICTIONARY -> "Nicht im Wörterbuch"
                            else -> ""
                        }
                        if (hint.isNotEmpty()) {
                            Text(
                                text = hint,
                                style = MaterialTheme.typography.labelMedium,
                                color = InkSoftBrown,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Clear button ("Leeren") – fixed size in slot
            OutlinedButton(
                onClick = onClearSelection,
                enabled = uiState.selectedPath.isNotEmpty() && uiState.phase == GamePhase.PLAYING,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.5.dp, InkSoftBrown.copy(alpha = 0.5f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = InkDarkBrown
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("btn_clear")
            ) {
                Text(
                    text = "Leeren",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }

            // Submit button ("Einreichen") – fixed size in slot
            Button(
                onClick = onSubmitWord,
                enabled = uiState.isCurrentWordValid && uiState.phase == GamePhase.PLAYING,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ValidGreen,
                    contentColor = ParchmentCream,
                    disabledContainerColor = ParchmentEdge,
                    disabledContentColor = InkSoftBrown.copy(alpha = 0.55f)
                ),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("btn_submit")
            ) {
                Text(
                    text = "Einreichen",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }

            // Easily accessible speaker icon toggle in the top bar
            SpeakerToggleButton(
                isSoundEnabled = uiState.isSoundEnabled,
                onToggleSound = onToggleSound
            )
        }
    }
}

@Composable
private fun SpeakerToggleButton(
    isSoundEnabled: Boolean,
    onToggleSound: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = if (isSoundEnabled) "Ton ausschalten" else "Ton einschalten"
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isSoundEnabled) ParchmentCream else ParchmentEdge.copy(alpha = 0.7f),
        border = BorderStroke(1.5.dp, if (isSoundEnabled) LeatherGoldAccent else InkSoftBrown.copy(alpha = 0.45f)),
        modifier = modifier.size(48.dp)
    ) {
        IconButton(
            onClick = onToggleSound,
            modifier = Modifier
                .fillMaxSize()
                .testTag("btn_top_sound_toggle")
                .semantics { contentDescription = label }
        ) {
            Canvas(modifier = Modifier.size(24.dp)) {
                val w = size.width
                val h = size.height
                val iconColor = if (isSoundEnabled) InkDarkBrown else InkSoftBrown

                // Classic speaker cone silhouette
                val speakerPath = Path().apply {
                    moveTo(w * 0.12f, h * 0.37f)
                    lineTo(w * 0.32f, h * 0.37f)
                    lineTo(w * 0.55f, h * 0.18f)
                    lineTo(w * 0.55f, h * 0.82f)
                    lineTo(w * 0.32f, h * 0.63f)
                    lineTo(w * 0.12f, h * 0.63f)
                    close()
                }
                drawPath(speakerPath, color = iconColor)

                if (isSoundEnabled) {
                    val waveStroke = Stroke(width = w * 0.085f, cap = StrokeCap.Round)
                    drawArc(
                        color = iconColor,
                        startAngle = -42f,
                        sweepAngle = 84f,
                        useCenter = false,
                        topLeft = Offset(w * 0.45f, h * 0.28f),
                        size = Size(w * 0.30f, h * 0.44f),
                        style = waveStroke
                    )
                    drawArc(
                        color = iconColor,
                        startAngle = -46f,
                        sweepAngle = 92f,
                        useCenter = false,
                        topLeft = Offset(w * 0.50f, h * 0.16f),
                        size = Size(w * 0.42f, h * 0.68f),
                        style = waveStroke
                    )
                } else {
                    // Crisp mute X / slash
                    drawLine(
                        color = DangerRed,
                        start = Offset(w * 0.65f, h * 0.34f),
                        end = Offset(w * 0.90f, h * 0.66f),
                        strokeWidth = w * 0.10f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = DangerRed,
                        start = Offset(w * 0.90f, h * 0.34f),
                        end = Offset(w * 0.65f, h * 0.66f),
                        strokeWidth = w * 0.10f,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewBadge(
    text: String,
    background: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = background,
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun LibraryOakBackground(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(LibraryOakMedium, LibraryOakDark, LibraryOakDeep)
            )
        )
        // Subtle horizontal oak bookshelf planks
        val plankHeight = size.height / 6f
        for (i in 1..5) {
            val y = i * plankHeight
            drawLine(
                color = LibraryOakDeep.copy(alpha = 0.45f),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 3f
            )
            drawLine(
                color = LibraryOakHighlight.copy(alpha = 0.25f),
                start = Offset(0f, y + 3f),
                end = Offset(size.width, y + 3f),
                strokeWidth = 2f
            )
        }
    }
}

@Composable
private fun LoadingLibraryOverlay(modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = LibraryOakMedium,
        border = BorderStroke(2.dp, LibraryWoodTrim),
        modifier = modifier.padding(24.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 36.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            LeseratteAvatar(
                mood = RatMood.CALM,
                modifier = Modifier.size(110.dp)
            )
            Text(
                text = "Leseratte schlägt das Wörterbuch auf …",
                style = MaterialTheme.typography.titleLarge,
                color = ParchmentCream
            )
            Spacer(modifier = Modifier.height(2.dp))
            CircularProgressIndicator(
                color = SelectionAmber,
                modifier = Modifier.size(32.dp)
            )
        }
    }
}
