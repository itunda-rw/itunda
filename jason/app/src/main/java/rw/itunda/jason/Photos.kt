package rw.itunda.jason

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import java.io.File

/** Enough for Gemma to see, and small enough to keep and to show in the chat. */
private const val SIDE = 768
private const val KEPT = 50

fun photoDir(context: Context) = File(context.filesDir, "photos")

/** A small upright copy of the picture that was picked, or null if it cannot be read. */
fun savePhoto(context: Context, uri: Uri): File? = runCatching {
    val picture = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val scale = minOf(1f, SIDE.toFloat() / maxOf(info.size.width, info.size.height))
            decoder.setTargetSize(maxOf(1, (info.size.width * scale).toInt()), maxOf(1, (info.size.height * scale).toInt()))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options().apply { inSampleSize = maxOf(1, maxOf(bounds.outWidth, bounds.outHeight) / SIDE) }
        context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, options)!! }
    }
    val folder = photoDir(context).apply { mkdirs() }
    folder.listFiles()?.sortedByDescending { it.name }?.drop(KEPT - 1)?.forEach { it.delete() }
    File(folder, "${System.currentTimeMillis()}.jpg").also { file ->
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 88, it) }
    }
}.getOrNull()
