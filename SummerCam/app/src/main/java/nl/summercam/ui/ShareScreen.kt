package nl.summercam.ui

import android.annotation.SuppressLint
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nl.summercam.BuildConfig
import nl.summercam.media.MediaRepo
import nl.summercam.share.HostBridge

private fun qrBitmap(text: String, side: Int = 720): Bitmap {
    val bits = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, side, side)
    val pixels = IntArray(side * side) { if (bits[it % side, it / side]) 0xFF3A1C4A.toInt() else 0xFFFFFFFF.toInt() }
    return Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888)
}

/** QR delen, op het schermpje van de camera. */
@Composable
fun ShareView(chosen: List<MediaRepo.Item>?) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("summercam", Context.MODE_PRIVATE) }
    var siteUrl by remember { mutableStateOf(prefs.getString("siteUrl", null) ?: BuildConfig.SITE_URL) }
    var draft by remember { mutableStateOf(siteUrl) }
    var editing by remember { mutableStateOf(siteUrl.isBlank()) }

    DisposableEffect(Unit) {
        val window = (context as? ComponentActivity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    val items by produceState<List<MediaRepo.Item>?>(chosen, chosen) {
        value = chosen ?: withContext(Dispatchers.IO) { MediaRepo.list(context) }
    }

    Box(Modifier.fillMaxSize().background(Paper)) {
        val list = items
        if (editing) {
            Column(Modifier.padding(16.dp)) {
                Text("Op welk adres staat index.html? (https)", color = Ink)
                OutlinedTextField(draft, { draft = it }, Modifier.fillMaxWidth(), singleLine = true)
                Spacer(Modifier.height(8.dp))
                Pill("Opslaan") {
                    val url = draft.trim().substringBefore('#')
                    if (url.startsWith("https://")) {
                        prefs.edit().putString("siteUrl", url).apply()
                        siteUrl = url
                        editing = false
                    }
                }
            }
        } else if (list != null) {
            if (list.isEmpty()) {
                Text("Maak eerst een foto!", Modifier.align(Alignment.Center), color = Ink)
            } else {
                Sender(list, siteUrl) { editing = true }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Sender(items: List<MediaRepo.Item>, siteUrl: String, onEdit: () -> Unit) {
    val context = LocalContext.current
    var status by remember { mutableStateOf("Verbinding maken…") }
    var ready by remember { mutableStateOf(false) }
    val bridge = remember(items) {
        val main = Handler(Looper.getMainLooper())
        HostBridge(context.applicationContext, items, { main.post { status = it } }, { main.post { ready = true } })
    }
    val link = "$siteUrl#id=${bridge.peerId}&k=${bridge.key}"
    val qr = remember(link) { qrBitmap(link).asImageBitmap() }

    Row(Modifier.fillMaxSize().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(230.dp), Alignment.Center) {
            if (ready) Image(qr, "QR-code", Modifier.fillMaxSize()) else Text("…", color = Ink)
        }
        Column(Modifier.padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("${items.size} bestand(en)", color = Ink, fontWeight = FontWeight.Black)
            Text("Scan met het andere apparaat en houd dit scherm open.", color = Ink, fontSize = 13.sp)
            Text(status, color = Pink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            if (ready) {
                Pill("Kopieer link", color = Sea) {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("SummerCam", link))
                }
            }
            Pill("Site-adres", color = Sea, onClick = onEdit)
        }
    }

    // Onzichtbare WebView: draait dezelfde index.html als PeerJS-zender.
    // De pagina komt uit de app zelf; er wordt nooit een externe pagina met deze brug geladen.
    AndroidView(
        modifier = Modifier.size(1.dp),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                addJavascriptInterface(bridge, "Android")
                val html = ctx.assets.open("index.html").bufferedReader().use { it.readText() }
                loadDataWithBaseURL("https://localhost/", html, "text/html", "utf-8", null)
            }
        },
        onRelease = { it.destroy() }
    )
}
