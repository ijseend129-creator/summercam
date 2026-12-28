package nl.summercam.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import nl.summercam.camera.CameraEngine
import nl.summercam.media.MediaRepo

/** Wat er op het schermpje van de camera staat. */
sealed interface CamView {
    data object Live : CamView
    data object Gallery : CamView
    data class Photo(val id: Long) : CamView
    /** items == null betekent: alles delen */
    data class Share(val items: List<MediaRepo.Item>?) : CamView
    data object Menu : CamView
    data object Apps : CamView
}

val MODES = listOf("ZOMER", "STRAND", "VHS", "NORMAAL")

private const val BODY_W = 800
private const val BODY_H = 400

private fun Context.has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

/** Android 9 heeft ook opslagtoestemming nodig. */
private val needed =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
        listOf(Manifest.permission.CAMERA, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    } else {
        listOf(Manifest.permission.CAMERA)
    }

@Composable
fun CameraBody(view: CamView, show: (CamView) -> Unit) {
    val context = LocalContext.current
    val engine = remember { CameraEngine(context.applicationContext) }

    var allowed by remember { mutableStateOf(needed.all { context.has(it) }) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed = needed.all { context.has(it) }
    }
    val askCamera = { ask.launch((needed + Manifest.permission.RECORD_AUDIO).toTypedArray()) }

    var front by remember { mutableStateOf(false) }
    var flash by remember { mutableStateOf(false) }
    var stamp by remember { mutableStateOf(true) }
    var videoMode by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var mode by remember { mutableIntStateOf(0) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var message by remember { mutableStateOf("") }
    var seconds by remember { mutableIntStateOf(0) }

    // Galerij
    var reload by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf<List<MediaRepo.Item>>(emptyList()) }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    var confirmDelete by remember { mutableStateOf(false) }

    // Geheim: 5x snel op "3.2 MEGA PIXELS" tikken opent de andere apps.
    var taps by remember { mutableIntStateOf(0) }
    var lastTap by remember { mutableLongStateOf(0L) }

    DisposableEffect(engine) {
        engine.onMessage = { message = it }
        engine.onRecording = { recording = it }
        onDispose { engine.release() }
    }
    // Scherm alleen aanhouden tijdens opnemen; anders loopt de accu leeg op je startscherm.
    DisposableEffect(recording) {
        val window = (context as? ComponentActivity)?.window
        if (recording) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    LaunchedEffect(Unit) { if (!allowed) askCamera() }
    LaunchedEffect(view, reload) {
        confirmDelete = false
        if (view == CamView.Gallery || view is CamView.Photo) {
            items = withContext(Dispatchers.IO) { MediaRepo.list(context) }
        }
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

    BackHandler {
        when {
            confirmDelete -> confirmDelete = false
            view is CamView.Photo -> show(CamView.Gallery)
            view == CamView.Gallery && selected.isNotEmpty() -> selected = emptySet()
            else -> show(CamView.Live)   // als launcher is er niets "achter" de camera
        }
    }

    val live = view == CamView.Live
    val photo = (view as? CamView.Photo)?.let { v -> items.firstOrNull { it.id == v.id } }

    fun record() {
        if (!allowed) askCamera()
        else if (recording) engine.stopRecording()
        else engine.startRecording(context.has(Manifest.permission.RECORD_AUDIO))
    }

    fun shutter() {
        when {
            !live -> show(CamView.Live)          // half indrukken = terug naar de zoeker
            !allowed -> askCamera()
            videoMode -> record()
            else -> engine.takePhoto(flash)
        }
    }

    fun nextFilter() {
        mode = (mode + 1) % MODES.size
        engine.mode = mode
        message = MODES[mode]
    }

    fun step(delta: Int) {
        val i = items.indexOfFirst { it.id == photo?.id }
        if (i >= 0) show(CamView.Photo(items[(i + delta + items.size) % items.size].id))
    }

    fun switchCamera() {
        if (recording) return
        front = !front
        zoom = 1f
        engine.setZoom(1f)
    }

    fun toggleStamp() {
        stamp = !stamp
        engine.setStamp(stamp)
        message = if (stamp) "DATUM AAN" else "DATUM UIT"
    }

    fun share() {
        when {
            view is CamView.Share -> show(CamView.Live)
            photo != null -> show(CamView.Share(listOf(photo)))
            view == CamView.Gallery && selected.isNotEmpty() ->
                show(CamView.Share(items.filter { it.id in selected }))
            else -> show(CamView.Share(null))
        }
    }

    // De behuizing is het hele scherm; alleen de knoppen wijken uit voor een inkeping.
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF5B5E66), Color(0xFF34363D), Color(0xFF232429))))
            .displayCutoutPadding()
    ) {
        // Ontworpen op minimaal 800x400; extra breedte of hoogte wordt over de behuizing verdeeld.
        val density = LocalDensity.current
        val scale = minOf(constraints.maxWidth / BODY_W.toFloat(), constraints.maxHeight / BODY_H.toFloat())
        CompositionLocalProvider(LocalDensity provides Density(scale.coerceAtLeast(.1f), 1f)) {
            val bodyW = (constraints.maxWidth / scale.coerceAtLeast(.1f)).toInt()
            val bodyH = (constraints.maxHeight / scale.coerceAtLeast(.1f)).toInt()
            val extraW = (bodyW - BODY_W).coerceAtLeast(0)
            val top = ((bodyH - BODY_H) / 2).coerceAtLeast(0)
            Box(Modifier.fillMaxSize()) {
                BodyDetails(extraW, top)

                // Linkerdeel: merk en schermpje
                Box(Modifier.offset((extraW / 2).dp, top.dp).size(BODY_W.dp, BODY_H.dp)) {
                // Merk en geheime knop
                Print("SummerCam", Modifier.offset(58.dp, 9.dp), size = 14)
                Text(
                    "3.2 MEGA PIXELS",
                    Modifier.offset(360.dp, 9.dp).clickable(
                        interactionSource = remember { MutableInteractionSource() }, indication = null
                    ) {
                        val now = SystemClock.elapsedRealtime()
                        taps = if (now - lastTap < 700) taps + 1 else 1
                        lastTap = now
                        if (taps >= 5) {
                            taps = 0
                            show(CamView.Apps)
                        }
                    },
                    color = Color(0xFFB9BCC4), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp
                )

                // Zilveren rand met het schermpje
                Box(
                    Modifier.at(44, 30, 488, 364)
                        .background(Brush.linearGradient(Chrome), RoundedCornerShape(8.dp))
                        .padding(5.dp).background(Color(0xFF08080A), RoundedCornerShape(3.dp))
                )
                Box(Modifier.at(56, 38, 464, 348).background(Color.Black).clipToBounds()) {
                    when (view) {
                        CamView.Live -> {
                            if (allowed) {
                                key(front) {
                                    AndroidView(
                                        modifier = Modifier.fillMaxSize(),
                                        factory = { ctx ->
                                            SurfaceView(ctx).apply {
                                                val surfaceView = this
                                                holder.addCallback(object : SurfaceHolder.Callback {
                                                    override fun surfaceCreated(h: SurfaceHolder) = Unit
                                                    override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, height: Int) {
                                                        engine.start(h.surface, w, height, front, surfaceView.display?.rotation ?: 1)
                                                    }

                                                    override fun surfaceDestroyed(h: SurfaceHolder) = engine.stop()
                                                })
                                            }
                                        }
                                    )
                                }
                            } else {
                                Pill("Camera toestaan", Modifier.align(Alignment.Center)) { askCamera() }
                            }
                            Osd(
                                recording = recording, seconds = seconds, videoMode = videoMode, flash = flash,
                                filter = MODES[mode], zoom = zoom, message = message
                            )
                        }
                        CamView.Gallery -> Cabinet(
                            items = items,
                            selected = selected,
                            onOpen = { show(CamView.Photo(it.id)) },
                            onToggle = { selected = if (it.id in selected) selected - it.id else selected + it.id }
                        )
                        is CamView.Photo -> if (photo != null) {
                            PhotoViewer(
                                item = photo,
                                confirmDelete = confirmDelete,
                                onCancelDelete = { confirmDelete = false },
                                onDelete = {
                                    MediaRepo.delete(context, photo.uri)
                                    selected = selected - photo.id
                                    confirmDelete = false
                                    show(CamView.Gallery)
                                    reload++
                                }
                            )
                        }
                        is CamView.Share -> ShareView(view.items)
                        CamView.Menu -> CameraMenu(
                            filter = MODES[mode],
                            stamp = stamp,
                            onFilter = { nextFilter() },
                            onStamp = { toggleStamp() },
                            onClose = { show(CamView.Live) }
                        )
                        CamView.Apps -> SecretApps { show(CamView.Live) }
                    }
                }

                }

                // Rechterdeel: de knoppen, tegen de rechterrand
                Box(Modifier.offset(extraW.dp, top.dp).size(BODY_W.dp, BODY_H.dp)) {

                // Ontspanknop bovenop
                HwButton("Ontspanknop", Modifier.at(652, 6, 92, 32), Chrome, RoundedCornerShape(16.dp), onClick = { shutter() })

                // Schakelaar foto / video
                Box(Modifier.at(556, 48, 78, 66).background(Color(0xFF17181B), RoundedCornerShape(10.dp))) {
                    Print("🎥", Modifier.offset(8.dp, 8.dp), size = 14)
                    Print("📷", Modifier.offset(8.dp, 38.dp), size = 14)
                    HwButton(
                        "Schakel foto of video",
                        Modifier.at(36, if (videoMode) 4 else 34, 36, 28),
                        Chrome, RoundedCornerShape(5.dp),
                        onClick = { if (!recording) videoMode = !videoMode }
                    )
                }

                // Zoom
                Print("W", Modifier.offset(664.dp, 120.dp))
                Print("T", Modifier.offset(742.dp, 120.dp))
                HwButton("Uitzoomen", Modifier.at(646, 134, 58, 28), shape = RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp), onClick = {
                    zoom = (zoom - .5f).coerceAtLeast(1f)
                    engine.setZoom(zoom)
                }) { Print("▦", size = 13) }
                HwButton("Inzoomen", Modifier.at(706, 134, 58, 28), shape = RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp), onClick = {
                    zoom = (zoom + .5f).coerceAtMost(4f)
                    engine.setZoom(zoom)
                }) { Print("🔍", size = 12) }

                // Afspelen en opnemen
                HwButton("Galerij", Modifier.at(572, 170, 46, 46), onClick = {
                    show(if (view == CamView.Gallery || view is CamView.Photo) CamView.Live else CamView.Gallery)
                }) { Print("▶", size = 18, color = Color(0xFF6FB7FF)) }
                Print("🎥", Modifier.offset(736.dp, 186.dp), size = 13)
                HwButton("Video opnemen", Modifier.at(680, 170, 46, 46), Chrome, onClick = {
                    if (live) record() else show(CamView.Live)
                }) {
                    Box(Modifier.size(if (recording) 16.dp else 30.dp)
                        .background(Brush.verticalGradient(RedButton), if (recording) RoundedCornerShape(3.dp) else CircleShape))
                }

                // Rondje met vier richtingen
                Box(Modifier.at(604, 220, 136, 136).shadow(6.dp, CircleShape)
                    .background(Brush.verticalGradient(Chrome), CircleShape).padding(4.dp)
                    .background(Brush.verticalGradient(Plastic), CircleShape))
                HwDirection("Filter", 647, 222, "✿") { if (live) nextFilter() }
                HwDirection("Flits of volgende", 690, 265, if (photo != null) "›" else "⚡") {
                    if (photo != null) step(1) else if (live) {
                        flash = !flash
                        message = if (flash) "FLITS AAN" else "FLITS UIT"
                    }
                }
                HwDirection("Camera wisselen of vorige", 604, 265, if (photo != null) "‹" else "↺") {
                    if (photo != null) step(-1) else if (live) switchCamera()
                }
                HwDirection("Datum of wissen", 647, 308, if (photo != null) "🗑" else "'05") {
                    if (photo != null) confirmDelete = true else if (live) toggleStamp()
                }
                HwButton("Set", Modifier.at(648, 264, 48, 48), Chrome, onClick = {
                    when {
                        live -> nextFilter()
                        view is CamView.Photo -> show(CamView.Gallery)
                        else -> show(CamView.Live)
                    }
                }) { Print("SET", size = 9, color = Color(0xFF222328)) }

                // Delen (QR) en menu
                HwButton("QR delen", Modifier.at(556, 342, 46, 46), onClick = { share() }) { Print("((•))", size = 11) }
                HwButton("Menu", Modifier.at(728, 346, 58, 34), shape = RoundedCornerShape(17.dp), onClick = {
                    show(if (view == CamView.Menu) CamView.Live else CamView.Menu)
                }) { Print("MENU", size = 11) }
                }
            }
        }
    }
}

@Composable
private fun HwDirection(name: String, x: Int, y: Int, label: String, onClick: () -> Unit) {
    Box(
        Modifier.at(x, y, 50, 46).clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null,
            onClickLabel = name, onClick = onClick
        ),
        contentAlignment = Alignment.Center
    ) { Print(label, size = 14) }
}

/** Speakergaatjes, schroefjes, oogje voor het polsbandje. */
@Composable
private fun BodyDetails(extraW: Int, top: Int) {
    Canvas(Modifier.fillMaxSize()) {
        val u = density
        fun at(x: Float, y: Float) = Offset(x * u, y * u)
        val width = size.width / u
        val height = size.height / u
        // geborsteld metaal
        for (y in 2 until height.toInt() step 3) {
            drawLine(Color(if (y % 2 == 0) 0x0AFFFFFF else 0x14000000), at(0f, y.toFloat()), at(width, y.toFloat()), u)
        }
        for (row in 0 until 5) for (col in 0 until 9) {
            val x = 660f + extraW + col * 11 + (row % 2) * 5
            val y = 56f + top + row * 11
            drawCircle(Color(0xFF0E0F11), 3f * u, at(x, y))
            drawCircle(Color(0x33FFFFFF), 1f * u, at(x + 1, y + 2))
        }
        listOf(at(20f, 20f), at(20f, height - 20), at(width - 14, 16f), at(width - 14, height - 16)).forEach {
            drawCircle(Color(0xFF8D919B), 4f * u, it)
            drawLine(Color(0xFF2A2B30), it + Offset(-3f * u, -1f * u), it + Offset(3f * u, 1f * u), 1.5f * u)
        }
        for (i in 0 until 9) {
            drawLine(Color(0xFF15161A), at(12f, 150f + top + i * 12), at(32f, 150f + top + i * 12), 5f * u)
        }
    }
}

/** Tekst over de zoeker, zoals op een echte digicam. */
@Composable
private fun Osd(
    recording: Boolean, seconds: Int, videoMode: Boolean, flash: Boolean,
    filter: String, zoom: Float, message: String
) {
    @Composable
    fun label(text: String, modifier: Modifier, color: Color = Color.White, size: Int = 13) {
        Text(
            text, modifier.padding(8.dp).background(Color(0x55000000)), color = color, fontSize = size.sp,
            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold
        )
    }
    Box(Modifier.fillMaxSize()) {
        label(
            if (recording) "● REC %02d:%02d".format(seconds / 60, seconds % 60)
            else if (videoMode) "🎥 VGA" else "📷 3M",
            Modifier.align(Alignment.TopStart), if (recording) Color.Red else Color.White
        )
        label(if (flash) "⚡ AAN" else "⚡ UIT", Modifier.align(Alignment.TopEnd))
        label(filter, Modifier.align(Alignment.BottomStart))
        if (zoom > 1f) label("x%.1f".format(zoom), Modifier.align(Alignment.CenterEnd))
        if (message.isNotEmpty()) label(message, Modifier.align(Alignment.Center), size = 16)
    }
}
