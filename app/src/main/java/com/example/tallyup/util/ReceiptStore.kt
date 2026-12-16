package com.example.tallyup.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.core.content.FileProvider
import android.media.ExifInterface
import java.io.File
import java.util.UUID

/**
 * Receipt photos stay on the device. A picked or captured image is copied (downscaled, re-encoded
 * as JPEG) into the app's private files/receipts folder; the database stores only the file name.
 */
object ReceiptStore {
    private const val MAX_EDGE = 1600
    private fun dir(c: Context) = File(c.filesDir, "receipts").apply { mkdirs() }

    fun file(c: Context, name: String): File = File(dir(c), File(name).name)

    /** Temp file + content Uri handed to the camera app. Lives in the cache, not in saved data. */
    fun newCaptureTarget(c: Context): Pair<File, Uri> {
        val d = File(c.cacheDir, "capture").apply { mkdirs() }
        val f = File(d, "cap_${UUID.randomUUID()}.jpg")
        return f to FileProvider.getUriForFile(c, "${c.packageName}.fileprovider", f)
    }

    /** Copies [uri] into private storage. Returns the stored file name, or null on any failure. */
    fun copyIn(c: Context, uri: Uri): String? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            null
        } else {
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val raw = c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            if (raw == null) {
                null
            } else {
                val degrees = c.contentResolver.openInputStream(uri)?.use { rotation(it) } ?: 0
                val bmp = if (degrees != 0) {
                    Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
                } else raw
                val name = "rcpt_${UUID.randomUUID()}.jpg"
                val target = file(c, name)
                val ok = target.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                if (!ok) { target.delete(); null } else name
            }
        }
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    private fun rotation(stream: java.io.InputStream): Int = try {
        when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } catch (e: Exception) {
        0
    }

    fun delete(c: Context, name: String?) {
        if (name != null) runCatching { file(c, name).delete() }
    }

    fun deleteCapture(file: File?) {
        if (file != null) runCatching { file.delete() }
    }

    /** Decodes a stored receipt at roughly [maxEdge] px. Null when the file is missing or unreadable. */
    fun load(c: Context, name: String, maxEdge: Int): Bitmap? = try {
        val f = file(c, name)
        if (!f.exists()) null else {
            val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, b)
            var sample = 1
            while (maxOf(b.outWidth, b.outHeight) / (sample * 2) >= maxEdge) sample *= 2
            BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    /** Removes stored receipts no transaction references (e.g. left behind by a deleted transaction). */
    fun cleanOrphans(c: Context, referenced: Set<String>) {
        runCatching { dir(c).listFiles()?.forEach { if (it.name !in referenced) it.delete() } }
    }
}
