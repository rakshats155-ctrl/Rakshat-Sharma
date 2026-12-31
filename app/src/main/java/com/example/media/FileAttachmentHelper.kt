package com.example.media

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale

data class PreparedAttachment(
    val fileName: String,
    val mimeType: String,
    val bytes: ByteArray,
    val isImage: Boolean,
) {
    val sizeBytes: Long get() = bytes.size.toLong()
}

object FileAttachmentHelper {
    const val MAX_ATTACHMENT_BYTES = 2_400_000 // ~2.4 MB (fits safely in <= 10 Firestore chunks)
    const val INLINE_BASE64_LIMIT_BYTES = 260_000 // ~350K base64 chars, well under 450K rule cap
    const val CHUNK_RAW_BYTES = 340_000 // ~453K base64 chars per chunk, under 550K rule cap

    suspend fun readUri(context: Context, uri: Uri, forceImage: Boolean = false): Result<PreparedAttachment> =
        withContext(Dispatchers.IO) {
            try {
                val cr = context.contentResolver
                val mime = cr.getType(uri) ?: if (forceImage) "image/jpeg" else "application/octet-stream"
                val fileName = resolveFileName(context, uri)
                    ?: if (forceImage || mime.startsWith("image/")) "photo_${System.currentTimeMillis()}.jpg"
                    else "file_${System.currentTimeMillis()}"

                val rawBytes = cr.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@withContext Result.failure(IllegalStateException("Unable to read selected file."))

                val isImage = forceImage || mime.startsWith("image/")
                val finalBytes = if (isImage && rawBytes.size > 220_000) {
                    compressImage(rawBytes) ?: rawBytes
                } else {
                    rawBytes
                }

                if (finalBytes.isEmpty()) {
                    return@withContext Result.failure(IllegalArgumentException("Selected file is empty."))
                }
                if (finalBytes.size > MAX_ATTACHMENT_BYTES) {
                    return@withContext Result.failure(
                        IllegalArgumentException("File exceeds ${formatFileSize(MAX_ATTACHMENT_BYTES.toLong())} sync limit.")
                    )
                }

                val finalMime = if (isImage && finalBytes !== rawBytes) "image/jpeg" else mime
                val finalName = if (isImage && finalBytes !== rawBytes && !fileName.endsWith(".jpg", ignoreCase = true)) {
                    "${fileName.substringBeforeLast('.')}.jpg"
                } else {
                    fileName
                }

                Result.success(
                    PreparedAttachment(
                        fileName = finalName.take(180),
                        mimeType = finalMime.take(120),
                        bytes = finalBytes,
                        isImage = isImage,
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun resolveFileName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        } catch (_: Exception) {
            null
        }
    }

    private fun compressImage(raw: ByteArray): ByteArray? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
            val maxDim = 1280
            var sample = 1
            while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size, decodeOpts) ?: return null
            var quality = 78
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
            while (out.size() > 600_000 && quality > 42) {
                out.reset()
                quality -= 12
                bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
            }
            bmp.recycle()
            out.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    fun splitIntoBase64Chunks(bytes: ByteArray): List<String> {
        val chunks = mutableListOf<String>()
        var offset = 0
        while (offset < bytes.size) {
            val end = minOf(offset + CHUNK_RAW_BYTES, bytes.size)
            val slice = bytes.copyOfRange(offset, end)
            chunks.add(Base64.encodeToString(slice, Base64.NO_WRAP))
            offset = end
        }
        return chunks
    }

    fun decodeBase64(data: String): ByteArray = Base64.decode(data, Base64.NO_WRAP)

    fun saveToCache(context: Context, subfolder: String, fileName: String, bytes: ByteArray): File {
        val dir = File(context.cacheDir, subfolder).apply { mkdirs() }
        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(100)
        val file = File(dir, safeName)
        file.writeBytes(bytes)
        return file
    }

    fun openFileWithSystem(context: Context, file: File, mimeType: String) {
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "Open attachment").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun shareFileWithSystem(context: Context, file: File, mimeType: String) {
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share file").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format(Locale.US, "%.2f MB", mb)
    }
}
