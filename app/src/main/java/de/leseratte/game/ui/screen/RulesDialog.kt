package de.leseratte.game.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.leseratte.game.domain.model.Tile
import de.leseratte.game.domain.model.TileType
import de.leseratte.game.ui.components.TileView
import de.leseratte.game.ui.theme.InkDarkBrown
import de.leseratte.game.ui.theme.InkSoftBrown
import de.leseratte.game.ui.theme.LeatherGoldAccent
import de.leseratte.game.ui.theme.LeatherRich
import de.leseratte.game.ui.theme.ParchmentCream
import de.leseratte.game.ui.theme.ParchmentEdge
import de.leseratte.game.ui.theme.ParchmentLight
import de.leseratte.game.ui.theme.SelectionAmber

/**
 * Concise, easy-to-read German rules dialog with live mini tile previews
 * (Golden Cheese, Ruby Berry, Sapphire Crystal, and Rotten Last Chance tile).
 */
@Composable
fun RulesDialog(
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = ParchmentLight,
            border = BorderStroke(3.dp, LeatherGoldAccent),
            modifier = Modifier
                .widthIn(max = 660.dp)
                .fillMaxWidth(0.88f)
                .testTag("rules_dialog")
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "So funktioniert Leseratte",
                    style = MaterialTheme.typography.headlineMedium,
                    color = LeatherRich
                )

                RuleSection(
                    title = "1. Wörter verbinden",
                    body = "Tippe benachbarte Buchstaben nacheinander an oder wische mit dem Finger über das Brett (jeder Stein hat bis zu 6 Nachbarn). " +
                        "Wörter ab 3 Buchstaben zählen. Der Kombi-Stein „Qu“ zählt als 2 Buchstaben, und „ß“ wird automatisch als „SS“ gewertet. " +
                        "Erneutes Tippen auf den letzten Stein hebt ihn wieder auf."
                )

                HorizontalDivider(color = ParchmentEdge)

                Text(
                    text = "2. Bonus-Steine für lange Wörter",
                    style = MaterialTheme.typography.titleMedium,
                    color = InkDarkBrown,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Für lange Wörter rutscht oben ein besonderer Bonus-Stein nach. Wenn du ihn später in einem Wort verwendest, vervielfacht er die gesamten Wortpunkte (mehrere Bonus-Steine multiplizieren sich!):",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoftBrown
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BonusPreviewRow(
                        sampleTile = Tile(1, "K", 4, TileType.BONUS_CHEESE, 0, 0),
                        title = "5 Buchstaben → Goldener Käsestein (×1,5)",
                        description = "Emmentaler-Gold für leckere Extrapunkte."
                    )
                    BonusPreviewRow(
                        sampleTile = Tile(2, "B", 3, TileType.BONUS_BERRY, 0, 0),
                        title = "6 Buchstaben → Rubin-Beere (×2,0)",
                        description = "Verdoppelt die Punkte deines Wortes."
                    )
                    BonusPreviewRow(
                        sampleTile = Tile(3, "M", 3, TileType.BONUS_CRYSTAL, 0, 0),
                        title = "7+ Buchstaben → Saphir-Kristall (×3,0)",
                        description = "Verdreifacht die gesamten Wortpunkte!"
                    )
                }

                HorizontalDivider(color = ParchmentEdge)

                BonusPreviewRow(
                    sampleTile = Tile(4, "S", 1, TileType.ROTTEN, 0, 0, isLastChance = true),
                    title = "3. Verfaulte Buchstaben & Letzte Chance",
                    description = "Kurze Wörter (3–4 Buchstaben) lassen ab höheren Levels öfter schimmelige Steine erscheinen. " +
                        "Sie fressen sich pro Zug 1 Feld nach unten. Erreicht ein Stein die unterste Reihe, blinkt er 1 Runde lang rot (Letzte Chance) – " +
                        "erst wenn du ihn im nächsten Zug NICHT in einem Wort rettest, ist das Spiel vorbei."
                )

                HorizontalDivider(color = ParchmentEdge)

                RuleSection(
                    title = "4. Neu mischen",
                    body = "Wenn du feststeckst, tippe auf „Neu mischen“ oder die Leseratte. Normale Steine werden neu gewürfelt, " +
                        "bestehende verfaulte Steine rutschen dabei 1 Zeile tiefer (kein sofortiges Game Over) und neue verfaulte Steine erscheinen nur ganz oben. " +
                        "Liegt bereits ein verfaulter Stein auf der untersten Zeile, ist „Neu mischen“ gesperrt, bis er entfernt wurde."
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SelectionAmber,
                            contentColor = InkDarkBrown
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("btn_close_rules")
                    ) {
                        Text(
                            text = "Verstanden",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RuleSection(
    title: String,
    body: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = InkDarkBrown,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = InkSoftBrown
        )
    }
}

@Composable
private fun BonusPreviewRow(
    sampleTile: Tile,
    title: String,
    description: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TileView(
            tile = sampleTile,
            tileSize = 48.dp,
            isSelected = false,
            onClick = {}
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = InkDarkBrown
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = InkSoftBrown
            )
        }
    }
}
