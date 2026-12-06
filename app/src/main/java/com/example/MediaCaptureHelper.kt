package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

object MediaCaptureHelper {
  private const val MAX_RAW_IMAGE_BYTES = 5L * 1024L * 1024L // 5 MB raw limit
  private const val MAX_DIMENSION_PX = 1080
  private val ALLOWED_MIMES = setOf("image/jpeg", "image/jpg", "image/png", "image/webp")

  fun createTempCameraUri(context: Context): Pair<Uri, File> {
    val dir = File(context.cacheDir, "camera").apply { mkdirs() }
    val file = File(dir, "landmark_${System.currentTimeMillis()}.jpg")
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    return uri to file
  }

  fun processImageUriToDataUrlJson(context: Context, uri: Uri): String {
    return try {
      val mime = context.contentResolver.getType(uri)?.lowercase() ?: "image/jpeg"
      if (mime !in ALLOWED_MIMES) {
        return errorJson("Unsupported image format ($mime). Please choose JPG, PNG, or WebP.")
      }

      val sizeBytes = queryFileSize(context, uri)
      if (sizeBytes > MAX_RAW_IMAGE_BYTES) {
        return errorJson("Image is too large (max 5 MB). Please choose a smaller photo.")
      }

      val rawBytes =
        context.contentResolver.openInputStream(uri)?.use { input ->
          val buffer = ByteArrayOutputStream()
          val chunk = ByteArray(8192)
          var total = 0L
          while (true) {
            val read = input.read(chunk)
            if (read <= 0) break
            total += read
            if (total > MAX_RAW_IMAGE_BYTES) {
              return errorJson("Image exceeds 5 MB maximum file size.")
            }
            buffer.write(chunk, 0, read)
          }
          buffer.toByteArray()
        } ?: return errorJson("Unable to read selected image.")

      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        return errorJson("Selected file is not a valid image.")
      }

      var sampleSize = 1
      val largest = max(bounds.outWidth, bounds.outHeight)
      while (largest / sampleSize > MAX_DIMENSION_PX) {
        sampleSize *= 2
      }

      val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
      val decoded =
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
          ?: return errorJson("Unable to decode selected image.")

      val scaled = scaleBitmapDown(decoded, MAX_DIMENSION_PX)
      val outStream = ByteArrayOutputStream()
      var quality = 82
      scaled.compress(Bitmap.CompressFormat.JPEG, quality, outStream)
      while (outStream.size() > 300_000 && quality > 45) {
        outStream.reset()
        quality -= 10
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, outStream)
      }
      if (scaled !== decoded) scaled.recycle()
      decoded.recycle()

      val compressed = outStream.toByteArray()
      val b64 = Base64.encodeToString(compressed, Base64.NO_WRAP)
      val dataUrl = "data:image/jpeg;base64,$b64"

      JSONObject()
        .apply {
          put("ok", true)
          put("dataUrl", dataUrl)
          put("mimeType", "image/jpeg")
          put("sizeBytes", compressed.size)
        }
        .toString()
    } catch (e: Exception) {
      errorJson(e.localizedMessage ?: "Failed to process image.")
    }
  }

  private fun scaleBitmapDown(bitmap: Bitmap, maxDim: Int): Bitmap {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= maxDim && h <= maxDim) return bitmap
    val ratio = maxDim.toFloat() / max(w, h).toFloat()
    val nw = (w * ratio).toInt().coerceAtLeast(1)
    val nh = (h * ratio).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, nw, nh, true)
  }

  private fun queryFileSize(context: Context, uri: Uri): Long {
    if (uri.scheme == "file") {
      return File(uri.path ?: "").length()
    }
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
          cursor ->
          if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else -1L
          } else {
            -1L
          }
        } ?: -1L
      }
      .getOrDefault(-1L)
  }

  private fun errorJson(msg: String): String =
    JSONObject()
      .apply {
        put("ok", false)
        put("message", msg)
      }
      .toString()
}
