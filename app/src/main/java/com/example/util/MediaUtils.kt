package com.example.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.content.FileProvider
import com.example.model.AttachmentBlob
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

data class PickedMediaPayload(
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val base64Data: String?,
    val cloudHosted: Boolean,
    val attachmentType: String
)

data class ProductionPhotoPayload(
    val id: String,
    val fileName: String,
    val mimeType: String,
    val storageJpegBytes: ByteArray,
    val fallbackBase64Data: String?,
    val sizeBytes: Long
)

object MediaUtils {
    private const val MAX_FIRESTORE_BINARY_BYTES = 420_000L
    private const val MAX_STORAGE_IMAGE_BYTES = 1_500_000

    fun prepareAttachment(context: Context, uri: Uri, requestedTypeHint: String? = null): PickedMediaPayload {
        val resolver = context.contentResolver
        val mimeType = resolver.getType(uri) ?: "application/octet-stream"
        val fileName = queryFileName(context, uri) ?: "factory_file_${System.currentTimeMillis()}"

        val detectedType = when {
            requestedTypeHint != null -> requestedTypeHint
            mimeType.startsWith("image/") -> "PHOTO"
            mimeType.startsWith("video/") -> "VIDEO"
            mimeType == "application/pdf" || fileName.endsWith(".pdf", ignoreCase = true) -> "PDF"
            else -> "REPORT"
        }

        if (mimeType.startsWith("image/")) {
            val compressed = compressImageToJpeg(context, uri, maxDim = 1080, targetMaxBytes = 360_000)
            if (compressed != null && compressed.size <= MAX_FIRESTORE_BINARY_BYTES) {
                return PickedMediaPayload(
                    fileName = ensureJpgName(fileName),
                    mimeType = "image/jpeg",
                    sizeBytes = compressed.size.toLong(),
                    base64Data = Base64.encodeToString(compressed, Base64.NO_WRAP),
                    cloudHosted = true,
                    attachmentType = "PHOTO"
                )
            }
        }

        val rawBytes = resolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArrayOutputStream()
            val chunk = ByteArray(16_384)
            var total = 0L
            while (true) {
                val read = input.read(chunk)
                if (read <= 0) break
                total += read
                if (total <= MAX_FIRESTORE_BINARY_BYTES) {
                    buffer.write(chunk, 0, read)
                }
            }
            if (total <= MAX_FIRESTORE_BINARY_BYTES) buffer.toByteArray() to total else null to total
        } ?: (null to 0L)

        val bytes = rawBytes.first
        val totalBytes = rawBytes.second
        return if (bytes != null && bytes.isNotEmpty()) {
            PickedMediaPayload(
                fileName = fileName,
                mimeType = mimeType,
                sizeBytes = totalBytes,
                base64Data = Base64.encodeToString(bytes, Base64.NO_WRAP),
                cloudHosted = true,
                attachmentType = detectedType
            )
        } else {
            PickedMediaPayload(
                fileName = fileName,
                mimeType = mimeType,
                sizeBytes = totalBytes,
                base64Data = null,
                cloudHosted = false,
                attachmentType = detectedType
            )
        }
    }

    fun prepareProductionReportPhoto(context: Context, uri: Uri): ProductionPhotoPayload? {
        val rawName = queryFileName(context, uri) ?: "production_report_${System.currentTimeMillis()}.jpg"
        val cleanName = ensureJpgName(rawName.replace(Regex("[^a-zA-Z0-9._-]"), "_"))
        val hiResJpeg = compressImageToJpeg(context, uri, maxDim = 1600, targetMaxBytes = MAX_STORAGE_IMAGE_BYTES)
            ?: return null
        val compactJpeg = if (hiResJpeg.size <= 350_000) {
            hiResJpeg
        } else {
            compressImageToJpeg(context, uri, maxDim = 1080, targetMaxBytes = 340_000)
        }
        return ProductionPhotoPayload(
            id = "ph_${System.nanoTime()}",
            fileName = cleanName,
            mimeType = "image/jpeg",
            storageJpegBytes = hiResJpeg,
            fallbackBase64Data = compactJpeg?.let { Base64.encodeToString(it, Base64.NO_WRAP) },
            sizeBytes = hiResJpeg.size.toLong()
        )
    }

    fun createCameraCaptureUri(context: Context): Pair<Uri, File> {
        val dir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
        val file = File(dir, "report_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return uri to file
    }

    fun savePhotoToDeviceGallery(
        context: Context,
        imageBytes: ByteArray,
        departmentLabel: String,
        istDate: String,
        fileName: String
    ): Result<String> {
        return try {
            val safeFile = ensureJpgName(fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_"))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "${istDate}_$safeFile")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/SKN_LIVE/${departmentLabel}/$istDate"
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val itemUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return Result.failure(IllegalStateException("Unable to create MediaStore entry."))
                resolver.openOutputStream(itemUri)?.use { out ->
                    out.write(imageBytes)
                    out.flush()
                } ?: return Result.failure(IllegalStateException("Unable to write image bytes."))
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
                Result.success("Saved to Pictures/SKN_LIVE/${departmentLabel}/$istDate")
            } else {
                val outFile = File(context.cacheDir, "${istDate}_$safeFile")
                outFile.writeBytes(imageBytes)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "image/jpeg"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(Intent.createChooser(share, "Save Production Report Photo"))
                Result.success("Opened share/save sheet for $safeFile")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun shareImageBytes(context: Context, imageBytes: ByteArray, fileName: String): Result<Unit> {
        return try {
            val safeFile = ensureJpgName(fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_"))
            val outFile = File(context.cacheDir, safeFile)
            outFile.writeBytes(imageBytes)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Share Production Report"))
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun ensureJpgName(name: String): String {
        return if (name.endsWith(".jpg", true) || name.endsWith(".jpeg", true)) name else "$name.jpg"
    }

    private fun queryFileName(context: Context, uri: Uri): String? {
        return context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }

    private fun compressImageToJpeg(
        context: Context,
        uri: Uri,
        maxDim: Int,
        targetMaxBytes: Int
    ): ByteArray? {
        return try {
            val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
            val largest = max(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while (largest / sampleSize > maxDim) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.size, decodeOpts) ?: return null
            val out = ByteArrayOutputStream()
            var quality = 86
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            while (out.size() > targetMaxBytes && quality > 38) {
                out.reset()
                quality -= 12
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            }
            bitmap.recycle()
            out.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    fun decodeBitmapFromBase64(base64: String): Bitmap? {
        return try {
            val bytes = Base64.decode(base64, Base64.NO_WRAP)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    fun decodeBitmapFromBytes(bytes: ByteArray): Bitmap? {
        return try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    fun openAttachmentBlob(context: Context, blob: AttachmentBlob): Result<Unit> {
        return try {
            val bytes = Base64.decode(blob.base64Data, Base64.NO_WRAP)
            val safeName = blob.fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val file = File(context.cacheDir, safeName)
            file.writeBytes(bytes)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, blob.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Open ${blob.fileName}"))
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun shareTextReport(context: Context, title: String, reportBody: String): Result<Unit> {
        return try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TEXT, reportBody)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Export $title"))
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun formatBytes(bytes: Long): String {
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> "${bytes / 1024} KB"
            else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f))
        }
    }
}
