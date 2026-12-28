package nl.summercam.share

import android.content.Context
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.util.Base64
import android.webkit.JavascriptInterface
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import nl.summercam.media.MediaRepo
import org.json.JSONArray
import org.json.JSONObject

/**
 * Brug tussen de app en index.html (dat hier als PeerJS-zender draait).
 * Alleen de meegegeven bestanden zijn opvraagbaar.
 */
class HostBridge(
    private val context: Context,
    private val items: List<MediaRepo.Item>,
    private val status: (String) -> Unit,
    private val ready: () -> Unit
) {
    @get:JavascriptInterface val peerId = "summercam-" + randomHex(8)
    @get:JavascriptInterface val key = randomHex(16)
    private val byId = items.associateBy { it.id.toString() }

    private fun randomHex(bytes: Int): String =
        ByteArray(bytes).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    @JavascriptInterface fun onStatus(text: String) = status(text)
    @JavascriptInterface fun onReady() = ready()

    @JavascriptInterface
    fun getItems(): String = JSONArray(items.map {
        JSONObject().put("id", it.id).put("name", it.name).put("mime", it.mime).put("size", it.size)
    }).toString()

    @JavascriptInterface
    fun getThumb(id: String): String {
        val item = byId[id] ?: return ""
        val bitmap = MediaRepo.thumbnail(context, item, 320) ?: return ""
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 70, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    /** JavaScript-getallen komen binnen als Int; groter dan 2 GB sturen we niet. */
    @JavascriptInterface
    fun getSize(id: String): Int {
        val item = byId[id] ?: return -1
        return runCatching {
            open(item).use { it.statSize }.let { if (it > Int.MAX_VALUE) -1 else it.toInt() }
        }.getOrDefault(-1)
    }

    @JavascriptInterface
    fun readChunk(id: String, offset: Int, length: Int): String {
        val item = byId[id] ?: return ""
        return runCatching {
            open(item).use { fd ->
                FileInputStream(fd.fileDescriptor).channel.use { channel ->
                    val buffer = ByteBuffer.allocate(length.coerceIn(1, 65536))
                    var position = offset.toLong()
                    while (buffer.hasRemaining()) {
                        val n = channel.read(buffer, position)
                        if (n < 0) break
                        position += n
                    }
                    Base64.encodeToString(buffer.array(), 0, buffer.position(), Base64.NO_WRAP)
                }
            }
        }.getOrDefault("")
    }

    private fun open(item: MediaRepo.Item): ParcelFileDescriptor =
        context.contentResolver.openFileDescriptor(item.uri, "r") ?: error("Bestand weg")
}
