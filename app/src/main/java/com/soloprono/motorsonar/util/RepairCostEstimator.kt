package com.soloprono.motorsonar.util

import kotlin.math.max
import kotlin.math.roundToInt

object RepairCostEstimator {

    enum class PartsQuality(val label: String, val multiplier: Double, val description: String) {
        BUDGET("Budget Aftermarket", 0.65, "Lowest cost, standard durability"),
        STANDARD("Standard Quality", 1.0, "OEM-matching quality, recommended"),
        OEM("OEM Genuine Parts", 1.35, "Factory original parts, premium cost")
    }

    data class CostSimulation(
        val issueName: String,
        val matchedCategory: String,
        val standardHours: Double,
        val basePartsCost: Double,
        val difficultyLevel: String, // "Easy", "Moderate", "Expert", "Shop Only"
        val tipsToAvoidScams: String,
        val selectedQuality: PartsQuality = PartsQuality.STANDARD,
        val hourlyLaborRate: Int = 110,
        val aiReferenceRange: String = "",
        val isCalibratedToAiEstimate: Boolean = false
    ) {
        val partsCost: Double get() = (basePartsCost * selectedQuality.multiplier)
        val laborCost: Double get() = (standardHours * hourlyLaborRate)
        val totalCost: Double get() = partsCost + laborCost

        val formattedParts: String get() = "$${partsCost.roundToInt()}"
        val formattedLabor: String get() = "$${laborCost.roundToInt()}"
        val formattedTotal: String get() = "$${totalCost.roundToInt()}"
        val formattedRange: String get() {
            val min = (totalCost * 0.9).roundToInt()
            val max = (totalCost * 1.15).roundToInt()
            return if (min == max || min <= 0) "$0" else "$$min - $$max"
        }
    }

    private data class SystemProfile(
        val categoryName: String,
        val keywords: List<String>,
        val standardHours: Double,
        val basePartsCost: Double,
        val partsRatioForCalibration: Double,
        val difficultyLevel: String,
        val tipsToAvoidScams: String
    )

    private val systemProfiles = listOf(
        SystemProfile(
            categoryName = "Healthy / Normal Acoustic Profile",
            keywords = listOf("healthy", "normal", "optimal", "no issue", "no fault", "smooth", "clean idle", "good condition"),
            standardHours = 0.0,
            basePartsCost = 0.0,
            partsRatioForCalibration = 0.0,
            difficultyLevel = "Easy",
            tipsToAvoidScams = "No mechanical defects detected. Decline unrequested diagnostic teardowns or premature fluid flushes unless due by mileage."
        ),
        SystemProfile(
            categoryName = "Rod Knock / Main Bearing / Piston Slap",
            keywords = listOf("rod knock", "connecting rod", "crankshaft", "main bearing", "bottom end", "piston slap", "wrist pin", "engine knock", "heavy knock"),
            standardHours = 10.0,
            basePartsCost = 650.0,
            partsRatioForCalibration = 0.40,
            difficultyLevel = "Shop Only",
            tipsToAvoidScams = "Bottom-end engine work is major. Always request oil pan inspection photos or metal-shaving evidence and compare a rebuild quote against a remanufactured engine."
        ),
        SystemProfile(
            categoryName = "Timing Chain / Belt & Tensioner",
            keywords = listOf("timing chain", "timing belt", "timing guide", "cam chain", "camshaft phaser", "vvt", "chain rattle", "timing tensioner"),
            standardHours = 4.5,
            basePartsCost = 220.0,
            partsRatioForCalibration = 0.35,
            difficultyLevel = "Shop Only",
            tipsToAvoidScams = "Timing service typically takes 4–6 hours. Ask for an itemized quote confirming guides, tensioner, and cover gaskets are replaced together to avoid paying double labor."
        ),
        SystemProfile(
            categoryName = "Valve Train / Lifters & Tappets",
            keywords = listOf("valve", "lifter", "tappet", "rocker arm", "cam lobe", "valvetrain", "valve lash", "ticking", "hydraulic lifter"),
            standardHours = 2.5,
            basePartsCost = 90.0,
            partsRatioForCalibration = 0.30,
            difficultyLevel = "Expert",
            tipsToAvoidScams = "Check oil level and viscosity before paying for valve work. Simple clearance adjustments take ~2 hours; beware shops immediately quoting a full cylinder head rebuild."
        ),
        SystemProfile(
            categoryName = "Turbocharger / Supercharger & Boost System",
            keywords = listOf("turbo", "supercharger", "wastegate", "boost leak", "intercooler", "blow-off", "compressor wheel"),
            standardHours = 3.5,
            basePartsCost = 420.0,
            partsRatioForCalibration = 0.55,
            difficultyLevel = "Shop Only",
            tipsToAvoidScams = "Many turbo whistles are simple split boost hoses or loose clamps, not a failed turbo unit. Request a smoke pressure test before approving a full turbo replacement."
        ),
        SystemProfile(
            categoryName = "Serpentine / Drive Belt & Tensioner",
            keywords = listOf("serpentine", "drive belt", "fan belt", "belt squeal", "belt slip", "squeak", "chirp", "idler pulley", "belt tensioner"),
            standardHours = 0.8,
            basePartsCost = 45.0,
            partsRatioForCalibration = 0.35,
            difficultyLevel = "Easy",
            tipsToAvoidScams = "A serpentine belt takes under 1 hour on most engines. Ask the technician to inspect the tensioner spring and alignment before upselling accessory replacements."
        ),
        SystemProfile(
            categoryName = "Alternator / Pulley Bearing & A/C Clutch",
            keywords = listOf("alternator", "pulley bearing", "a/c compressor", "ac clutch", "compressor bearing", "accessory bearing", "whine", "growl"),
            standardHours = 1.6,
            basePartsCost = 185.0,
            partsRatioForCalibration = 0.55,
            difficultyLevel = "Moderate",
            tipsToAvoidScams = "Confirm with a mechanic's stethoscope whether only the idler/tensioner pulley is worn rather than the entire alternator or A/C compressor."
        ),
        SystemProfile(
            categoryName = "Ignition System / Spark Plugs & Coils",
            keywords = listOf("spark plug", "ignition", "misfire", "coil pack", "cylinder miss", "rough idle", "combustion", "detonation", "pinging"),
            standardHours = 1.2,
            basePartsCost = 85.0,
            partsRatioForCalibration = 0.40,
            difficultyLevel = "Moderate",
            tipsToAvoidScams = "Replacing spark plugs usually takes 1–1.5 hours on inline engines. Only replace ignition coils that show verified OBD-II misfire counts after swapping cylinders."
        ),
        SystemProfile(
            categoryName = "Exhaust Manifold / Gasket & Muffler Leak",
            keywords = listOf("exhaust", "manifold", "muffler", "catalytic", "cat rattle", "heat shield", "tailpipe", "exhaust leak", "header"),
            standardHours = 1.5,
            basePartsCost = 110.0,
            partsRatioForCalibration = 0.45,
            difficultyLevel = "Moderate",
            tipsToAvoidScams = "A rattling metallic sound under the car is frequently a $30 loose heat shield clamp rather than a failed catalytic converter. Ask to see the leak or break on the lift."
        ),
        SystemProfile(
            categoryName = "Fuel Injection / High-Pressure Fuel Pump",
            keywords = listOf("injector", "fuel pump", "fuel rail", "gdi", "direct injection", "fuel delivery"),
            standardHours = 1.8,
            basePartsCost = 190.0,
            partsRatioForCalibration = 0.50,
            difficultyLevel = "Expert",
            tipsToAvoidScams = "Modern GDI injectors naturally click loudly at idle. Verify fuel trim readings via OBD-II before approving expensive injector replacements."
        ),
        SystemProfile(
            categoryName = "Water Pump / Cooling Fan & Thermostat",
            keywords = listOf("water pump", "coolant", "cooling fan", "radiator fan", "thermostat", "overheat"),
            standardHours = 2.2,
            basePartsCost = 135.0,
            partsRatioForCalibration = 0.40,
            difficultyLevel = "Expert",
            tipsToAvoidScams = "Verify coolant weep-hole leakage or shaft play on the water pump. Ensure fresh OEM-spec coolant refill and air bleeding are included in the quoted labor."
        ),
        SystemProfile(
            categoryName = "Clutch / CVT Belt & Transmission",
            keywords = listOf("clutch", "cvt", "variator", "transmission", "flywheel", "throwout bearing", "gearbox", "torque converter"),
            standardHours = 2.5,
            basePartsCost = 160.0,
            partsRatioForCalibration = 0.45,
            difficultyLevel = "Expert",
            tipsToAvoidScams = "Scooter CVT belt service takes ~1 hour; manual clutch kits take more. Ask to inspect worn friction faces or bearing play before approving full assembly swaps."
        ),
        SystemProfile(
            categoryName = "Engine / Transmission Mounts",
            keywords = listOf("mount", "motor mount", "engine mount", "vibration", "chassis rattle", "bushing"),
            standardHours = 1.5,
            basePartsCost = 115.0,
            partsRatioForCalibration = 0.45,
            difficultyLevel = "Moderate",
            tipsToAvoidScams = "Only replace mounts that show torn rubber or collapsed hydraulic chambers during a brake-torque test."
        ),
        SystemProfile(
            categoryName = "Intake / Vacuum & PCV Leak",
            keywords = listOf("vacuum", "intake", "pcv", "hiss", "air leak", "throttle body", "maf", "air filter"),
            standardHours = 1.0,
            basePartsCost = 55.0,
            partsRatioForCalibration = 0.35,
            difficultyLevel = "Easy",
            tipsToAvoidScams = "A cracked rubber vacuum hose or PCV valve is an inexpensive fix. Request a smoke leak test so you do not pay for trial-and-error sensor swaps."
        ),
        SystemProfile(
            categoryName = "Starter Motor / Ring Gear",
            keywords = listOf("starter", "solenoid", "bendix", "cranking", "grinding on start"),
            standardHours = 1.5,
            basePartsCost = 175.0,
            partsRatioForCalibration = 0.55,
            difficultyLevel = "Moderate",
            tipsToAvoidScams = "Have the shop load-test your battery and inspect starter cable voltage drop before replacing the starter motor."
        )
    )

    private val defaultProfile = SystemProfile(
        categoryName = "General Mechanical Inspection",
        keywords = emptyList(),
        standardHours = 1.2,
        basePartsCost = 75.0,
        partsRatioForCalibration = 0.40,
        difficultyLevel = "Moderate",
        tipsToAvoidScams = "Request a written itemized estimate separating diagnostic time, parts, and labor, and ask to see any worn components removed from your vehicle."
    )

    /**
     * Simulates parts & labor costs for an engine diagnostic issue.
     * Matches real automotive systems by keywords and, when Gemini provided an explicit
     * dollar estimate range (e.g. "$180 - $350"), calibrates base parts and labor hours
     * so the simulator stays consistent with the AI report while responding to sliders.
     */
    fun simulate(
        issueName: String,
        quality: PartsQuality = PartsQuality.STANDARD,
        laborRate: Int = 110,
        aiEstimateRange: String = ""
    ): CostSimulation {
        val lower = issueName.lowercase()

        val matchedProfile = systemProfiles.firstOrNull { profile ->
            profile.keywords.any { keyword -> lower.contains(keyword) }
        } ?: defaultProfile

        val parsedAiMidpoint = parseDollarMidpoint(aiEstimateRange)
        val isHealthy = matchedProfile.standardHours == 0.0 && matchedProfile.basePartsCost == 0.0

        var hours = matchedProfile.standardHours
        var parts = matchedProfile.basePartsCost
        var calibrated = false

        if (!isHealthy && parsedAiMidpoint != null && parsedAiMidpoint >= 25.0) {
            // Calibrate base parts & book hours against Gemini's midpoint at standard $110/hr shop rate
            val baselineRate = 110.0
            val partsShare = matchedProfile.partsRatioForCalibration.coerceIn(0.25, 0.65)
            val calibratedParts = (parsedAiMidpoint * partsShare).roundToInt().toDouble()
            val calibratedLaborDollars = max(45.0, parsedAiMidpoint - calibratedParts)
            val calibratedHours = ((calibratedLaborDollars / baselineRate) * 2.0).roundToInt() / 2.0
            parts = calibratedParts
            hours = calibratedHours.coerceIn(0.5, 16.0)
            calibrated = true
        }

        return CostSimulation(
            issueName = issueName.ifBlank { matchedProfile.categoryName },
            matchedCategory = matchedProfile.categoryName,
            standardHours = hours,
            basePartsCost = parts,
            difficultyLevel = matchedProfile.difficultyLevel,
            tipsToAvoidScams = matchedProfile.tipsToAvoidScams,
            selectedQuality = quality,
            hourlyLaborRate = laborRate,
            aiReferenceRange = aiEstimateRange.trim(),
            isCalibratedToAiEstimate = calibrated
        )
    }

    internal fun parseDollarMidpoint(estimateText: String): Double? {
        if (estimateText.isBlank()) return null
        val cleaned = estimateText.replace(",", "")
        val numbers = Regex("""\$\s*(\d+(?:\.\d+)?)""")
            .findAll(cleaned)
            .mapNotNull { it.groupValues[1].toDoubleOrNull() }
            .filter { it > 0.0 && it < 50000.0 }
            .toList()

        return when {
            numbers.size >= 2 -> (numbers[0] + numbers[1]) / 2.0
            numbers.size == 1 -> numbers[0]
            else -> null
        }
    }

    fun getAllPredefinedIssues(): List<String> {
        return systemProfiles.map { it.categoryName }
    }
}
