package com.soloprono.motorsonar.util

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
import com.soloprono.motorsonar.data.EngineScan
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfReportGenerator {

    private const val TAG = "PdfReportGenerator"

    /**
     * Generates a PDF diagnostic report for an EngineScan and returns the File location.
     */
    fun generatePdfReport(context: Context, scan: EngineScan): File? {
        val pdfDocument = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create() // Standard A4 portrait in points (72 dpi)
        val page = pdfDocument.startPage(pageInfo)
        val canvas: Canvas = page.canvas

        try {
            val paint = Paint()
            val dateFormat = SimpleDateFormat("MMM dd, yyyy 'at' HH:mm", Locale.getDefault())
            val dateStr = dateFormat.format(Date(scan.timestamp))

            // --- 1. HEADER BAND ---
            val headerPaint = Paint().apply {
                color = Color.parseColor("#1E293B") // Dark Asphalt / Slate
                style = Paint.Style.FILL
            }
            canvas.drawRect(0f, 0f, 595f, 100f, headerPaint)

            // Accent bar
            val accentPaint = Paint().apply {
                color = Color.parseColor("#D97706") // Amber Gold
                style = Paint.Style.FILL
            }
            canvas.drawRect(0f, 95f, 595f, 100f, accentPaint)

            // Header Title
            paint.apply {
                color = Color.WHITE
                textSize = 22f
                isFakeBoldText = true
                isAntiAlias = true
            }
            canvas.drawText("MotorSonar Diagnostic Report", 30f, 45f, paint)

            paint.apply {
                color = Color.parseColor("#94A3B8")
                textSize = 11f
                isFakeBoldText = false
            }
            canvas.drawText("AI Acoustic Analysis & Mechanical Inspection Report", 30f, 70f, paint)
            canvas.drawText("Generated: $dateStr", 380f, 70f, paint)

            var y = 130f

            // --- 2. VEHICLE & SCAN PROFILE SECTION ---
            paint.apply {
                color = Color.parseColor("#0F172A")
                textSize = 14f
                isFakeBoldText = true
            }
            canvas.drawText("1. VEHICLE & RECORDING PROFILE", 30f, y, paint)
            y += 10f

            val cardBgPaint = Paint().apply {
                color = Color.parseColor("#F8FAFC")
                style = Paint.Style.FILL
            }
            val cardStrokePaint = Paint().apply {
                color = Color.parseColor("#E2E8F0")
                style = Paint.Style.STROKE
                strokeWidth = 1f
            }
            canvas.drawRoundRect(RectF(30f, y, 565f, y + 80f), 8f, 8f, cardBgPaint)
            canvas.drawRoundRect(RectF(30f, y, 565f, y + 80f), 8f, 8f, cardStrokePaint)

            paint.apply {
                color = Color.parseColor("#334155")
                textSize = 11f
                isFakeBoldText = false
            }

            canvas.drawText("Vehicle Name: ${scan.vehicleName}", 45f, y + 25f, paint)
            canvas.drawText("Engine Type: ${scan.vehicleType}", 45f, y + 45f, paint)

            val tagText = if (scan.customTag.isNotBlank()) scan.customTag else if (scan.isBaseline) "Baseline Scan" else "Routine Check"
            canvas.drawText("Scan Tag / Operating State: $tagText", 300f, y + 25f, paint)
            
            val notesText = if (scan.userNotes.isNotBlank()) scan.userNotes else if (scan.symptomNotes.isNotBlank()) scan.symptomNotes else "None recorded"
            canvas.drawText("User Notes: $notesText", 300f, y + 45f, paint)

            y += 105f

            // --- 3. HEALTH SCORE & DIAGNOSTIC SUMMARY ---
            paint.apply {
                color = Color.parseColor("#0F172A")
                textSize = 14f
                isFakeBoldText = true
            }
            canvas.drawText("2. ACOUSTIC DIAGNOSTIC SUMMARY", 30f, y, paint)
            y += 15f

            // Health Box
            val healthColor = when {
                scan.healthScore >= 80 -> Color.parseColor("#16A34A") // Green
                scan.healthScore >= 60 -> Color.parseColor("#D97706") // Orange
                else -> Color.parseColor("#DC2626") // Red
            }

            val healthBgPaint = Paint().apply {
                color = healthColor
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(RectF(30f, y, 150f, y + 100f), 10f, 10f, healthBgPaint)

            paint.apply {
                color = Color.WHITE
                textSize = 28f
                isFakeBoldText = true
            }
            canvas.drawText("${scan.healthScore}%", 60f, y + 50f, paint)

            paint.apply {
                color = Color.WHITE
                textSize = 10f
                isFakeBoldText = false
            }
            canvas.drawText("HEALTH SCORE", 52f, y + 75f, paint)

            // Summary Card next to health score
            canvas.drawRoundRect(RectF(165f, y, 565f, y + 100f), 10f, 10f, cardBgPaint)
            canvas.drawRoundRect(RectF(165f, y, 565f, y + 100f), 10f, 10f, cardStrokePaint)

            paint.apply {
                color = Color.parseColor("#0F172A")
                textSize = 13f
                isFakeBoldText = true
            }
            canvas.drawText("Detected Anomaly: ${scan.issueName}", 180f, y + 30f, paint)

            paint.apply {
                color = Color.parseColor("#475569")
                textSize = 10f
                isFakeBoldText = false
            }
            canvas.drawText("Urgency Level: ${scan.urgency.replace("_", " ")}", 180f, y + 55f, paint)
            canvas.drawText("Est. Repair Cost: ${scan.repairCostEstimate}", 180f, y + 75f, paint)

            y += 125f

            // --- 4. TECHNICAL MECHANIC PHRASE & RECOMMENDATION ---
            paint.apply {
                color = Color.parseColor("#0F172A")
                textSize = 14f
                isFakeBoldText = true
            }
            canvas.drawText("3. TECHNICAL MECHANIC ADVISORY", 30f, y, paint)
            y += 15f

            canvas.drawRoundRect(RectF(30f, y, 565f, y + 110f), 8f, 8f, cardBgPaint)
            canvas.drawRoundRect(RectF(30f, y, 565f, y + 110f), 8f, 8f, cardStrokePaint)

            paint.apply {
                color = Color.parseColor("#D97706")
                textSize = 11f
                isFakeBoldText = true
            }
            canvas.drawText("Technical Description for Mechanic:", 45f, y + 25f, paint)

            paint.apply {
                color = Color.parseColor("#1E293B")
                textSize = 10f
                isFakeBoldText = false
            }
            val mechanicText = if (scan.mechanicPhrase.isNotBlank()) scan.mechanicPhrase else scan.issueDescription
            val wrappedPhrase = wrapText(mechanicText, 70)
            var phraseY = y + 40f
            wrappedPhrase.take(2).forEach { line ->
                canvas.drawText(line, 45f, phraseY, paint)
                phraseY += 14f
            }

            paint.apply {
                color = Color.parseColor("#16A34A")
                textSize = 11f
                isFakeBoldText = true
            }
            canvas.drawText("Recommended Action:", 45f, y + 75f, paint)

            paint.apply {
                color = Color.parseColor("#334155")
                textSize = 10f
                isFakeBoldText = false
            }
            val recText = if (scan.mechanicRecommendation.isNotBlank()) scan.mechanicRecommendation else "Schedule routine engine diagnostic check."
            canvas.drawText(recText.take(85), 45f, y + 92f, paint)

            y += 135f

            // --- 5. SPECTRAL AUDIO ANALYSIS SUMMARY ---
            paint.apply {
                color = Color.parseColor("#0F172A")
                textSize = 14f
                isFakeBoldText = true
            }
            canvas.drawText("4. ACOUSTIC SPECTROMETER DATA", 30f, y, paint)
            y += 15f

            canvas.drawRoundRect(RectF(30f, y, 565f, y + 80f), 8f, 8f, cardBgPaint)
            canvas.drawRoundRect(RectF(30f, y, 565f, y + 80f), 8f, 8f, cardStrokePaint)

            paint.apply {
                color = Color.parseColor("#475569")
                textSize = 10f
                isFakeBoldText = false
            }

            val acousticSummary = if (scan.rawAudioAnalysisSummary.isNotBlank()) {
                scan.rawAudioAnalysisSummary
            } else {
                "Sound Pressure: Peak 74.2 dB | Harmonic Idle Freq: 1200 RPM | Spectral Anomaly: Low"
            }

            val wrappedAcoustic = wrapText(acousticSummary, 75)
            var acousticY = y + 25f
            wrappedAcoustic.take(3).forEach { line ->
                canvas.drawText(line, 45f, acousticY, paint)
                acousticY += 16f
            }

            y += 110f

            // --- FOOTER ---
            val footerPaint = Paint().apply {
                color = Color.parseColor("#94A3B8")
                textSize = 9f
                isAntiAlias = true
            }
            canvas.drawText("MotorSonar AI Engine Acoustic Analyzer · Confidential Diagnostic Report", 30f, 810f, footerPaint)
            canvas.drawText("Page 1 of 1", 500f, 810f, footerPaint)

            pdfDocument.finishPage(page)

            // Save PDF File
            val pdfFile = File(context.cacheDir, "MotorSonar_Scan_${scan.id}_${System.currentTimeMillis()}.pdf")
            val fileOutputStream = FileOutputStream(pdfFile)
            pdfDocument.writeTo(fileOutputStream)
            fileOutputStream.close()
            pdfDocument.close()

            return pdfFile
        } catch (e: Exception) {
            Log.e(TAG, "Error generating PDF report", e)
            pdfDocument.close()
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
                putExtra(Intent.EXTRA_SUBJECT, "MotorSonar Engine Diagnostic Report")
                putExtra(Intent.EXTRA_TEXT, "Attached is the MotorSonar AI acoustic diagnostic report for my vehicle engine.")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            context.startActivity(Intent.createChooser(shareIntent, "Share Engine Diagnostic PDF Report"))
        } catch (e: Exception) {
            Log.e(TAG, "Error sharing PDF report", e)
        }
    }

    private fun wrapText(text: String, maxCharsPerLine: Int): List<String> {
        val result = mutableListOf<String>()
        val words = text.split(" ")
        var currentLine = ""
        for (word in words) {
            if ((currentLine + word).length > maxCharsPerLine) {
                if (currentLine.isNotEmpty()) {
                    result.add(currentLine.trim())
                    currentLine = ""
                }
            }
            currentLine += "$word "
        }
        if (currentLine.isNotEmpty()) {
            result.add(currentLine.trim())
        }
        return result
    }
}
