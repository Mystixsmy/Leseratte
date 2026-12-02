package de.leseratte.game

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import de.leseratte.game.data.dictionary.DawgDictionaryRepository
import de.leseratte.game.data.persistence.DataStoreGameRepository
import de.leseratte.game.ui.screen.GameScreen
import de.leseratte.game.ui.sound.SoundManager
import de.leseratte.game.ui.theme.LeseRatteTheme
import de.leseratte.game.ui.viewmodel.GameViewModel

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LeseRatteTheme {
                val appContext = applicationContext
                val factory = remember(appContext) {
                    GameViewModel.Factory(
                        dictionaryRepository = DawgDictionaryRepository.fromAssets(appContext),
                        persistenceRepository = DataStoreGameRepository.create(appContext),
                        soundPlayer = SoundManager(appContext)
                    )
                }
                val gameViewModel: GameViewModel = viewModel(factory = factory)
                GameScreen(viewModel = gameViewModel)
            }
        }
    }
}
