package com.aicoba.asistenteks.files

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.provider.OpenableColumns
import com.aicoba.asistenteks.data.TextDocument
import org.apache.poi.xwpf.usermodel.XWPFDocument
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayOutputStream
import java.io.InputStream

object DocumentFileCodec {
    fun read(context: Context, uri: Uri): Pair<String, String> {
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "dokumen"
        val mime = context.contentResolver.getType(uri).orEmpty()
        val input = context.contentResolver.openInputStream(uri) ?: error("Tidak dapat membuka file")
        val text = input.use {
            when {
                name.endsWith(".docx", true) || mime.contains("wordprocessingml") -> readDocx(it)
                name.endsWith(".pdf", true) || mime == "application/pdf" -> readPdf(context, it)
                else -> it.readBytes().toString(Charsets.UTF_8)
            }
        }
        return name.substringBeforeLast('.').ifBlank { "Dokumen impor" } to text
    }

    fun writeTxt(resolver: ContentResolver, uri: Uri, document: TextDocument) {
        resolver.openOutputStream(uri)?.use { it.write(document.body.toByteArray(Charsets.UTF_8)) } ?: error("Tidak dapat menyimpan TXT")
    }

    fun writeDocx(resolver: ContentResolver, uri: Uri, document: TextDocument) {
        resolver.openOutputStream(uri)?.use { output ->
            XWPFDocument().use { doc ->
                document.body.split('\n').forEach { line -> doc.createParagraph().createRun().setText(line) }
                doc.write(output)
            }
        } ?: error("Tidak dapat menyimpan DOCX")
    }

    fun writePdf(resolver: ContentResolver, uri: Uri, document: TextDocument) {
        val pdf = PdfDocument()
        val paint = Paint().apply { textSize = 12f; isAntiAlias = true }
        var pageNumber = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
        var y = 40f
        document.body.lines().forEach { line ->
            if (y > 800) {
                pdf.finishPage(page); pageNumber++
                page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create()); y = 40f
            }
            page.canvas.drawText(line.take(90), 40f, y, paint); y += 20f
        }
        pdf.finishPage(page)
        resolver.openOutputStream(uri)?.use(pdf::writeTo) ?: error("Tidak dapat menyimpan PDF")
        pdf.close()
    }

    private fun readDocx(input: InputStream): String = XWPFDocument(input).use { it.paragraphs.joinToString("\n") { p -> p.text } }

    private fun readPdf(context: Context, input: InputStream): String {
        PDFBoxResourceLoader.init(context)
        val bytes = input.readBytes()
        return PDDocument.load(bytes).use { PDFTextStripper().getText(it) }
    }
}
