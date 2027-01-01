package com.example.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.data.LocalImageStore
import com.example.data.Prescription
import com.example.data.PrescriptionMedicine
import com.example.data.isPackOnly
import java.io.OutputStream
import java.text.DateFormat
import java.util.Date
import kotlin.math.max

internal const val PAGE_WIDTH = 595
internal const val PAGE_HEIGHT = 842
private const val MARGIN = 42f
private const val PHOTO_PIXELS = 700

/** Writes the medicine file as an A4 PDF: each slip, its medicines, their uses and their photos. */
object MedicineFilePdf {

    fun write(context: Context, entries: List<Prescription>, strings: AppStrings, language: AppLanguage, out: OutputStream) {
        val document = PdfDocument()
        var page: PdfDocument.Page? = null
        var number = 0
        try {
            try {
                draw(context, entries, strings, language) {
                    page?.let(document::finishPage)
                    val next = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, ++number).create())
                    page = next
                    next.canvas
                }
            } finally {
                page?.let(document::finishPage)
            }
            document.writeTo(out)
        } finally {
            document.close()
        }
    }

    /** Draws the pages, asking [newPage] for somewhere to draw each one. */
    internal fun draw(
        context: Context,
        entries: List<Prescription>,
        strings: AppStrings,
        language: AppLanguage,
        newPage: () -> Canvas,
    ) {
        val sheet = Sheet(newPage)
        sheet.text(strings.pack.fileTitle, size = 22f, bold = true)
        sheet.text(strings.pack.pdfMadeOn(DateFormat.getDateInstance().format(Date())), size = 10f, muted = true)
        sheet.text(strings.pack.usedForNote, size = 10f, muted = true)
        entries.forEach { entry ->
            sheet.keep(if (entry.medicines.firstOrNull()?.pack == null) 170f else 380f)
            sheet.rule()
            if (entry.isPackOnly) {
                sheet.text(strings.pack.withoutSlip, size = 15f, bold = true)
            } else {
                sheet.text(entry.doctorName.ifBlank { strings.slipNoDoctor }, size = 15f, bold = true)
                sheet.text(entry.prescriptionDate, muted = true)
                sheet.photo(context, entry.localImageName)
            }
            entry.medicines.forEach { sheet.medicine(context, it, strings, language) }
            sheet.text(entry.rawNotes, muted = true)
        }
    }

    private fun Sheet.medicine(context: Context, medicine: PrescriptionMedicine, strings: AppStrings, language: AppLanguage) {
        gap(8f)
        // A photo alone at the top of a page would look like it belongs to the next medicine.
        keep(if (medicine.pack == null) 100f else 320f)
        text(medicine.name.ifBlank { medicine.activeIngredient }, size = 13f, bold = true)
        if (medicine.name.isNotBlank()) text(medicine.activeIngredient, muted = true)
        text(listOf(medicine.dosage, medicine.frequency, medicine.duration).filter(String::isNotBlank).joinToString(", "))
        text(medicine.instructions)
        medicine.pack?.let { photo(context, it.imageName) }
        text(strings.pack.usedFor, bold = true)
        useLines(medicine, strings, language).forEach { (ingredient, use) ->
            text(if (ingredient.isEmpty()) use else "$ingredient: $use")
        }
        packLines(medicine, strings).forEach { (label, value) -> text("$label: $value", muted = true) }
    }

    /** Writes downwards and starts a new page when one is full. */
    private class Sheet(private val newPage: () -> Canvas) {
        private var page = newPage()
        private var y = MARGIN

        private fun room(height: Float): Canvas {
            if (y + height > PAGE_HEIGHT - MARGIN) {
                page = newPage()
                y = MARGIN
            }
            return page
        }

        /** Starts a new page unless [height] is left, so that a heading is not parted from what follows it. */
        fun keep(height: Float) {
            room(height)
        }

        fun gap(height: Float) {
            y += height
        }

        fun rule() {
            gap(12f)
            room(20f).drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, Paint().apply { color = Color.LTGRAY })
            gap(10f)
        }

        fun text(text: String, size: Float = 11f, bold: Boolean = false, muted: Boolean = false) {
            if (text.isBlank()) return
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = size
                color = if (muted) Color.DKGRAY else Color.BLACK
                typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
            val layout = StaticLayout.Builder
                .obtain(text, 0, text.length, paint, (PAGE_WIDTH - 2 * MARGIN).toInt())
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .build()
            // Line by line, so that a long note can carry on over the page.
            for (line in 0 until layout.lineCount) {
                val height = (layout.getLineBottom(line) - layout.getLineTop(line)).toFloat()
                val canvas = room(height)
                val words = text.substring(layout.getLineStart(line), layout.getLineEnd(line)).trimEnd()
                canvas.drawText(words, MARGIN, y + layout.getLineBaseline(line) - layout.getLineTop(line), paint)
                y += height
            }
            gap(3f)
        }

        fun photo(context: Context, fileName: String) {
            val full = LocalImageStore.loadLocalBitmap(context, fileName) ?: return
            val shrink = (PHOTO_PIXELS.toFloat() / max(full.width, full.height)).coerceAtMost(1f)
            val small = Bitmap.createScaledBitmap(
                full, (full.width * shrink).toInt().coerceAtLeast(1), (full.height * shrink).toInt().coerceAtLeast(1), true,
            )
            val fit = minOf(260f / small.width, 200f / small.height)
            val height = small.height * fit
            gap(4f)
            room(height).drawBitmap(small, null, RectF(MARGIN, y, MARGIN + small.width * fit, y + height), Paint(Paint.FILTER_BITMAP_FLAG))
            gap(height + 6f)
            if (small !== full) full.recycle()
        }
    }
}
