package com.soloprono.motorsonar.data

import android.content.Context
import android.util.Base64
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.vertexai.vertexAI
import com.soloprono.motorsonar.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

sealed class GeminiResult<out T> {
    data class Success<out T>(val data: T) : GeminiResult<T>()
    data class Error(val userFriendlyMessage: String, val technicalDetail: String? = null) : GeminiResult<Nothing>()
}

data class CameraInspectionResult(
    val componentName: String,
    val conditionStatus: String, // "GOOD", "ATTENTION", "CRITICAL"
    val visualFindings: String,
    val recommendedAction: String
) {
    fun toFormattedNote(): String =
        "Visual Inspection — $componentName ($conditionStatus): $visualFindings Action: $recommendedAction"
}

object GeminiDiagnosticManager {
    private const val TAG = "GeminiDiagnosticManager"

    // Supported Gemini models with automatic failover (never deprecated 1.5/2.0/2.5 models)
    internal const val PRIMARY_MODEL = "gemini-4-hydrogen"
    internal const val FALLBACK_MODEL = "gemini-3.5-flash-lite"

    private const val PRIMARY_TIMEOUT_MS = 25_000L
    private const val FALLBACK_TIMEOUT_MS = 35_000L

    private val languageNames = mapOf(
        "en" to "English",
        "ar" to "Arabic",
        "de" to "German",
        "es" to "Spanish",
        "fr" to "French",
        "hi" to "Hindi",
        "id" to "Indonesian",
        "it" to "Italian",
        "ja" to "Japanese",
        "ko" to "Korean",
        "nl" to "Dutch",
        "pl" to "Polish",
        "pt" to "Portuguese",
        "ru" to "Russian",
        "sv" to "Swedish",
        "th" to "Thai",
        "tr" to "Turkish",
        "uk" to "Ukrainian",
        "vi" to "Vietnamese",
        "zh" to "Simplified Chinese"
    )

    internal fun languageDisplayName(langCode: String): String =
        languageNames[langCode.lowercase()] ?: "English"

    internal fun buildLanguageInstruction(langCode: String): String {
        val code = langCode.lowercase()
        val langName = languageDisplayName(code)
        return if (code == "en") {
            "Respond in plain, everyday English."
        } else {
            "Write ALL human-readable response text and JSON string values in $langName (keep JSON keys and enum values like SAFE/SCHEDULE_CHECK/STOP_DRIVING or GOOD/ATTENTION/CRITICAL strictly in English)."
        }
    }

    private fun hasConfiguredApiKey(): Boolean {
        val key = BuildConfig.GEMINI_API_KEY
        return key.isNotBlank() &&
            key != "DEFAULT_API_KEY" &&
            key != "your_api_key_here"
    }

    private fun thinkingLevelFor(modelName: String): String =
        if (modelName == FALLBACK_MODEL) "MINIMAL" else "LOW"

    /**
     * Executes a Gemini REST API call with primary -> fallback failover on transient errors or timeouts,
     * falling back to Firebase Vertex AI if configured and REST is unavailable.
     */
    internal suspend fun generateTextWithFailover(
        context: Context,
        prompt: String,
        inlineDataMimeType: String? = null,
        inlineDataBytes: ByteArray? = null,
        expectJson: Boolean = false
    ): GeminiResult<String> = withContext(Dispatchers.IO) {
        if (hasConfiguredApiKey()) {
            val apiKey = BuildConfig.GEMINI_API_KEY
            var primaryError: GeminiResult.Error? = null

            // Attempt 1: Primary model (gemini-4-hydrogen, LOW thinking)
            try {
                val res = withTimeout(PRIMARY_TIMEOUT_MS) {
                    callGeminiRest(
                        modelName = PRIMARY_MODEL,
                        apiKey = apiKey,
                        prompt = prompt,
                        inlineDataMimeType = inlineDataMimeType,
                        inlineDataBytes = inlineDataBytes,
                        expectJson = expectJson
                    )
                }
                if (res is GeminiResult.Success) return@withContext res
                if (res is GeminiResult.Error) {
                    primaryError = res
                    if (!isTransientRestError(res.technicalDetail)) {
                        return@withContext res
                    }
                    Log.w(TAG, "Primary REST model failed transiently, failing over: ${res.technicalDetail}")
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over to $FALLBACK_MODEL")
                primaryError = GeminiResult.Error(
                    "AI analysis timed out on primary model.",
                    "Timeout after ${PRIMARY_TIMEOUT_MS}ms"
                )
            } catch (e: CancellationException) {
                throw e
            }

            // Attempt 2: Fallback model (gemini-3.5-flash-lite, MINIMAL thinking)
            try {
                val fallbackRes = withTimeout(FALLBACK_TIMEOUT_MS) {
                    callGeminiRest(
                        modelName = FALLBACK_MODEL,
                        apiKey = apiKey,
                        prompt = prompt,
                        inlineDataMimeType = inlineDataMimeType,
                        inlineDataBytes = inlineDataBytes,
                        expectJson = expectJson
                    )
                }
                if (fallbackRes is GeminiResult.Success) return@withContext fallbackRes
                if (fallbackRes is GeminiResult.Error) {
                    primaryError = fallbackRes
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.e(TAG, "Fallback model timed out after ${FALLBACK_TIMEOUT_MS}ms")
                return@withContext GeminiResult.Error(
                    "AI diagnostic request timed out. Please check your connection and try again.",
                    "Primary & fallback timeouts exceeded"
                )
            } catch (e: CancellationException) {
                throw e
            }

            // If Firebase Vertex AI is initialized, try it as secondary backend before failing
            val vertexRes = tryVertexFallback(context, prompt, inlineDataMimeType, inlineDataBytes, expectJson)
            if (vertexRes is GeminiResult.Success) return@withContext vertexRes

            return@withContext primaryError ?: GeminiResult.Error(
                "AI diagnostic service could not complete the request. Please try again.",
                "REST and Vertex attempts failed"
            )
        }

        // No GEMINI_API_KEY configured: try Firebase Vertex AI if available
        val vertexRes = tryVertexFallback(context, prompt, inlineDataMimeType, inlineDataBytes, expectJson)
        if (vertexRes is GeminiResult.Success) return@withContext vertexRes

        GeminiResult.Error(
            userFriendlyMessage = "Gemini AI is not configured. Add your GEMINI_API_KEY in the AI Studio Secrets panel and rebuild to enable real AI engine and camera diagnostics.",
            technicalDetail = (vertexRes as? GeminiResult.Error)?.technicalDetail ?: "Missing GEMINI_API_KEY"
        )
    }

    private suspend fun tryVertexFallback(
        context: Context,
        prompt: String,
        inlineDataMimeType: String?,
        inlineDataBytes: ByteArray?,
        expectJson: Boolean
    ): GeminiResult<String> {
        if (!FirebaseManager.isFirebaseInitialized(context)) {
            return GeminiResult.Error("Firebase is not initialized.", "FirebaseApp unavailable")
        }
        for (modelName in listOf(PRIMARY_MODEL, FALLBACK_MODEL)) {
            try {
                val timeoutMs = if (modelName == PRIMARY_MODEL) PRIMARY_TIMEOUT_MS else FALLBACK_TIMEOUT_MS
                val text = withTimeout(timeoutMs) {
                    val model = Firebase.vertexAI.generativeModel(
                        modelName = modelName,
                        generationConfig = if (expectJson) {
                            com.google.firebase.vertexai.type.generationConfig {
                                responseMimeType = "application/json"
                                maxOutputTokens = 4096
                            }
                        } else null
                    )
                    val response = if (inlineDataMimeType != null && inlineDataBytes != null) {
                        model.generateContent(
                            com.google.firebase.vertexai.type.content {
                                inlineData(inlineDataBytes, inlineDataMimeType)
                                text(prompt)
                            }
                        )
                    } else {
                        model.generateContent(prompt)
                    }
                    response.text
                }
                if (!text.isNullOrBlank()) {
                    return GeminiResult.Success(text.trim())
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Firebase Vertex AI ($modelName) timed out")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Firebase Vertex AI ($modelName) failed: ${e.message}", e)
            }
        }
        return GeminiResult.Error(
            "Unable to reach Firebase AI backend.",
            "Vertex AI calls failed for both primary and fallback models"
        )
    }

    private fun isTransientRestError(detail: String?): Boolean {
        val msg = detail.orEmpty().lowercase()
        if ("400" in msg || "401" in msg || "403" in msg) return false
        return "429" in msg || "503" in msg || "504" in msg ||
            "timeout" in msg || "unavailable" in msg || "overloaded" in msg || "quota" in msg
    }

    private fun callGeminiRest(
        modelName: String,
        apiKey: String,
        prompt: String,
        inlineDataMimeType: String?,
        inlineDataBytes: ByteArray?,
        expectJson: Boolean
    ): GeminiResult<String> {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent?key=$apiKey")
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                connectTimeout = 15_000
                readTimeout = 25_000
                doOutput = true
            }

            val partsArray = JSONArray().apply {
                put(JSONObject().apply { put("text", prompt) })
                if (inlineDataMimeType != null && inlineDataBytes != null) {
                    val base64Data = Base64.encodeToString(inlineDataBytes, Base64.NO_WRAP)
                    put(JSONObject().apply {
                        put("inlineData", JSONObject().apply {
                            put("mimeType", inlineDataMimeType)
                            put("data", base64Data)
                        })
                    })
                }
            }

            val generationConfigObj = JSONObject().apply {
                if (expectJson) {
                    put("responseMimeType", "application/json")
                    put("maxOutputTokens", 4096)
                }
                put("thinkingConfig", JSONObject().apply {
                    put("thinkingLevel", thinkingLevelFor(modelName))
                })
            }

            val jsonPayload = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", partsArray)
                    })
                })
                put("generationConfig", generationConfigObj)
            }

            OutputStreamWriter(connection.outputStream).use { writer ->
                writer.write(jsonPayload.toString())
                writer.flush()
            }

            val responseCode = connection.responseCode
            if (responseCode == HttpURLConnection.HTTP_OK) {
                val responseString = connection.inputStream.bufferedReader().use { it.readText() }
                val responseJson = JSONObject(responseString)
                val candidates = responseJson.optJSONArray("candidates")
                val firstCandidate = candidates?.optJSONObject(0)
                val content = firstCandidate?.optJSONObject("content")
                val parts = content?.optJSONArray("parts")
                val textBuilder = StringBuilder()
                if (parts != null) {
                    for (i in 0 until parts.length()) {
                        val partObj = parts.optJSONObject(i)
                        if (partObj != null && !partObj.optBoolean("thought", false)) {
                            textBuilder.append(partObj.optString("text", ""))
                        }
                    }
                }
                val text = textBuilder.toString().trim()
                if (text.isNotBlank()) {
                    GeminiResult.Success(text)
                } else {
                    GeminiResult.Error("Gemini returned an empty response. Please try again.")
                }
            } else {
                val errorString = connection.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $responseCode"
                Log.e(TAG, "Gemini REST API Error ($modelName, HTTP $responseCode): $errorString")
                val friendly = when (responseCode) {
                    401, 403 -> "Gemini API key was rejected (HTTP $responseCode). Verify your GEMINI_API_KEY in AI Studio Secrets."
                    429 -> "Gemini API rate limit reached. Please wait a moment and try again."
                    else -> "AI Diagnostic service returned HTTP $responseCode."
                }
                GeminiResult.Error(
                    userFriendlyMessage = friendly,
                    technicalDetail = "HTTP $responseCode: $errorString"
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Gemini REST API exception ($modelName): ${e.message}", e)
            GeminiResult.Error(
                userFriendlyMessage = "Unable to reach Gemini AI. Check your internet connection and try again.",
                technicalDetail = e.localizedMessage
            )
        } finally {
            connection?.disconnect()
        }
    }

    private fun extractRawJson(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("```")) {
            trimmed
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        } else {
            trimmed
        }
    }

    /**
     * Generates a deep mechanic explanation for an existing EngineScan.
     */
    suspend fun analyzeEngineScan(
        context: Context,
        scan: EngineScan,
        languageCode: String = TranslationManager.selectedLanguage.value
    ): GeminiResult<String> {
        val langInstruction = buildLanguageInstruction(languageCode)
        val prompt = """
            You are an expert master automotive diagnostic mechanic and acoustic engineer.
            $langInstruction
            Analyze the following vehicle engine sound report:
            - Vehicle: ${scan.vehicleName} (${scan.vehicleType})
            - Operating Condition Tag: ${scan.customTag.ifBlank { "Not specified" }}
            - Driver Notes: ${scan.userNotes.ifBlank { "None" }}
            - Health Score: ${scan.healthScore}/100
            - Issue Detected: ${scan.issueName}
            - Issue Description: ${scan.issueDescription}
            - Urgency: ${scan.urgency}
            - Estimated Repair Cost: ${scan.repairCostEstimate}
            - Mechanic Phrasing: ${scan.mechanicPhrase}
            - Measured Audio Telemetry: ${scan.rawAudioAnalysisSummary}

            Provide a clear, professional diagnostic breakdown in 2-3 concise paragraphs covering:
            1. Likely mechanical root cause based on the acoustic frequency and energy signature.
            2. Step-by-step physical checks the owner or mechanic should perform first.
            3. Fair pricing guidance and how to avoid unnecessary upsells at a repair shop.
        """.trimIndent()

        return generateTextWithFailover(context = context, prompt = prompt, expectJson = false)
    }

    /**
     * Sends a real recorded audio clip (WAV or M4A) plus measured DSP telemetry to Gemini multimodal AI
     * and returns a structured EngineScan. Never substitutes mock or random placeholder faults on failure.
     */
    internal fun buildAudioDiagnosticPrompt(
        vehicleDetails: String,
        customTag: String,
        userNotes: String,
        dspSummary: String,
        sensitivity: String,
        languageCode: String,
        baselineScan: EngineScan? = null
    ): String {
        val sensitivityInstruction = when (sensitivity) {
            "High" -> "Use HIGH diagnostic sensitivity: report even subtle early-stage ticking, belt slip, bearing whine, or irregular idle rhythms."
            "Low" -> "Use LOW diagnostic sensitivity: flag only clear, pronounced mechanical faults and ignore minor ambient noise."
            else -> "Use STANDARD diagnostic sensitivity: balance precision and recall for real-world garage/driveway recordings."
        }
        val langInstruction = buildLanguageInstruction(languageCode)
        val baselineSection = if (baselineScan != null) {
            """
            - Saved Healthy Reference Baseline for this Vehicle:
              * Baseline Health Score: ${baselineScan.healthScore}/100
              * Baseline Issue Label: ${baselineScan.issueName}
              * Baseline Audio Telemetry: ${baselineScan.rawAudioAnalysisSummary.ifBlank { "Not recorded" }}
              Compare the new recording directly against this baseline when judging acoustic drift, loudness change, RPM shift, or emerging wear.
            """.trimIndent()
        } else {
            "- Saved Healthy Reference Baseline: None saved yet for this vehicle."
        }

        return """
            You are a friendly, trustworthy master automotive mechanic explaining engine health in plain, everyday language.
            $langInstruction
            Listen carefully to the attached engine audio recording and evaluate it together with the telemetry below:
            - Vehicle: $vehicleDetails
            - Operating Condition: ${customTag.ifBlank { "Normal idle" }}
            - Driver Notes: ${userNotes.ifBlank { "None provided" }}
            - Measured Audio Telemetry: ${dspSummary.ifBlank { "Raw audio capture" }}
            - Sensitivity Mode: $sensitivityInstruction
            $baselineSection

            If the audio contains mostly silence, voice, or non-engine background noise instead of an engine, state that clearly in issueName/issueDescription with urgency "SCHEDULE_CHECK" and advise re-recording closer to the engine.

            Return ONLY a raw JSON object matching this exact schema:
            {
              "healthScore": integer between 0 and 100,
              "issueName": "concise name of the detected acoustic signature or healthy idle summary",
              "issueDescription": "detailed explanation grounded in what you actually hear in the clip (mentioning changes vs baseline if provided)",
              "urgency": "exactly one of SAFE, SCHEDULE_CHECK, STOP_DRIVING",
              "repairCostEstimate": "realistic USD repair range like '${'$'}0' or '${'$'}80 - ${'$'}180'",
              "mechanicPhrase": "precise technical phrase to tell a shop service advisor",
              "mechanicRecommendation": "actionable inspection and maintenance next steps"
            }
        """.trimIndent()
    }

    suspend fun analyzeRecordedAudio(
        context: Context,
        audioFile: File,
        vehicleName: String,
        vehicleType: String,
        vehicleYear: Int = 0,
        vehicleOdometer: Int = 0,
        distanceUnit: String = "km",
        dspSummary: String = "",
        customTag: String = "",
        userNotes: String = "",
        sensitivity: String = "Standard",
        isBaseline: Boolean = false,
        languageCode: String = TranslationManager.selectedLanguage.value,
        baselineScan: EngineScan? = null
    ): GeminiResult<EngineScan> = withContext(Dispatchers.IO) {
        if (!audioFile.exists() || audioFile.length() == 0L) {
            return@withContext GeminiResult.Error(
                userFriendlyMessage = "Recorded audio file is missing or empty. Please record again.",
                technicalDetail = "Audio file missing: ${audioFile.absolutePath}"
            )
        }
        // Enforce 20MB multimodal inline payload limit
        if (audioFile.length() > 18 * 1024 * 1024L) {
            return@withContext GeminiResult.Error(
                userFriendlyMessage = "Audio clip is too large for analysis. Please record a shorter clip (10-15 seconds).",
                technicalDetail = "Audio size ${audioFile.length()} exceeds limit"
            )
        }

        val mimeType = when (audioFile.extension.lowercase()) {
            "wav" -> "audio/wav"
            "m4a", "mp4" -> "audio/mp4"
            "3gp" -> "audio/3gpp"
            else -> "audio/wav"
        }

        val vehicleDetails = buildString {
            if (vehicleYear > 0) append("$vehicleYear ")
            append("$vehicleName ($vehicleType)")
            if (vehicleOdometer > 0) append(" — Odometer: $vehicleOdometer $distanceUnit")
        }

        val promptText = buildAudioDiagnosticPrompt(
            vehicleDetails = vehicleDetails,
            customTag = customTag,
            userNotes = userNotes,
            dspSummary = dspSummary,
            sensitivity = sensitivity,
            languageCode = languageCode,
            baselineScan = baselineScan
        )

        val bytes = try {
            audioFile.readBytes()
        } catch (e: Exception) {
            Log.e(TAG, "Failed reading recorded audio file", e)
            return@withContext GeminiResult.Error(
                userFriendlyMessage = "Could not read the recorded audio file.",
                technicalDetail = e.localizedMessage
            )
        }

        when (val aiResult = generateTextWithFailover(
            context = context,
            prompt = promptText,
            inlineDataMimeType = mimeType,
            inlineDataBytes = bytes,
            expectJson = true
        )) {
            is GeminiResult.Error -> aiResult
            is GeminiResult.Success -> {
                try {
                    val parsed = JSONObject(extractRawJson(aiResult.data))
                    val rawUrgency = parsed.optString("urgency", "SCHEDULE_CHECK").uppercase()
                    val normalizedUrgency = when (rawUrgency) {
                        "SAFE", "SCHEDULE_CHECK", "STOP_DRIVING" -> rawUrgency
                        else -> "SCHEDULE_CHECK"
                    }
                    val healthScore = parsed.optInt("healthScore", 80).coerceIn(0, 100)
                    val issueName = parsed.optString("issueName", "Acoustic Inspection Complete")
                    val issueDescription = parsed.optString("issueDescription", "")
                    val repairCostEstimate = parsed.optString("repairCostEstimate", "$0")
                    val mechanicPhrase = parsed.optString("mechanicPhrase", issueName)
                    val mechanicRecommendation = parsed.optString("mechanicRecommendation", "")

                    val scan = EngineScan(
                        vehicleName = vehicleName,
                        vehicleType = vehicleType,
                        healthScore = healthScore,
                        isBaseline = isBaseline,
                        issueName = issueName,
                        issueDescription = issueDescription,
                        urgency = normalizedUrgency,
                        repairCostEstimate = repairCostEstimate,
                        mechanicPhrase = mechanicPhrase,
                        mechanicRecommendation = mechanicRecommendation,
                        audioFilePath = audioFile.absolutePath,
                        symptomNotes = "Gemini AI multimodal acoustic analysis ($sensitivity sensitivity)",
                        rawAudioAnalysisSummary = dspSummary.ifBlank { "Gemini AI Audio Analysis | Health: $healthScore/100" },
                        customTag = customTag,
                        userNotes = userNotes
                    )
                    GeminiResult.Success(scan)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to parse Gemini audio JSON response: ${aiResult.data}", e)
                    GeminiResult.Error(
                        userFriendlyMessage = "Received an unexpected response format from Gemini AI. Please try scanning again.",
                        technicalDetail = e.localizedMessage
                    )
                }
            }
        }
    }

    /**
     * Analyzes a real captured JPEG photo of an engine bay component using Gemini Vision.
     */
    suspend fun analyzeEnginePhoto(
        context: Context,
        jpegBytes: ByteArray,
        vehicleName: String,
        vehicleType: String,
        languageCode: String = TranslationManager.selectedLanguage.value
    ): GeminiResult<CameraInspectionResult> = withContext(Dispatchers.IO) {
        if (jpegBytes.isEmpty()) {
            return@withContext GeminiResult.Error("Captured image was empty. Please try again.")
        }

        val langInstruction = buildLanguageInstruction(languageCode)
        val promptText = """
            You are a certified automotive technician performing a visual engine bay inspection for a $vehicleName ($vehicleType).
            $langInstruction
            Inspect the attached photograph carefully. Identify the visible engine component(s) (e.g., serpentine belt, alternator pulley, valve cover gasket, battery terminals, coolant hoses, air intake, brake fluid reservoir, or note if the photo is not an engine bay).
            Look for concrete visual signs of wear: belt cracking/fraying, oil seepage/leaks, coolant crust/residue, corroded terminals, loose clamps, or clean normal condition.

            Return ONLY a raw JSON object with this exact schema:
            {
              "componentName": "name of the primary component visible in the photo",
              "conditionStatus": "exactly one of GOOD, ATTENTION, CRITICAL",
              "visualFindings": "1-2 concise sentences describing exactly what is visible in the photo",
              "recommendedAction": "1 clear next step for the vehicle owner"
            }
        """.trimIndent()

        when (val aiResult = generateTextWithFailover(
            context = context,
            prompt = promptText,
            inlineDataMimeType = "image/jpeg",
            inlineDataBytes = jpegBytes,
            expectJson = true
        )) {
            is GeminiResult.Error -> aiResult
            is GeminiResult.Success -> {
                try {
                    val parsed = JSONObject(extractRawJson(aiResult.data))
                    val status = parsed.optString("conditionStatus", "ATTENTION").uppercase().let {
                        if (it in listOf("GOOD", "ATTENTION", "CRITICAL")) it else "ATTENTION"
                    }
                    GeminiResult.Success(
                        CameraInspectionResult(
                            componentName = parsed.optString("componentName", "Engine Component"),
                            conditionStatus = status,
                            visualFindings = parsed.optString("visualFindings", "Inspection complete."),
                            recommendedAction = parsed.optString("recommendedAction", "Monitor component during routine maintenance.")
                        )
                    )
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to parse Gemini vision JSON response: ${aiResult.data}", e)
                    GeminiResult.Error(
                        userFriendlyMessage = "Could not parse visual inspection response. Please retake the photo.",
                        technicalDetail = e.localizedMessage
                    )
                }
            }
        }
    }
}
