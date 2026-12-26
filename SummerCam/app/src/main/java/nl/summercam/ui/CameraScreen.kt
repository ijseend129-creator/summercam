package nl.summercam.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import nl.summercam.camera.CameraEngine

private val MODES = listOf("ZOMER", "STRAND", "VHS", "NORMAAL")

private fun Context.has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

@Composable
fun CameraScreen(onGallery: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val engine = remember { CameraEngine(context.applicationContext) }
    var allowed by remember { mutableStateOf(context.has(Manifest.permission.CAMERA)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed = context.has(Manifest.permission.CAMERA)
    }
    var front by remember { mutableStateOf(false) }
    var flash by remember { mutableStateOf(false) }
    var stamp by remember { mutableStateOf(true) }
    var videoMode by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var mode by remember { mutableIntStateOf(0) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var message by remember { mutableStateOf("") }
    var seconds by remember { mutableIntStateOf(0) }

    DisposableEffect(engine) {
        engine.onMessage = { message = it }
        engine.onRecording = { recording = it }
        val window = (context as? ComponentActivity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            engine.release()
        }
    }
    LaunchedEffect(Unit) {
        if (!allowed) ask.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
    }
    LaunchedEffect(message) {
        if (message.isNotEmpty()) {
            delay(2500)
            message = ""
        }
    }
    LaunchedEffect(recording) {
        seconds = 0
        while (recording) {
            delay(1000)
            seconds++
        }
    }

    Column(
        Modifier.fillMaxSize().background(Color(0xFF241230)).systemBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Pill("Home", color = Pink, onClick = onClose)
            Pill(if (flash) "⚡ aan" else "⚡ uit", color = Sea) { flash = !flash }
            Pill(if (stamp) "'05 aan" else "'05 uit", color = Sea) {
                stamp = !stamp
                engine.setStamp(stamp)
            }
            Pill("↺", color = Sea) {
                if (!recording) {
                    front = !front
                    zoom = 1f
                    engine.setZoom(1f)
                }
            }
        }

        // Zoeker in 3:4, precies wat in de foto komt
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.aspectRatio(3f / 4f).border(4.dp, Color(0xFFC9CCD6))) {
                if (allowed) {
                    key(front) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                SurfaceView(ctx).apply {
                                    holder.addCallback(object : SurfaceHolder.Callback {
                                        override fun surfaceCreated(h: SurfaceHolder) = Unit
                                        override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) {
                                            engine.start(h.surface, width, height, front)
                                        }

                                        override fun surfaceDestroyed(h: SurfaceHolder) = engine.stop()
                                    })
                                }
                            }
                        )
                    }
                } else {
                    Pill("Camera toestaan", Modifier.align(Alignment.Center)) {
                        ask.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                    }
                }
                Text(
                    if (recording) "● REC %02d:%02d".format(seconds / 60, seconds % 60) else if (videoMode) "VGA" else "3.0 MP",
                    Modifier.align(Alignment.TopStart).padding(10.dp),
                    color = if (recording) Color.Red else Color.White,
                    fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold
                )
                Text(
                    message, Modifier.align(Alignment.BottomCenter).padding(10.dp).background(Color(0x88000000)),
                    color = Color.White
                )
            }
        }

        Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MODES.forEachIndexed { i, name ->
                Pill(name, color = if (i == mode) Sun else Color(0xFF6B5A78)) {
                    mode = i
                    engine.mode = i
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Pill("W −", color = Sea) {
                zoom = (zoom - .5f).coerceAtLeast(1f)
                engine.setZoom(zoom)
            }
            Text("zoom ${"%.1f".format(zoom)}x", color = Color.White, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            Pill("T +", color = Sea) {
                zoom = (zoom + .5f).coerceAtMost(4f)
                engine.setZoom(zoom)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Pill("🌴 Foto's", color = Sea, onClick = onGallery)
            Box(
                Modifier.size(76.dp).clip(CircleShape).background(Color(0xFFC9CCD6)).padding(7.dp)
                    .clip(CircleShape).background(if (videoMode) Color(0xFFE5243B) else Sun)
                    .clickable(enabled = allowed) {
                        when {
                            !videoMode -> engine.takePhoto(flash)
                            recording -> engine.stopRecording()
                            else -> engine.startRecording(context.has(Manifest.permission.RECORD_AUDIO))
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (recording) Text("■", color = Color.White, fontSize = 24.sp)
            }
            Pill(if (videoMode) "🎬 Video" else "📷 Foto", color = Pink) {
                if (!recording) videoMode = !videoMode
            }
        }
    }
}
