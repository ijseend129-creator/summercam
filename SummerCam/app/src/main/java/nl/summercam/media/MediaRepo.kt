package nl.summercam.media

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Size
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Foto's en video's in DCIM/SummerCam. Android 9 heeft daarvoor opslagtoestemming nodig, nieuwer niet. */
object MediaRepo {
    private const val FOLDER = "DCIM/SummerCam/"
    private val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    @Suppress("DEPRECATION")
    private fun legacyFolder() =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "SummerCam")

    data class Item(val id: Long, val uri: Uri, val name: String, val isVideo: Boolean, val size: Long, val added: Long) {
        val mime get() = if (isVideo) "video/mp4" else "image/jpeg"
    }

    class Pending(val uri: Uri)

    private fun create(context: Context, collection: Uri, mime: String, extension: String): Pending {
        val name = "SC_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date()) + extension
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (modern) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, FOLDER)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            } else {
                val folder = legacyFolder()
                check(folder.isDirectory || folder.mkdirs()) { "Geen toegang tot opslag" }
                @Suppress("DEPRECATION")
                put(MediaStore.MediaColumns.DATA, File(folder, name).absolutePath)
                put(MediaStore.MediaColumns.DATE_ADDED, System.currentTimeMillis() / 1000)
            }
        }
        return Pending(context.contentResolver.insert(collection, values) ?: error("Opslag niet beschikbaar"))
    }

    fun createVideo(context: Context) =
        create(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "video/mp4", ".mp4")

    fun savePhoto(context: Context, bitmap: Bitmap) {
        val pending = create(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/jpeg", ".jpg")
        try {
            context.contentResolver.openOutputStream(pending.uri)!!.use {
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it))
            }
            publish(context, pending.uri)
        } catch (e: Exception) {
            delete(context, pending.uri)
            throw e
        }
    }

    fun publish(context: Context, uri: Uri) {
        val values = ContentValues()
        if (modern) {
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        } else {
            // Android 9 vult de grootte niet zelf in
            context.contentResolver.openFileDescriptor(uri, "r")?.use {
                values.put(MediaStore.MediaColumns.SIZE, it.statSize)
            }
        }
        context.contentResolver.update(uri, values, null, null)
    }

    fun delete(context: Context, uri: Uri): Boolean =
        runCatching { context.contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false)

    fun list(context: Context): List<Item> =
        (query(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false) +
            query(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true))
            .sortedByDescending { it.added }

    private fun query(context: Context, collection: Uri, isVideo: Boolean): List<Item> {
        val columns = arrayOf(
            MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_ADDED
        )
        val result = mutableListOf<Item>()
        @Suppress("DEPRECATION")
        val where = if (modern) "${MediaStore.MediaColumns.RELATIVE_PATH} = ?" else "${MediaStore.MediaColumns.DATA} LIKE ?"
        val argument = if (modern) FOLDER else legacyFolder().absolutePath + "/%"
        context.contentResolver.query(collection, columns, where, arrayOf(argument), null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                result += Item(
                    id, ContentUris.withAppendedId(collection, id), c.getString(1) ?: "bestand",
                    isVideo, c.getLong(2), c.getLong(3)
                )
            }
        }
        return result
    }

    fun thumbnail(context: Context, item: Item, side: Int): Bitmap? = runCatching {
        if (modern) {
            context.contentResolver.loadThumbnail(item.uri, Size(side, side), null)
        } else if (item.isVideo) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, item.uri)
                retriever.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, side, side)
            } finally {
                retriever.release()
            }
        } else {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, item.uri)) { decoder, info, _ ->
                val factor = minOf(1f, side.toFloat() / maxOf(info.size.width, info.size.height))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSize(
                    (info.size.width * factor).toInt().coerceAtLeast(1),
                    (info.size.height * factor).toInt().coerceAtLeast(1)
                )
            }
        }
    }.getOrNull()
}
