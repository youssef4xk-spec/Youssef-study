package com.example.data.pdf

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

const val MAX_INLINE_PDF_BYTES = 25 * 1024 * 1024 // Allow PDF attachments up to 25 MB
const val MAX_TOTAL_INLINE_PDF_BYTES = 25 * 1024 * 1024 // Combined cap across all PDFs in one request
const val LARGE_PDF_WARNING_BYTES = 18 * 1024 * 1024 // Soft heads-up threshold for very large inline payloads

private const val PDF_LIBRARY_DIR = "pdfs"
private const val MAX_RENDER_DIMENSION_PX = 1600

data class MergedPdfResult(
    val filePath: String,
    val fileName: String,
    val pageCount: Int,
    val fileSizeBytes: Long
)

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

    fun getPdfLibraryDir(context: Context): File {
        val dir = File(context.filesDir, PDF_LIBRARY_DIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun sanitizePdfFileName(rawName: String): String {
        val base = rawName.trim()
            .removeSuffix(".pdf")
            .removeSuffix(".PDF")
            .replace(Regex("[^a-zA-Z0-9._\\-\\u0600-\\u06FF ]"), "_")
            .trim()
            .replace(Regex("\\s+"), "_")
            .replace(Regex("_+"), "_")
            .trim('_', '.', ' ')
            .take(64)
            .ifBlank { "Merged_Study_Pack" }
        return "$base.pdf"
    }

    suspend fun savePdfBytesToLibrary(
        context: Context,
        bytes: ByteArray,
        preferredName: String
    ): String? = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) return@withContext null
        runCatching {
            val dir = getPdfLibraryDir(context)
            val safeName = sanitizePdfFileName(preferredName)
            var target = File(dir, safeName)
            if (target.exists()) {
                val stem = safeName.removeSuffix(".pdf")
                target = File(dir, "${stem}_${System.currentTimeMillis()}.pdf")
            }
            FileOutputStream(target).use { out ->
                out.write(bytes)
                out.flush()
            }
            target.absolutePath
        }.getOrNull()
    }

    fun deleteLocalPdf(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val file = File(path)
            if (file.exists() && file.parentFile?.name == PDF_LIBRARY_DIR) {
                file.delete()
            }
        }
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

    suspend fun mergePdfFiles(
        context: Context,
        sourceFiles: List<File>,
        outputTitle: String
    ): Result<MergedPdfResult> = withContext(Dispatchers.IO) {
        val validFiles = sourceFiles.filter { it.exists() && it.length() > 0L }
        if (validFiles.size < 2) {
            return@withContext Result.failure(IllegalArgumentException("Select at least 2 valid PDF files to merge."))
        }

        val outDir = getPdfLibraryDir(context)
        val safeName = sanitizePdfFileName(outputTitle)
        val stem = safeName.removeSuffix(".pdf")
        var outFile = File(outDir, safeName)
        if (outFile.exists()) {
            outFile = File(outDir, "${stem}_${System.currentTimeMillis()}.pdf")
        }

        val pdfDocument = PdfDocument()
        var totalPagesWritten = 0
        try {
            validFiles.forEach { file ->
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        for (pageIndex in 0 until renderer.pageCount) {
                            renderer.openPage(pageIndex).use { page ->
                                val srcW = page.width.coerceAtLeast(1)
                                val srcH = page.height.coerceAtLeast(1)
                                val scale = minOf(
                                    MAX_RENDER_DIMENSION_PX.toFloat() / srcW.toFloat(),
                                    MAX_RENDER_DIMENSION_PX.toFloat() / srcH.toFloat(),
                                    2.0f
                                ).coerceAtLeast(0.5f)
                                val bmpW = (srcW * scale).toInt().coerceAtLeast(1)
                                val bmpH = (srcH * scale).toInt().coerceAtLeast(1)

                                val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                                try {
                                    bitmap.eraseColor(Color.WHITE)
                                    page.render(
                                        bitmap,
                                        null,
                                        null,
                                        PdfRenderer.Page.RENDER_MODE_FOR_PRINT
                                    )
                                    val pageInfo = PdfDocument.PageInfo.Builder(
                                        srcW,
                                        srcH,
                                        totalPagesWritten + 1
                                    ).create()
                                    val docPage = pdfDocument.startPage(pageInfo)
                                    val destRect = android.graphics.Rect(0, 0, srcW, srcH)
                                    docPage.canvas.drawBitmap(bitmap, null, destRect, null)
                                    pdfDocument.finishPage(docPage)
                                    totalPagesWritten++
                                } finally {
                                    bitmap.recycle()
                                }
                            }
                        }
                    }
                }
            }

            if (totalPagesWritten == 0) {
                pdfDocument.close()
                outFile.delete()
                return@withContext Result.failure(IllegalStateException("No readable pages were found in the selected PDFs."))
            }

            FileOutputStream(outFile).use { fos ->
                pdfDocument.writeTo(fos)
                fos.flush()
            }
            pdfDocument.close()

            Result.success(
                MergedPdfResult(
                    filePath = outFile.absolutePath,
                    fileName = outFile.name,
                    pageCount = totalPagesWritten,
                    fileSizeBytes = outFile.length()
                )
            )
        } catch (_: OutOfMemoryError) {
            runCatching { pdfDocument.close() }
            runCatching { outFile.delete() }
            Result.failure(IllegalStateException("Not enough memory to merge these PDFs. Try fewer or smaller files."))
        } catch (e: Exception) {
            runCatching { pdfDocument.close() }
            runCatching { outFile.delete() }
            Result.failure(e)
        }
    }

    suspend fun mergePdfUris(
        context: Context,
        uris: List<Uri>,
        outputTitle: String
    ): Result<MergedPdfResult> = withContext(Dispatchers.IO) {
        if (uris.size < 2) {
            return@withContext Result.failure(IllegalArgumentException("Select at least 2 PDF files to merge."))
        }
        val tempFiles = mutableListOf<File>()
        try {
            val resolver = context.contentResolver
            uris.forEachIndexed { idx, uri ->
                val temp = File(context.cacheDir, "merge_tmp_${System.currentTimeMillis()}_$idx.pdf")
                val copied = resolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(temp).use { output ->
                        input.copyTo(output)
                    }
                    true
                } ?: false
                if (!copied || temp.length() <= 0L) {
                    temp.delete()
                    return@withContext Result.failure(IllegalStateException("Could not read one of the selected PDF files."))
                }
                tempFiles.add(temp)
            }
            mergePdfFiles(context, tempFiles, outputTitle)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            tempFiles.forEach { runCatching { it.delete() } }
        }
    }

    suspend fun copyPdfToUri(
        context: Context,
        filePath: String,
        destinationUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val source = File(filePath)
            require(source.exists()) { "PDF file was not found on this device." }
            context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                source.inputStream().use { input ->
                    input.copyTo(out)
                }
            } ?: throw IllegalStateException("Could not open destination file.")
            Unit
        }
    }

    fun openPdfWithExternalViewer(context: Context, filePath: String): Boolean {
        return runCatching {
            val file = File(filePath)
            if (!file.exists()) return false
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Open PDF"))
            true
        }.getOrDefault(false)
    }

    fun sharePdfFile(context: Context, filePath: String, title: String): Boolean {
        return runCatching {
            val file = File(filePath)
            if (!file.exists()) return false
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share PDF").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "PDF"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return if (mb >= 1.0) String.format("%.1f MB", mb) else String.format("%.0f KB", kb)
    }
}
