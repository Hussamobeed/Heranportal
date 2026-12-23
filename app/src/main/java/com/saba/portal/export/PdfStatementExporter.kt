package com.saba.portal.export

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.saba.portal.data.local.LedgerMovementEntity
import com.saba.portal.domain.InvoiceLine
import com.saba.portal.domain.MoneyFormat
import java.io.File
import java.io.FileOutputStream

object PdfStatementExporter {

    fun exportStatementPdf(
        context: Context,
        title: String,
        accountName: String,
        currency: String,
        movements: List<LedgerMovementEntity>,
        closingBalanceMinor: Long
    ): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "statement_${System.currentTimeMillis()}.pdf")
        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0061A4")
            textSize = 18f
            isFakeBoldText = true
            textAlign = Paint.Align.RIGHT
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1B1B1F")
            textSize = 11f
            textAlign = Paint.Align.RIGHT
        }
        val mutedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#5C6068")
            textSize = 9.5f
            textAlign = Paint.Align.RIGHT
        }
        val linePaint = Paint().apply {
            color = Color.parseColor("#DFE2EB")
            strokeWidth = 1f
        }

        var pageNumber = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        var canvas: Canvas = page.canvas
        var y = 48f

        fun drawHeader() {
            canvas.drawText(title, pageWidth - margin, y, titlePaint)
            y += 22f
            canvas.drawText("الحساب: $accountName", pageWidth - margin, y, bodyPaint)
            y += 16f
            canvas.drawText(
                "الرصيد النهائي: ${MoneyFormat.formatMinor(closingBalanceMinor, currency)}",
                pageWidth - margin,
                y,
                bodyPaint
            )
            y += 14f
            canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
            y += 18f
        }

        drawHeader()

        for (m in movements) {
            if (y > pageHeight - 60f) {
                doc.finishPage(page)
                pageNumber++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                canvas = page.canvas
                y = 48f
                drawHeader()
            }
            val kindLabel = movementKindLabel(m.kind)
            val dateShort = m.occurredAt.take(10)
            val shopPart = if (m.groceryName.isNotBlank()) " · ${m.groceryName}" else ""
            canvas.drawText(
                "$dateShort | $kindLabel$shopPart | ${MoneyFormat.formatMinor(m.amountMinor, currency)}",
                pageWidth - margin,
                y,
                bodyPaint
            )
            y += 14f
            if (m.note.isNotBlank()) {
                canvas.drawText("البيان: ${m.note.take(70)}", pageWidth - margin, y, mutedPaint)
                y += 13f
            }
            canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
            y += 12f
        }

        doc.finishPage(page)
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun exportInvoicePdf(
        context: Context,
        shopName: String,
        currency: String,
        movement: LedgerMovementEntity
    ): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "invoice_${movement.id.take(8)}.pdf")
        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f
        val page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create())
        val canvas = page.canvas

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0061A4")
            textSize = 20f
            isFakeBoldText = true
            textAlign = Paint.Align.RIGHT
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1B1B1F")
            textSize = 12f
            textAlign = Paint.Align.RIGHT
        }
        val linePaint = Paint().apply {
            color = Color.parseColor("#DFE2EB")
            strokeWidth = 1f
        }

        var y = 54f
        canvas.drawText("فاتورة تسليم كروت", pageWidth - margin, y, titlePaint)
        y += 26f
        canvas.drawText("العميل / البقالة: $shopName", pageWidth - margin, y, bodyPaint)
        y += 18f
        canvas.drawText("التاريخ: ${movement.occurredAt.take(16).replace('T', ' ')}", pageWidth - margin, y, bodyPaint)
        y += 18f
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 22f

        val lines = InvoiceLine.listFromJson(movement.linesJson)
        for (line in lines) {
            val giftPart = if (line.giftQuantity > 0) " + هدية: ${line.giftQuantity}" else ""
            canvas.drawText(
                "${line.planName} (${line.system}) · الكمية: ${line.quantity}$giftPart · سعر الوحدة: ${MoneyFormat.formatMinor(line.unitPriceMinor, currency)} · الإجمالي: ${MoneyFormat.formatMinor(line.totalMinor, currency)}",
                pageWidth - margin,
                y,
                bodyPaint
            )
            y += 20f
        }

        y += 8f
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 22f
        canvas.drawText(
            "إجمالي الفاتورة: ${MoneyFormat.formatMinor(movement.amountMinor, currency)}",
            pageWidth - margin,
            y,
            titlePaint
        )
        if (movement.note.isNotBlank()) {
            y += 24f
            canvas.drawText("ملاحظات: ${movement.note}", pageWidth - margin, y, bodyPaint)
        }

        doc.finishPage(page)
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun exportStatementCsv(
        context: Context,
        currency: String,
        movements: List<LedgerMovementEntity>
    ): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "statement_${System.currentTimeMillis()}.csv")
        val sb = StringBuilder("\uFEFF")
        sb.appendLine("التاريخ,النوع,البقالة,المبلغ,الرصيد بعد الحركة,البيان,الحالة")
        for (m in movements) {
            val row = listOf(
                m.occurredAt,
                movementKindLabel(m.kind),
                m.groceryName,
                MoneyFormat.formatMinor(m.amountMinor, currency),
                MoneyFormat.formatMinor(m.balanceAfterMinor, currency),
                m.note.replace(",", " "),
                m.syncState
            ).joinToString(",") { "\"${it.replace("\"", "\"\"")}\"" }
            sb.appendLine(row)
        }
        file.writeText(sb.toString(), Charsets.UTF_8)
        return file
    }

    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }

    fun movementKindLabel(kind: String): String = when (kind) {
        "delivery" -> "فاتورة تسليم"
        "credit" -> "تحصيل / له"
        "payment" -> "دفعة / عليه"
        "opening" -> "رصيد افتتاحي"
        "adjustment" -> "تصحيح / تسوية"
        "settlement" -> "تصفية رصيد"
        "return" -> "مرتجع كروت"
        "remittance" -> "حوالة للمالك"
        else -> kind
    }
}
