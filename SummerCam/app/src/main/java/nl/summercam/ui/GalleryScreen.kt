package nl.summercam.ui

import android.content.Intent
import android.graphics.ImageDecoder
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nl.summercam.media.MediaRepo

private val PolaroidPaper = Color(0xFFFCF9F6)
private val PolaroidDark = Color(0xFF1C1A17)
private val Wood = Brush.verticalGradient(listOf(Color(0xFFB7793F), Color(0xFF8A5426), Color(0xFF6B3D18)))
private val WoodBack = Brush.verticalGradient(listOf(Color(0xFF4A2A12), Color(0xFF5C361A), Color(0xFF3F230F)))

private fun dateOf(item: MediaRepo.Item) =
    SimpleDateFormat("d MMM ''05", Locale("nl", "NL")).format(Date(item.added * 1000))

/** Een houten kast met op elke plank drie polaroids. */
@Composable
fun Cabinet(
    items: List<MediaRepo.Item>,
    selected: Set<Long>,
    onOpen: (MediaRepo.Item) -> Unit,
    onToggle: (MediaRepo.Item) -> Unit
) {
    Column(Modifier.fillMaxSize().background(WoodBack)) {
        Box(Modifier.fillMaxWidth().height(30.dp).background(Wood), Alignment.Center) {
            Text(
                when {
                    selected.isNotEmpty() -> "${selected.size} gekozen · druk ((•)) voor QR"
                    items.isEmpty() -> "Nog leeg. Ga de zomer vastleggen!"
                    else -> "${items.size} herinneringen · lang indrukken = kiezen"
                },
                color = Color(0xFFFFF1D8), fontSize = 13.sp, fontWeight = FontWeight.Bold
            )
        }
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.width(12.dp).fillMaxSize().background(Wood))
            LazyColumn(Modifier.weight(1f)) {
                items(items.chunked(3), key = { it.first().uri.toString() }) { shelf ->
                    Column {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            shelf.forEach { item ->
                                Box(Modifier.weight(1f)) {
                                    Polaroid(item, item.id in selected, selected.isNotEmpty(), onOpen, onToggle)
                                }
                            }
                            repeat(3 - shelf.size) { Spacer(Modifier.weight(1f)) }
                        }
                        // plank
                        Box(Modifier.fillMaxWidth().height(14.dp).shadow(8.dp).background(Wood))
                    }
                }
                // lege planken zodat de kast ook met weinig foto's een kast blijft
                items((0 until (3 - (items.size + 2) / 3).coerceAtLeast(0)).toList(), key = { "leeg$it" }) {
                    Column {
                        Spacer(Modifier.height(150.dp))
                        Box(Modifier.fillMaxWidth().height(14.dp).shadow(8.dp).background(Wood))
                    }
                }
            }
            Box(Modifier.width(12.dp).fillMaxSize().background(Wood))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Polaroid(
    item: MediaRepo.Item,
    isSelected: Boolean,
    selecting: Boolean,
    onOpen: (MediaRepo.Item) -> Unit,
    onToggle: (MediaRepo.Item) -> Unit
) {
    val context = LocalContext.current
    val thumb by produceState<ImageBitmap?>(null, item.uri) {
        value = withContext(Dispatchers.IO) { MediaRepo.thumbnail(context, item, 360)?.asImageBitmap() }
    }
    // Verhoudingen van een echte polaroid (793 x 958, foto 678 x 678)
    Column(
        Modifier.fillMaxWidth().aspectRatio(793f / 958f)
            .rotate(((item.id % 5) - 2) * 1.6f)
            .shadow(6.dp)
            .background(PolaroidPaper)
            .border(if (isSelected) 4.dp else 0.dp, if (isSelected) Pink else Color.Transparent)
            .combinedClickable(
                onClick = { if (selecting) onToggle(item) else onOpen(item) },
                onLongClick = { onToggle(item) }
            )
            .padding(start = 8.dp, end = 8.dp, top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).background(PolaroidDark), Alignment.Center) {
            thumb?.let { Image(it, item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            if (item.isVideo) Text("▶", color = Color.White, fontSize = 28.sp)
        }
        Box(Modifier.weight(1f), Alignment.Center) {
            Text(dateOf(item), color = Color(0xFF34436B), fontSize = 12.sp, fontFamily = FontFamily.Cursive, maxLines = 1)
        }
    }
}

/** Eén grote foto in een breed polaroidlijstje, op het schermpje. */
@Composable
fun PhotoViewer(
    item: MediaRepo.Item,
    confirmDelete: Boolean,
    onCancelDelete: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    Box(Modifier.fillMaxSize().background(WoodBack), Alignment.Center) {
        Column(
            Modifier.shadow(10.dp).background(PolaroidPaper).padding(start = 14.dp, end = 14.dp, top = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.size(360.dp, 270.dp).background(PolaroidDark), Alignment.Center) {
                if (confirmDelete) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Voorgoed wissen?", color = Color.White, fontWeight = FontWeight.Bold)
                        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Pill("Bewaar", color = Sea, onClick = onCancelDelete)
                            Pill("Wis", color = Pink, onClick = onDelete)
                        }
                    }
                } else if (item.isVideo) {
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
            Row(
                Modifier.width(360.dp).height(48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(dateOf(item), color = Color(0xFF34436B), fontSize = 20.sp, fontFamily = FontFamily.Cursive)
                Pill("Deel", color = Sea) {
                    val send = Intent(Intent.ACTION_SEND)
                        .setType(item.mime)
                        .putExtra(Intent.EXTRA_STREAM, item.uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(Intent.createChooser(send, "Delen"))
                }
            }
        }
    }
}
