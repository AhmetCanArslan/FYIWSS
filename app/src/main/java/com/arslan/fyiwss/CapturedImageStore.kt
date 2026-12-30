package com.arslan.fyiwss

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Saves a PNG in Pictures/Screenshots. Apps with photo access that watch this folder can notice it. */
object CapturedImageStore {

    data class Saved(val name: String, val bytes: Long)

    fun save(context: Context, write: (OutputStream) -> Long): Saved {
        val name = "Screenshot-${SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Screenshots")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException(context.getString(R.string.error_create_file))
        try {
            val bytes = resolver.openOutputStream(uri)?.use(write)
                ?: throw IllegalStateException(context.getString(R.string.error_open_file))
            if (bytes <= 0) throw IllegalStateException(context.getString(R.string.error_empty_capture))
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            return Saved(name, bytes)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }
}
