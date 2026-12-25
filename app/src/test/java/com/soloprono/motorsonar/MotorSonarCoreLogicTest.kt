package com.soloprono.motorsonar

import com.soloprono.motorsonar.audio.AcousticSpectrumAnalyzer
import com.soloprono.motorsonar.data.EngineScan
import com.soloprono.motorsonar.data.GeminiDiagnosticManager
import com.soloprono.motorsonar.data.MaintenanceActivity
import com.soloprono.motorsonar.data.VehicleProfile
import com.soloprono.motorsonar.util.MaintenanceAlertManager
import com.soloprono.motorsonar.util.RepairCostEstimator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class MotorSonarCoreLogicTest {

    private fun generateSinePcm(freqHz: Double, sampleRate: Int = 16000, count: Int = 512): ShortArray {
        return ShortArray(count) { i ->
            val sample = sin(2.0 * PI * freqHz * i / sampleRate) * 20000.0
            sample.toInt().toShort()
        }
    }

    @Test
    fun `fft spectrum analyzer accurately identifies 440Hz and 1200Hz tones`() {
        val sampleRate = 16000
        val binResolution = sampleRate.toFloat() / AcousticSpectrumAnalyzer.FFT_SIZE

        val frame440 = AcousticSpectrumAnalyzer.analyze(
            samples = generateSinePcm(440.0, sampleRate),
            length = 512,
            sampleRate = sampleRate
        )
        assertEquals(AcousticSpectrumAnalyzer.BAND_COUNT, frame440.bands.size)
        assertTrue(
            "Expected dominant freq near 440Hz, got ${frame440.dominantFrequencyHz}",
            abs(frame440.dominantFrequencyHz - 440f) <= binResolution * 1.5f
        )
        assertTrue("440Hz energy should be predominantly mid-band", frame440.midBandRatio > 0.7f)

        val frame1200 = AcousticSpectrumAnalyzer.analyze(
            samples = generateSinePcm(1200.0, sampleRate),
            length = 512,
            sampleRate = sampleRate
        )
        assertTrue(
            "Expected dominant freq near 1200Hz, got ${frame1200.dominantFrequencyHz}",
            abs(frame1200.dominantFrequencyHz - 1200f) <= binResolution * 1.5f
        )
        assertTrue("At least one spectrum band should peak strongly", frame1200.bands.max() > 0.6f)
    }

    @Test
    fun `fft spectrum analyzer handles silence without NaN or false peak`() {
        val silence = ShortArray(512) { 0 }
        val frame = AcousticSpectrumAnalyzer.analyze(silence, silence.size)
        assertEquals(AcousticSpectrumAnalyzer.BAND_COUNT, frame.bands.size)
        assertEquals(0f, frame.dominantFrequencyHz, 0.001f)
        assertTrue(frame.bands.all { it <= 0.1f && !it.isNaN() })
    }

    @Test
    fun `repair cost estimator returns zero for healthy engine`() {
        val result = RepairCostEstimator.simulate(
            issueName = "Healthy Engine Idle",
            aiEstimateRange = "$0"
        )
        assertEquals("$0", result.formattedTotal)
        assertEquals("$0", result.formattedRange)
        assertFalse(result.isCalibratedToAiEstimate)
    }

    @Test
    fun `repair cost estimator calibrates to Gemini range and scales by parts quality`() {
        val budget = RepairCostEstimator.simulate(
            issueName = "Timing Chain Rattle",
            quality = RepairCostEstimator.PartsQuality.BUDGET,
            laborRate = 110,
            aiEstimateRange = "$500 - $700"
        )
        val standard = RepairCostEstimator.simulate(
            issueName = "Timing Chain Rattle",
            quality = RepairCostEstimator.PartsQuality.STANDARD,
            laborRate = 110,
            aiEstimateRange = "$500 - $700"
        )
        val oem = RepairCostEstimator.simulate(
            issueName = "Timing Chain Rattle",
            quality = RepairCostEstimator.PartsQuality.OEM,
            laborRate = 110,
            aiEstimateRange = "$500 - $700"
        )

        assertTrue(standard.isCalibratedToAiEstimate)
        assertTrue(standard.matchedCategory.contains("Timing", ignoreCase = true))
        assertTrue(
            "Calibrated standard estimate (${standard.totalCost}) should sit near $600 midpoint",
            standard.totalCost in 500.0..700.0
        )
        assertTrue("Budget should be cheaper than standard", budget.totalCost < standard.totalCost)
        assertTrue("OEM should cost more than standard", oem.totalCost > standard.totalCost)
    }

    @Test
    fun `maintenance alerts detect both time-based and odometer mileage-based due services`() {
        val nowMs = 1_750_000_000_000L
        val dayMs = TimeUnit.DAYS.toMillis(1)

        val vehicle = VehicleProfile(
            id = 1,
            name = "Civic Daily",
            vehicleType = "Car: Inline-4 Cylinder",
            year = 2020,
            odometer = 55_200,
            isActive = true
        )

        val mileageOverdue = MaintenanceActivity(
            id = 1,
            vehicleName = "Civic Daily",
            title = "Engine Oil Change",
            type = "MAINTENANCE",
            status = "COMPLETED",
            dateEpochMs = nowMs - 30 * dayMs, // Not due by time yet (intervalDays = 180)
            mileage = 50_000,
            cost = 65.0,
            intervalMiles = 5_000, // Target 55,000 -> overdue by 200
            intervalDays = 180
        )

        val timeUpcoming = MaintenanceActivity(
            id = 2,
            vehicleName = "Civic Daily",
            title = "Brake Fluid Flush",
            type = "MAINTENANCE",
            status = "PLANNED",
            dateEpochMs = nowMs + 5 * dayMs, // Due in 5 days
            mileage = 0,
            cost = 0.0
        )

        val notDueYet = MaintenanceActivity(
            id = 3,
            vehicleName = "Civic Daily",
            title = "Spark Plugs",
            type = "MAINTENANCE",
            status = "COMPLETED",
            dateEpochMs = nowMs - 10 * dayMs,
            mileage = 50_000,
            cost = 120.0,
            intervalMiles = 30_000, // Target 80,000 -> plenty remaining
            intervalDays = 365
        )

        val dueItems = MaintenanceAlertManager.computeDueItems(
            activities = listOf(notDueYet, timeUpcoming, mileageOverdue),
            vehiclesByName = mapOf(vehicle.name to vehicle),
            nowMs = nowMs
        )

        assertEquals(2, dueItems.size)
        // Overdue mileage item must be sorted first
        val first = dueItems.first()
        assertEquals("Engine Oil Change", first.activity.title)
        assertTrue(first.isOverdue)
        assertNotNull(first.distanceRemaining)
        assertEquals(-200, first.distanceRemaining)
        assertTrue(MaintenanceAlertManager.formatDueSummary(first, "km").contains("200 km"))

        val second = dueItems[1]
        assertEquals("Brake Fluid Flush", second.activity.title)
        assertFalse(second.isOverdue)
        assertEquals(5, second.daysRemaining)
    }

    @Test
    fun `audio diagnostic prompt includes selected language and baseline telemetry`() {
        val baseline = EngineScan(
            id = 10,
            vehicleName = "Civic Daily",
            vehicleType = "Car: Inline-4 Cylinder",
            healthScore = 94,
            isBaseline = true,
            issueName = "Healthy Engine Idle",
            issueDescription = "Smooth idle",
            urgency = "SAFE",
            repairCostEstimate = "$0",
            mechanicPhrase = "Normal idle signature",
            mechanicRecommendation = "No action needed",
            rawAudioAnalysisSummary = "Peak 780 RPM, 48 dB RMS"
        )

        val prompt = GeminiDiagnosticManager.buildAudioDiagnosticPrompt(
            vehicleDetails = "2020 Honda Civic",
            customTag = "Idling",
            userNotes = "Slight rattle on cold start",
            dspSummary = "Peak 820 RPM, 56 dB RMS",
            sensitivity = "Standard",
            languageCode = "es",
            baselineScan = baseline
        )

        assertTrue("Expected Spanish language instruction", prompt.contains("Spanish"))
        assertTrue("Expected baseline health score", prompt.contains("94/100"))
        assertTrue("Expected baseline issue label", prompt.contains("Healthy Engine Idle"))
        assertTrue("Expected baseline telemetry", prompt.contains("Peak 780 RPM, 48 dB RMS"))
        assertTrue("Expected English urgency enum contract", prompt.contains("SAFE, SCHEDULE_CHECK, STOP_DRIVING"))
    }

    @Test
    fun `recurring service auto-renewal returns null for one-off and offsets recurring items`() {
        val nowMs = 1_750_000_000_000L
        val dayMs = TimeUnit.DAYS.toMillis(1)

        val oneOff = MaintenanceActivity(
            id = 1,
            vehicleName = "Civic Daily",
            title = "Replace Wiper Blades",
            type = "REPAIR",
            status = "COMPLETED",
            dateEpochMs = nowMs,
            cost = 25.0,
            mileage = 50_000,
            intervalDays = 0,
            intervalMiles = 0
        )
        assertNull(MaintenanceAlertManager.buildNextRecurringActivity(oneOff, nowMs))

        val recurring = MaintenanceActivity(
            id = 2,
            vehicleName = "Civic Daily",
            title = "Engine Oil Change",
            type = "MAINTENANCE",
            status = "COMPLETED",
            dateEpochMs = nowMs,
            cost = 65.0,
            notes = "5W-30 synthetic",
            mileage = 50_000,
            intervalDays = 180,
            intervalMiles = 5_000
        )
        val next = MaintenanceAlertManager.buildNextRecurringActivity(recurring, nowMs)
        assertNotNull(next)
        assertEquals("PLANNED", next!!.status)
        assertEquals(nowMs + 180L * dayMs, next.dateEpochMs)
        assertEquals(55_000, next.mileage)
        assertEquals(180, next.intervalDays)
        assertEquals(5_000, next.intervalMiles)
        assertEquals("5W-30 synthetic", next.notes)
    }

    @Test
    fun `gemini failover classifies transient and network errors correctly`() {
        assertTrue(GeminiDiagnosticManager.isTransientRestError("HTTP 404: model not found"))
        assertTrue(GeminiDiagnosticManager.isTransientRestError("HTTP 500: internal server error"))
        assertTrue(GeminiDiagnosticManager.isTransientRestError("HTTP 502: bad gateway"))
        assertTrue(GeminiDiagnosticManager.isTransientRestError("HTTP 429: rate limit exceeded"))
        assertTrue(GeminiDiagnosticManager.isTransientRestError("Socket timed out"))
        assertTrue(GeminiDiagnosticManager.isTransientRestError(null))

        assertFalse(GeminiDiagnosticManager.isTransientRestError("HTTP 400: invalid argument"))
        assertFalse(GeminiDiagnosticManager.isTransientRestError("HTTP 401: unauthorized"))
        assertFalse(GeminiDiagnosticManager.isTransientRestError("HTTP 403: forbidden"))
    }
}
