package nl.summercam.ui

import android.content.Intent
import android.graphics.ImageDecoder
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nl.summercam.media.MediaRepo

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalleryScreen(onShare: (List<MediaRepo.Item>?) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var reload by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf<List<MediaRepo.Item>>(emptyList()) }
    var open by remember { mutableStateOf<MediaRepo.Item?>(null) }
    var selected by remember { mutableStateOf(setOf<Long>()) }

    LaunchedEffect(reload) {
        items = withContext(Dispatchers.IO) { MediaRepo.list(context) }
    }

    open?.let { item ->
        Viewer(
            item,
            onBack = { open = null },
            onShare = { onShare(listOf(item)) },
            onDelete = {
                MediaRepo.delete(context, item.uri)
                open = null
                reload++
            }
        )
        return
    }

    BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }

    Column(Modifier.fillMaxSize().background(Paper).systemBarsPadding()) {
        TopBar("🌴 Vakantiefoto's", onClose)
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (items.isNotEmpty()) {
                Pill(if (selected.isEmpty()) "QR: alles delen" else "QR: ${selected.size} delen", color = Sea) {
                    onShare(if (selected.isEmpty()) null else items.filter { it.id in selected })
                }
                Text("  Lang indrukken = kiezen", color = Ink, fontSize = 12.sp)
            } else {
                Text("Nog leeg. Ga de zomer vastleggen!", color = Ink)
            }
        }
        LazyVerticalGrid(GridCells.Adaptive(110.dp), Modifier.fillMaxSize().padding(8.dp)) {
            items(items, key = { it.uri.toString() }) { item ->
                val thumb by produceState<ImageBitmap?>(null, item.uri) {
                    value = withContext(Dispatchers.IO) { MediaRepo.thumbnail(context, item, 360)?.asImageBitmap() }
                }
                fun toggle() {
                    selected = if (item.id in selected) selected - item.id else selected + item.id
                }
                // polaroid
                Box(
                    Modifier.padding(5.dp).background(Color.White)
                        .border(if (item.id in selected) 4.dp else 1.dp, if (item.id in selected) Pink else Color.LightGray)
                        .combinedClickable(
                            onClick = { if (selected.isEmpty()) open = item else toggle() },
                            onLongClick = { toggle() }
                        )
                        .padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 18.dp)
                ) {
                    Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).background(Color.LightGray), Alignment.Center) {
                        thumb?.let { Image(it, item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        if (item.isVideo) Text("▶", color = Color.White, fontSize = 32.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun Viewer(item: MediaRepo.Item, onBack: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    BackHandler(onBack = onBack)

    Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            if (item.isVideo) {
                key(item.uri) {
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                val controls = MediaController(ctx)
                                controls.setAnchorView(this)
                                setMediaController(controls)
                                setVideoURI(item.uri)
                                setOnPreparedListener { start() }
                            }
                        },
                        onRelease = { it.stopPlayback() }
                    )
                }
            } else {
                val image by produceState<ImageBitmap?>(null, item.uri) {
                    value = withContext(Dispatchers.IO) {
                        runCatching {
                            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, item.uri))
                                .asImageBitmap()
                        }.getOrNull()
                    }
                }
                image?.let { Image(it, item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Pill("Terug", color = Sea, onClick = onBack)
            Pill("QR", onClick = onShare)
            Pill("Deel", color = Sea) {
                val send = Intent(Intent.ACTION_SEND)
                    .setType(item.mime)
                    .putExtra(Intent.EXTRA_STREAM, item.uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(Intent.createChooser(send, "Delen"))
            }
            Pill("Wis", color = Pink) { confirm = true }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Weg ermee?") },
            text = { Text("${item.name} wordt voorgoed verwijderd.") },
            confirmButton = { TextButton(onClick = onDelete) { Text("Verwijder") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Bewaar") } }
        )
    }
}
