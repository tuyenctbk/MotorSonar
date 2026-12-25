package com.soloprono.motorsonar.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import com.soloprono.motorsonar.R
import com.soloprono.motorsonar.data.EngineScan
import com.soloprono.motorsonar.data.TranslationManager
import com.soloprono.motorsonar.data.VehicleProfile
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfReportGenerator {

    private const val TAG = "PdfReportGenerator"
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_X = 32f
    private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN_X * 2)
    private const val BOTTOM_SAFE_Y = 785f

    /**
     * Generates a localized multi-page auto-wrapped PDF diagnostic report with real DSP telemetry,
     * vehicle garage metadata, full user/camera inspection notes, and Gemini AI insights.
     */
    fun generatePdfReport(
        context: Context,
        scan: EngineScan,
        vehicleProfile: VehicleProfile? = null,
        unitsOfMeasurement: String = "Metric",
        aiExpertInsight: String? = null
    ): File? {
        val pdfDocument = PdfDocument()
        var pageNumber = 1
        var currentPage = pdfDocument.startPage(
            PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
        )
        var canvas: Canvas = currentPage.canvas
        var y = 0f

        val langLocale = Locale.forLanguageTag(TranslationManager.selectedLanguage.value)
        val dateFormat = SimpleDateFormat("MMM dd, yyyy HH:mm", langLocale)
        val dateStr = dateFormat.format(Date(scan.timestamp))

        fun str(resId: Int, vararg args: Any): String =
            TranslationManager.getString(context, resId, *args)

        val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F8FAFC")
            style = Paint.Style.FILL
        }
        val cardStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        val sectionHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 13f
            isFakeBoldText = true
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#475569")
            textSize = 10f
            isFakeBoldText = true
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = 10.5f
            isFakeBoldText = false
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            textSize = 9f
        }

        fun drawFooter(targetCanvas: Canvas, pageNum: Int) {
            targetCanvas.drawText(
                str(R.string.pdf_footer_text),
                MARGIN_X,
                815f,
                footerPaint
            )
            val pageText = str(R.string.pdf_page_number, pageNum)
            targetCanvas.drawText(
                pageText,
                PAGE_WIDTH - MARGIN_X - footerPaint.measureText(pageText),
                815f,
                footerPaint
            )
        }

        fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > BOTTOM_SAFE_Y) {
                drawFooter(canvas, pageNumber)
                pdfDocument.finishPage(currentPage)
                pageNumber++
                currentPage = pdfDocument.startPage(
                    PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
                )
                canvas = currentPage.canvas
                val barPaint = Paint().apply {
                    color = Color.parseColor("#1E293B")
                    style = Paint.Style.FILL
                }
                canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 44f, barPaint)
                val contTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = 12f
                    isFakeBoldText = true
                }
                canvas.drawText(
                    str(R.string.pdf_continued_header, scan.vehicleName),
                    MARGIN_X,
                    27f,
                    contTitle
                )
                y = 68f
            }
        }

        fun drawWrappedCard(
            sectionTitle: String,
            blocks: List<Pair<String, String>>,
            accentColorHex: String? = null
        ) {
            val innerWidth = CONTENT_WIDTH - 28f
            val lineHeight = 14.5f
            val preparedBlocks = blocks.map { (heading, text) ->
                heading to wrapTextByWidth(text, bodyPaint, innerWidth)
            }
            var cardHeight = 18f
            preparedBlocks.forEach { (heading, lines) ->
                if (heading.isNotBlank()) cardHeight += 15f
                cardHeight += (lines.size.coerceAtLeast(1) * lineHeight) + 10f
            }

            ensureSpace(24f + cardHeight + 14f)

            canvas.drawText(sectionTitle, MARGIN_X, y, sectionHeaderPaint)
            y += 10f

            val rect = RectF(MARGIN_X, y, MARGIN_X + CONTENT_WIDTH, y + cardHeight)
            canvas.drawRoundRect(rect, 8f, 8f, cardBgPaint)
            canvas.drawRoundRect(rect, 8f, 8f, cardStrokePaint)

            if (accentColorHex != null) {
                val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor(accentColorHex)
                    style = Paint.Style.FILL
                }
                canvas.drawRoundRect(RectF(MARGIN_X, y, MARGIN_X + 4f, y + cardHeight), 4f, 4f, accent)
            }

            var cursorY = y + 20f
            val textX = MARGIN_X + 14f
            preparedBlocks.forEach { (heading, lines) ->
                if (heading.isNotBlank()) {
                    canvas.drawText(heading, textX, cursorY, labelPaint)
                    cursorY += 15f
                }
                lines.forEach { line ->
                    canvas.drawText(line, textX, cursorY, bodyPaint)
                    cursorY += lineHeight
                }
                cursorY += 8f
            }

            y += cardHeight + 18f
        }

        try {
            // --- 1. HEADER BAND ---
            val headerPaint = Paint().apply {
                color = Color.parseColor("#1E293B")
                style = Paint.Style.FILL
            }
            canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 98f, headerPaint)

            val accentPaint = Paint().apply {
                color = Color.parseColor("#D97706")
                style = Paint.Style.FILL
            }
            canvas.drawRect(0f, 94f, PAGE_WIDTH.toFloat(), 98f, accentPaint)

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 21f
                isFakeBoldText = true
            }
            canvas.drawText(str(R.string.pdf_report_title), MARGIN_X, 44f, titlePaint)

            val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#CBD5E1")
                textSize = 10.5f
            }
            canvas.drawText(str(R.string.pdf_report_subtitle), MARGIN_X, 66f, subtitlePaint)
            canvas.drawText(str(R.string.pdf_captured_label, dateStr), MARGIN_X, 82f, subtitlePaint)

            y = 124f

            // --- 2. VEHICLE & RECORDING PROFILE ---
            val unitSuffix = if (unitsOfMeasurement == "Imperial") "mi" else "km"
            val profileLine = buildString {
                append("${scan.vehicleName} · ${scan.vehicleType}")
                if (vehicleProfile != null && vehicleProfile.year > 0) {
                    append(" · ${str(R.string.pdf_year_suffix, vehicleProfile.year)}")
                }
                if (vehicleProfile != null && vehicleProfile.odometer > 0) {
                    append(" · ${vehicleProfile.odometer} $unitSuffix")
                }
            }
            val tagText = when {
                scan.customTag.isNotBlank() -> scan.customTag
                scan.isBaseline -> str(R.string.pdf_tag_baseline)
                else -> str(R.string.pdf_tag_standard)
            }
            val notesText = when {
                scan.userNotes.isNotBlank() -> scan.userNotes
                scan.symptomNotes.isNotBlank() -> scan.symptomNotes
                else -> str(R.string.pdf_no_notes)
            }

            drawWrappedCard(
                sectionTitle = str(R.string.pdf_section_profile),
                blocks = listOf(
                    str(R.string.pdf_label_vehicle) to profileLine,
                    str(R.string.pdf_label_tag) to tagText,
                    str(R.string.pdf_label_notes) to notesText
                )
            )

            // --- 3. HEALTH SCORE & DIAGNOSTIC SUMMARY ---
            val summaryInnerWidth = CONTENT_WIDTH - 150f
            val issueLines = wrapTextByWidth(scan.issueName, sectionHeaderPaint, summaryInnerWidth)
            val descText = scan.issueDescription.ifBlank { str(R.string.pdf_no_description) }
            val descLines = wrapTextByWidth(descText, bodyPaint, summaryInnerWidth)
            val summaryBoxHeight = (62f + (issueLines.size * 16f) + (descLines.size * 14f)).coerceAtLeast(108f)

            ensureSpace(24f + summaryBoxHeight + 16f)
            canvas.drawText(str(R.string.pdf_section_summary), MARGIN_X, y, sectionHeaderPaint)
            y += 10f

            val healthColor = when {
                scan.healthScore >= 80 -> Color.parseColor("#16A34A")
                scan.healthScore >= 60 -> Color.parseColor("#D97706")
                else -> Color.parseColor("#DC2626")
            }
            val healthBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = healthColor
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(RectF(MARGIN_X, y, MARGIN_X + 118f, y + summaryBoxHeight), 10f, 10f, healthBgPaint)

            val scorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 28f
                isFakeBoldText = true
                textAlign = Paint.Align.CENTER
            }
            val scoreLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 9.5f
                isFakeBoldText = true
                textAlign = Paint.Align.CENTER
            }
            val tileCenterX = MARGIN_X + 59f
            canvas.drawText("${scan.healthScore}%", tileCenterX, y + (summaryBoxHeight / 2f) + 2f, scorePaint)
            canvas.drawText(str(R.string.pdf_health_score_label), tileCenterX, y + (summaryBoxHeight / 2f) + 22f, scoreLabelPaint)

            val summaryCardLeft = MARGIN_X + 130f
            val summaryCardRect = RectF(summaryCardLeft, y, MARGIN_X + CONTENT_WIDTH, y + summaryBoxHeight)
            canvas.drawRoundRect(summaryCardRect, 10f, 10f, cardBgPaint)
            canvas.drawRoundRect(summaryCardRect, 10f, 10f, cardStrokePaint)

            var sy = y + 22f
            val sx = summaryCardLeft + 12f
            issueLines.forEach { line ->
                canvas.drawText(line, sx, sy, sectionHeaderPaint)
                sy += 16f
            }
            val localizedUrgency = when (scan.urgency) {
                "SAFE" -> str(R.string.status_healthy_plain)
                "STOP_DRIVING" -> str(R.string.status_urgent_plain)
                else -> str(R.string.status_attention_plain)
            }
            canvas.drawText(
                str(R.string.pdf_urgency_cost_line, localizedUrgency, scan.repairCostEstimate.ifBlank { "—" }),
                sx,
                sy + 4f,
                labelPaint
            )
            sy += 20f
            descLines.forEach { line ->
                canvas.drawText(line, sx, sy, bodyPaint)
                sy += 14f
            }

            y += summaryBoxHeight + 18f

            // --- 4. MECHANIC ADVISORY & RECOMMENDED ACTION ---
            val mechanicText = scan.mechanicPhrase.ifBlank {
                scan.issueDescription.ifBlank { str(R.string.pdf_default_phrase) }
            }
            val recText = scan.mechanicRecommendation.ifBlank { str(R.string.pdf_default_next_steps) }
            drawWrappedCard(
                sectionTitle = str(R.string.pdf_section_mechanic),
                blocks = listOf(
                    str(R.string.pdf_label_advisor_phrase) to "\"$mechanicText\"",
                    str(R.string.pdf_label_next_steps) to recText
                ),
                accentColorHex = "#D97706"
            )

            // --- 5. MEASURED DSP TELEMETRY ---
            val acousticSummary = scan.rawAudioAnalysisSummary.ifBlank { str(R.string.pdf_no_telemetry) }
            val methodLine = scan.symptomNotes.ifBlank { str(R.string.pdf_default_method) }
            drawWrappedCard(
                sectionTitle = str(R.string.pdf_section_telemetry),
                blocks = listOf(
                    str(R.string.pdf_label_engine) to methodLine,
                    str(R.string.pdf_label_metrics) to acousticSummary
                )
            )

            // --- 6. OPTIONAL GEMINI AI EXPERT DEEP-DIVE ---
            if (!aiExpertInsight.isNullOrBlank()) {
                drawWrappedCard(
                    sectionTitle = str(R.string.pdf_section_ai_insight),
                    blocks = listOf("" to aiExpertInsight.trim()),
                    accentColorHex = "#2563EB"
                )
            }

            drawFooter(canvas, pageNumber)
            pdfDocument.finishPage(currentPage)

            val pdfFile = File(context.cacheDir, "MotorSonar_Scan_${scan.id}_${System.currentTimeMillis()}.pdf")
            FileOutputStream(pdfFile).use { out ->
                pdfDocument.writeTo(out)
            }
            pdfDocument.close()
            return pdfFile
        } catch (e: Exception) {
            Log.e(TAG, "Error generating PDF report", e)
            try {
                pdfDocument.close()
            } catch (_: Exception) {
            }
            return null
        }
    }

    /**
     * Triggers intent to view or share the generated PDF report.
     */
    fun sharePdfReport(context: Context, pdfFile: File) {
        try {
            val uri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                pdfFile
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, TranslationManager.getString(context, R.string.pdf_share_subject))
                putExtra(Intent.EXTRA_TEXT, TranslationManager.getString(context, R.string.pdf_share_body))
                clipData = ClipData.newRawUri("", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val chooser = Intent.createChooser(
                shareIntent,
                TranslationManager.getString(context, R.string.pdf_share_chooser)
            ).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
        } catch (e: Exception) {
            Log.e(TAG, "Error sharing PDF report", e)
        }
    }

    /**
     * Wraps text accurately by rendered pixel width while preserving explicit paragraph/line breaks.
     */
    private fun wrapTextByWidth(text: String, paint: Paint, maxWidthPx: Float): List<String> {
        val result = mutableListOf<String>()
        val paragraphs = text.replace("\r\n", "\n").split("\n")
        for (paragraph in paragraphs) {
            val trimmed = paragraph.trim()
            if (trimmed.isEmpty()) continue
            val words = trimmed.split(Regex("\\s+"))
            var currentLine = ""
            for (word in words) {
                val candidate = if (currentLine.isEmpty()) word else "$currentLine $word"
                if (paint.measureText(candidate) <= maxWidthPx) {
                    currentLine = candidate
                } else {
                    if (currentLine.isNotEmpty()) {
                        result.add(currentLine)
                    }
                    if (paint.measureText(word) > maxWidthPx) {
                        var chunk = ""
                        for (ch in word) {
                            if (paint.measureText(chunk + ch) > maxWidthPx && chunk.isNotEmpty()) {
                                result.add(chunk)
                                chunk = ch.toString()
                            } else {
                                chunk += ch
                            }
                        }
                        currentLine = chunk
                    } else {
                        currentLine = word
                    }
                }
            }
            if (currentLine.isNotEmpty()) {
                result.add(currentLine)
            }
        }
        return if (result.isEmpty()) listOf("") else result
    }
}
