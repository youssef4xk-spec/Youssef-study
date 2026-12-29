package com.example.data.pdf

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val MAX_INLINE_PDF_BYTES = 25 * 1024 * 1024 // Allow PDF attachments up to 25 MB
const val MAX_TOTAL_INLINE_PDF_BYTES = 25 * 1024 * 1024 // Combined cap across all PDFs in one request
const val LARGE_PDF_WARNING_BYTES = 18 * 1024 * 1024 // Soft heads-up threshold for very large inline payloads

data class SelectedPdfPayload(
    val fileName: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val pdfBytes: ByteArray?,
    val isTooLargeForInline: Boolean,
    val validationError: String? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as SelectedPdfPayload
        return fileName == other.fileName &&
            fileSizeBytes == other.fileSizeBytes &&
            pageCount == other.pageCount &&
            isTooLargeForInline == other.isTooLargeForInline &&
            validationError == other.validationError
    }

    override fun hashCode(): Int {
        var result = fileName.hashCode()
        result = 31 * result + fileSizeBytes.hashCode()
        result = 31 * result + pageCount
        result = 31 * result + isTooLargeForInline.hashCode()
        result = 31 * result + (validationError?.hashCode() ?: 0)
        return result
    }
}

object PdfHelper {
    private val PDF_MAGIC = byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D) // "%PDF-"

    internal fun hasPdfHeader(bytes: ByteArray): Boolean {
        if (bytes.size < PDF_MAGIC.size) return false
        val searchLimit = minOf(bytes.size - PDF_MAGIC.size, 1024)
        for (start in 0..searchLimit) {
            var match = true
            for (i in PDF_MAGIC.indices) {
                if (bytes[start + i] != PDF_MAGIC[i]) {
                    match = false
                    break
                }
            }
            if (match) return true
        }
        return false
    }

    suspend fun readPdf(context: Context, uri: Uri): SelectedPdfPayload = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var fileName = "Study_Book.pdf"
        var reportedSize = 0L

        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) {
                        cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { fileName = it }
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        reportedSize = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    }
                }
            }

        val pageCount = runCatching {
            resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                PdfRenderer(pfd).use { renderer -> renderer.pageCount }
            } ?: 0
        }.getOrDefault(0)

        var exceededLimit = reportedSize > MAX_INLINE_PDF_BYTES
        var outOfMemory = false
        var actualReadSize = 0L
        val bytes: ByteArray? = if (exceededLimit) {
            null
        } else {
            try {
                resolver.openInputStream(uri)?.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        total += read
                        if (total > MAX_INLINE_PDF_BYTES) {
                            exceededLimit = true
                            actualReadSize = total.toLong()
                            return@use null
                        }
                        out.write(buffer, 0, read)
                    }
                    actualReadSize = total.toLong()
                    out.toByteArray()
                }
            } catch (_: OutOfMemoryError) {
                outOfMemory = true
                null
            }
        }

        val finalSize = maxOf(reportedSize, actualReadSize)
        val validationError: String? = when {
            outOfMemory -> "\"$fileName\" ran out of memory while loading. Please close other apps or use a compressed PDF."
            exceededLimit -> "\"$fileName\" exceeds 25 MB (${formatFileSize(finalSize)}). Please remove it or use a compressed PDF."
            bytes == null || bytes.isEmpty() -> "\"$fileName\" could not be read or is empty. Please pick another PDF."
            !hasPdfHeader(bytes) -> "\"$fileName\" doesn't appear to be a valid PDF file."
            else -> null
        }

        SelectedPdfPayload(
            fileName = fileName,
            fileSizeBytes = finalSize,
            pageCount = pageCount,
            pdfBytes = if (validationError == null) bytes else null,
            isTooLargeForInline = exceededLimit,
            validationError = validationError
        )
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "PDF"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return if (mb >= 1.0) String.format("%.1f MB", mb) else String.format("%.0f KB", kb)
    }
}
