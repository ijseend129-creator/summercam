package nl.summercam.ui

import android.annotation.SuppressLint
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextAlign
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

@Composable
fun ShareScreen(chosen: List<MediaRepo.Item>?, onClose: () -> Unit) {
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

    val items by produceState<List<MediaRepo.Item>?>(chosen) {
        if (value == null) value = withContext(Dispatchers.IO) { MediaRepo.list(context) }
    }

    Column(
        Modifier.fillMaxSize().background(Paper).systemBarsPadding().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TopBar("📲 QR delen", onClose)
        val list = items
        if (editing) {
            Text("Op welk adres staat index.html? (https)", Modifier.padding(16.dp), color = Ink)
            OutlinedTextField(draft, { draft = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true)
            Spacer(Modifier.height(12.dp))
            Pill("Opslaan") {
                val url = draft.trim().substringBefore('#')
                if (url.startsWith("https://")) {
                    prefs.edit().putString("siteUrl", url).apply()
                    siteUrl = url
                    editing = false
                }
            }
        } else if (list != null) {
            if (list.isEmpty()) {
                Text("Maak eerst een foto!", Modifier.padding(24.dp), color = Ink)
            } else {
                Sender(list, siteUrl)
                Spacer(Modifier.height(16.dp))
                Pill("Site-adres wijzigen", color = Sea) { editing = true }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Sender(items: List<MediaRepo.Item>, siteUrl: String) {
    val context = LocalContext.current
    var status by remember { mutableStateOf("Verbinding maken…") }
    var ready by remember { mutableStateOf(false) }
    val bridge = remember(items) {
        val main = Handler(Looper.getMainLooper())
        HostBridge(context.applicationContext, items, { main.post { status = it } }, { main.post { ready = true } })
    }
    val link = "$siteUrl#id=${bridge.peerId}&k=${bridge.key}"
    val qr = remember(link) { qrBitmap(link).asImageBitmap() }

    Text("${items.size} bestand(en) klaar om te delen", color = Ink, fontWeight = FontWeight.Bold)
    if (ready) {
        Image(qr, "QR-code", Modifier.padding(16.dp).size(280.dp))
        Text(
            "Scan met de camera van het andere apparaat en houd dit scherm open.",
            Modifier.padding(horizontal = 24.dp), color = Ink, textAlign = TextAlign.Center
        )
    }
    Text(status, Modifier.padding(12.dp), color = Pink, fontWeight = FontWeight.Bold)
    if (ready) {
        Pill("Kopieer link", color = Sea) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("SummerCam", link))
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
