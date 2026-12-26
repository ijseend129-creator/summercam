package nl.summercam

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import nl.summercam.media.MediaRepo
import nl.summercam.ui.CameraScreen
import nl.summercam.ui.GalleryScreen
import nl.summercam.ui.HomeScreen
import nl.summercam.ui.SecretAppsScreen
import nl.summercam.ui.ShareScreen
import nl.summercam.ui.SummerTheme

sealed interface Screen {
    data object Home : Screen
    data object Camera : Screen
    data object Gallery : Screen
    data object Apps : Screen
    /** items == null betekent: alles delen */
    data class Share(val items: List<MediaRepo.Item>?) : Screen
}

class MainActivity : ComponentActivity() {
    private var screen by mutableStateOf<Screen>(Screen.Home)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SummerTheme {
                // Als launcher is er niets "achter" het startscherm: terug doet daar niets.
                BackHandler { screen = if (screen is Screen.Share) Screen.Gallery else Screen.Home }
                Box(Modifier.fillMaxSize()) {
                    when (val s = screen) {
                        Screen.Home -> HomeScreen { screen = it }
                        Screen.Camera -> CameraScreen(
                            onGallery = { screen = Screen.Gallery },
                            onClose = { screen = Screen.Home }
                        )
                        Screen.Gallery -> GalleryScreen(
                            onShare = { screen = Screen.Share(it) },
                            onClose = { screen = Screen.Home }
                        )
                        Screen.Apps -> SecretAppsScreen { screen = Screen.Home }
                        is Screen.Share -> ShareScreen(s.items) { screen = Screen.Home }
                    }
                }
            }
        }
    }

    /** De home-knop brengt je altijd terug naar het startscherm. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) screen = Screen.Home
    }
}
