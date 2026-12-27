package com.example.data.pdf

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val MAX_INLINE_PDF_BYTES = 18 * 1024 * 1024 // Stay safely below 20MB Gemini inline limit
const val MAX_TOTAL_INLINE_PDF_BYTES = 18 * 1024 * 1024 // Combined inline cap across all PDFs in one request

data class SelectedPdfPayload(
    val fileName: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val pdfBytes: ByteArray?,
    val isTooLargeForInline: Boolean
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as SelectedPdfPayload
        return fileName == other.fileName &&
            fileSizeBytes == other.fileSizeBytes &&
            pageCount == other.pageCount &&
            isTooLargeForInline == other.isTooLargeForInline
    }

    override fun hashCode(): Int {
        var result = fileName.hashCode()
        result = 31 * result + fileSizeBytes.hashCode()
        result = 31 * result + pageCount
        result = 31 * result + isTooLargeForInline.hashCode()
        return result
    }
}

object PdfHelper {
    suspend fun readPdf(context: Context, uri: Uri): SelectedPdfPayload = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var fileName = "Study_Book.pdf"
        var fileSize = 0L

        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) {
                        cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { fileName = it }
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        fileSize = cursor.getLong(sizeIdx)
                    }
                }
            }

        val pageCount = runCatching {
            resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                PdfRenderer(pfd).use { renderer -> renderer.pageCount }
            } ?: 0
        }.getOrDefault(0)

        val bytes: ByteArray? = if (fileSize in 1..MAX_INLINE_PDF_BYTES) {
            resolver.openInputStream(uri)?.use { it.readBytes() }
        } else if (fileSize == 0L) {
            resolver.openInputStream(uri)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    total += read
                    if (total > MAX_INLINE_PDF_BYTES) {
                        return@use null
                    }
                    out.write(buffer, 0, read)
                }
                fileSize = total.toLong()
                out.toByteArray()
            }
        } else {
            null
        }

        val finalSize = if (fileSize > 0L) fileSize else (bytes?.size?.toLong() ?: 0L)
        val tooLarge = bytes == null || bytes.size > MAX_INLINE_PDF_BYTES

        SelectedPdfPayload(
            fileName = fileName,
            fileSizeBytes = finalSize,
            pageCount = pageCount,
            pdfBytes = if (tooLarge) null else bytes,
            isTooLargeForInline = tooLarge
        )
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "PDF"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return if (mb >= 1.0) String.format("%.1f MB", mb) else String.format("%.0f KB", kb)
    }
}
