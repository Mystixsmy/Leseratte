package de.leseratte.game.ui.screen

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.leseratte.game.domain.model.GameStats
import de.leseratte.game.domain.model.RatMood
import de.leseratte.game.ui.components.LeseratteAvatar
import de.leseratte.game.ui.theme.CheeseGold
import de.leseratte.game.ui.theme.InkDarkBrown
import de.leseratte.game.ui.theme.InkSoftBrown
import de.leseratte.game.ui.theme.LeatherGoldAccent
import de.leseratte.game.ui.theme.LeatherRich
import de.leseratte.game.ui.theme.ParchmentCream
import de.leseratte.game.ui.theme.ParchmentEdge
import de.leseratte.game.ui.theme.ParchmentLight
import de.leseratte.game.ui.theme.SelectionAmber

/**
 * End-of-round summary dialog displayed when a Last Chance rotten tile is missed.
 */
@Composable
fun GameOverDialog(
    score: Int,
    highScore: Int,
    level: Int,
    stats: GameStats,
    onRestart: () -> Unit
) {
    val isNewHighScore = score > 0 && score >= highScore
    val enterAnim = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        enterAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
        )
    }

    Dialog(
        onDismissRequest = { /* Require explicit restart tap */ },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        val progress = enterAnim.value
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = ParchmentLight,
            border = BorderStroke(3.dp, LeatherGoldAccent),
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth(0.84f)
                .graphicsLayer {
                    alpha = progress
                    scaleX = 0.94f + 0.06f * progress
                    scaleY = 0.94f + 0.06f * progress
                }
                .testTag("game_over_dialog")
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                LeseratteAvatar(
                    mood = RatMood.GAME_OVER,
                    level = level,
                    animate = false,
                    modifier = Modifier.size(112.dp)
                )

                Text(
                    text = "Spiel vorbei",
                    style = MaterialTheme.typography.headlineMedium,
                    color = LeatherRich
                )

                Text(
                    text = "Ein verfaulter Buchstabe hat sich durch den Regalboden gefressen.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoftBrown,
                    textAlign = TextAlign.Center
                )

                if (isNewHighScore) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = CheeseGold,
                        border = BorderStroke(1.dp, InkDarkBrown.copy(alpha = 0.25f))
                    ) {
                        Text(
                            text = "Neuer Highscore!",
                            style = MaterialTheme.typography.labelLarge,
                            color = InkDarkBrown,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                        )
                    }
                }

                // Summary ledger card
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ParchmentCream,
                    border = BorderStroke(1.dp, ParchmentEdge),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatRow(label = "Endpunktzahl", value = score.toString(), emphasized = true)
                        StatRow(label = "Highscore", value = highScore.toString())
                        HorizontalDivider(color = ParchmentEdge)
                        StatRow(label = "Erreichtes Level", value = "Level $level")
                        StatRow(label = "Gespielte Wörter", value = stats.wordsPlayed.toString())
                        StatRow(
                            label = "Längstes Wort",
                            value = stats.longestWord.ifEmpty { "—" }
                        )
                        StatRow(
                            label = "Bestes Wort",
                            value = if (stats.bestWord.isNotEmpty()) {
                                "${stats.bestWord} (${stats.bestWordScore} Pkt)"
                            } else {
                                "—"
                            }
                        )
                        StatRow(
                            label = "Gerettete Schimmel-Steine",
                            value = stats.rottenTilesCleared.toString()
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = onRestart,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SelectionAmber,
                        contentColor = InkDarkBrown
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("btn_game_over_restart")
                ) {
                    Text(
                        text = "Neues Spiel starten",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

@Composable
private fun StatRow(
    label: String,
    value: String,
    emphasized: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = InkSoftBrown
        )
        Text(
            text = value,
            style = if (emphasized) {
                MaterialTheme.typography.titleLarge
            } else {
                MaterialTheme.typography.titleMedium
            },
            color = if (emphasized) LeatherRich else InkDarkBrown,
            fontWeight = FontWeight.Bold
        )
    }
}
