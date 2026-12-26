package nl.summercam.ui

import android.app.role.RoleManager
import android.content.Context
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import nl.summercam.Screen

@Composable
fun HomeScreen(open: (Screen) -> Unit) {
    val context = LocalContext.current
    val now by produceState(Date()) {
        while (true) {
            value = Date()
            delay(1000)
        }
    }
    // Geheim: 5x snel op de zon tikken opent alle apps.
    var taps by remember { mutableIntStateOf(0) }
    var lastTap by remember { mutableLongStateOf(0L) }

    val roles = remember { context.getSystemService(Context.ROLE_SERVICE) as RoleManager }
    var isDefault by remember { mutableStateOf(roles.isRoleHeld(RoleManager.ROLE_HOME)) }
    val askRole = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = roles.isRoleHeld(RoleManager.ROLE_HOME)
    }

    Box(Modifier.fillMaxSize().background(Sky)) {
        Canvas(Modifier.fillMaxSize()) {
            // golven onderaan
            listOf(Color(0xCC0AA6B8) to .86f, Color(0xDD087F9C) to .91f, Color(0xFFF6D79B) to .96f).forEach { (color, level) ->
                val y = size.height * level
                val step = size.width / 4
                val path = Path().apply {
                    moveTo(0f, y)
                    for (i in 0 until 4) {
                        quadraticTo(step * i + step / 2, y + if (i % 2 == 0) -40f else 40f, step * (i + 1), y)
                    }
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(path, color)
            }
        }
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Canvas(
                Modifier
                    .align(Alignment.End)
                    .size(84.dp)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        val t = SystemClock.elapsedRealtime()
                        taps = if (t - lastTap < 700) taps + 1 else 1
                        lastTap = t
                        if (taps >= 5) {
                            taps = 0
                            open(Screen.Apps)
                        }
                    }
            ) {
                drawCircle(Color(0x66FFF3B0), radius = size.minDimension / 2)
                drawCircle(Color(0xFFFFE14D), radius = size.minDimension / 3, center = Offset(size.width / 2, size.height / 2))
            }
            Text(
                SimpleDateFormat("HH:mm", Locale.getDefault()).format(now),
                color = Color.White, fontSize = 76.sp, fontWeight = FontWeight.Black
            )
            Text(
                SimpleDateFormat("EEEE d MMMM ''05", Locale("nl", "NL")).format(now),
                color = Ink, fontSize = 18.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Tile("📷", "Camera") { open(Screen.Camera) }
                Tile("🌴", "Foto's") { open(Screen.Gallery) }
                Tile("📲", "QR delen") { open(Screen.Share(null)) }
            }
            Spacer(Modifier.height(28.dp))
            if (!isDefault) {
                Pill("Maak mijn startscherm", color = Sea) {
                    askRole.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME))
                }
            }
            Spacer(Modifier.weight(.6f))
        }
    }
}

@Composable
private fun Tile(icon: String, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val shape = RoundedCornerShape(22.dp)
        Box(
            Modifier.size(82.dp).shadow(8.dp, shape).clip(shape).background(Paper)
                .border(3.dp, Color.White, shape).clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) { Text(icon, fontSize = 40.sp) }
        Spacer(Modifier.height(6.dp))
        Text(label, color = Ink, fontWeight = FontWeight.Bold)
    }
}
