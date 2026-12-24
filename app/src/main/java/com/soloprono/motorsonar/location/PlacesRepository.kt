package com.soloprono.motorsonar.location

import android.util.Log
import com.soloprono.motorsonar.BuildConfig
import com.soloprono.motorsonar.data.GeminiDiagnosticManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class MechanicShop(
    val id: String,
    val name: String,
    val rating: Float,
    val reviewCount: Int,
    val address: String,
    val distanceKm: Float?,
    val phone: String,
    val isOpenNow: Boolean?,
    val specialty: String,
    val latitude: Double,
    val longitude: Double,
    val googleMapsUri: String? = null
)

enum class MechanicDataSource {
    GEMINI_MAPS_GROUNDING,
    OPENSTREETMAP
}

data class GroundingSource(
    val title: String,
    val uri: String
)

sealed class PlacesSearchResult {
    data class Success(
        val shops: List<MechanicShop>,
        val source: MechanicDataSource,
        val groundingSources: List<GroundingSource> = emptyList()
    ) : PlacesSearchResult()

    data class Error(val message: String) : PlacesSearchResult()
}

/**
 * Keyless-for-Places hybrid mechanic search:
 * 1) Primary: Gemini API with Google Maps Grounding (reuses existing GEMINI_API_KEY) for live
 *    ratings, review counts, open/closed status, phone numbers, and verified Google Maps links.
 * 2) Automatic Fallback: OpenStreetMap Overpass API / Nominatim (100% free, zero API keys)
 *    whenever GEMINI_API_KEY is unset or Maps grounding is unavailable.
 */
object PlacesRepository {
    private const val TAG = "PlacesRepository"
    private const val OSM_USER_AGENT = "MotorSonar-Android/1.2 (Automotive Acoustic Diagnostics)"
    private val OVERPASS_ENDPOINTS = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter"
    )

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    private fun isGeminiKeyConfigured(): Boolean {
        val key = BuildConfig.GEMINI_API_KEY
        return key.isNotBlank() &&
            key != "DEFAULT_API_KEY" &&
            key != "your_api_key_here"
    }

    suspend fun searchNearbyMechanics(
        query: String,
        latitude: Double?,
        longitude: Double?,
        radiusMeters: Int = 15_000
    ): PlacesSearchResult = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim().ifBlank { "auto repair mechanic engine diagnostics" }
        var lastError: String? = null

        // 1. Primary: Gemini API with Google Maps Grounding (reuses GEMINI_API_KEY)
        if (isGeminiKeyConfigured()) {
            when (val geminiResult = searchViaGeminiMapsGrounding(cleanQuery, latitude, longitude)) {
                is PlacesSearchResult.Success -> {
                    if (geminiResult.shops.isNotEmpty()) {
                        return@withContext geminiResult
                    }
                }
                is PlacesSearchResult.Error -> {
                    lastError = geminiResult.message
                    Log.w(TAG, "Gemini Maps Grounding fallback triggered: ${geminiResult.message}")
                }
            }
        }

        // 2. Automatic Keyless Fallback: OpenStreetMap Overpass / Nominatim
        when (val osmResult = searchViaOpenStreetMap(cleanQuery, latitude, longitude, radiusMeters)) {
            is PlacesSearchResult.Success -> osmResult
            is PlacesSearchResult.Error -> {
                val combined = lastError?.let {
                    "${osmResult.message} ($it)"
                } ?: osmResult.message
                PlacesSearchResult.Error(combined)
            }
        }
    }

    private fun searchViaGeminiMapsGrounding(
        query: String,
        latitude: Double?,
        longitude: Double?
    ): PlacesSearchResult {
        val apiKey = BuildConfig.GEMINI_API_KEY
        val locationHint = if (latitude != null && longitude != null) {
            "near GPS coordinates (${String.format(Locale.US, "%.5f", latitude)}, ${String.format(Locale.US, "%.5f", longitude)}) within 15 km"
        } else {
            "matching this search query"
        }

        val prompt = """
            Find up to 12 real, currently operating auto repair shops or mechanics $locationHint for the search: "$query".
            Use real Google Maps data. Do not invent fake shops.
            Return ONLY a JSON array inside a ```json code block with this exact schema for each shop:
            [
              {
                "name": "Exact business name",
                "rating": 4.7,
                "reviewCount": 145,
                "address": "Full street address",
                "phone": "Local phone number or empty string",
                "isOpenNow": true,
                "specialty": "Short specialty (e.g. Engine & Transmission Repair)",
                "latitude": 37.7749,
                "longitude": -122.4194,
                "distanceKm": 2.4,
                "googleMapsUri": "https://maps.google.com/?cid=... or empty string"
              }
            ]
            Use null for isOpenNow if opening hours are unknown, 0 for rating/reviewCount if unavailable, and 0.0 for unknown coordinates.
        """.trimIndent()

        val attempts = listOf(
            Pair(GeminiDiagnosticManager.PRIMARY_MODEL, "googleMaps"),
            Pair(GeminiDiagnosticManager.FALLBACK_MODEL, "googleMaps"),
            Pair(GeminiDiagnosticManager.FALLBACK_MODEL, "googleSearch")
        )

        var lastErrorMsg = "Could not load nearby mechanics via Gemini Maps."
        for ((modelName, toolKey) in attempts) {
            try {
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent?key=$apiKey"
                val payload = JSONObject().apply {
                    put(
                        "contents",
                        JSONArray().put(
                            JSONObject().put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", prompt))
                            )
                        )
                    )
                    put(
                        "tools",
                        JSONArray().put(JSONObject().put(toolKey, JSONObject()))
                    )
                    if (toolKey == "googleMaps" && latitude != null && longitude != null) {
                        put(
                            "toolConfig",
                            JSONObject().put(
                                "retrievalConfig",
                                JSONObject().put(
                                    "latLng",
                                    JSONObject()
                                        .put("latitude", latitude)
                                        .put("longitude", longitude)
                                )
                            )
                        )
                    }
                }

                val requestBody = payload.toString()
                    .toRequestBody("application/json; charset=utf-8".toMediaType())

                val request = Request.Builder()
                    .url(url)
                    .post(requestBody)
                    .build()

                client.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        Log.w(TAG, "Gemini $modelName ($toolKey) HTTP ${response.code}: ${bodyStr.take(300)}")
                        lastErrorMsg = "Gemini Maps HTTP ${response.code}"
                        // Continue to next model/tool attempt
                        return@use
                    }

                    val parsed = parseGeminiGroundedResponse(bodyStr, latitude, longitude)
                    if (parsed != null && parsed.shops.isNotEmpty()) {
                        return parsed
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Gemini $modelName ($toolKey) failed: ${e.message}")
                lastErrorMsg = e.localizedMessage ?: lastErrorMsg
            }
        }

        return PlacesSearchResult.Error(lastErrorMsg)
    }

    private fun parseGeminiGroundedResponse(
        bodyStr: String,
        userLat: Double?,
        userLng: Double?
    ): PlacesSearchResult.Success? {
        val root = JSONObject(bodyStr)
        val candidate = root.optJSONArray("candidates")?.optJSONObject(0) ?: return null

        // 1. Extract verified Google Maps / Web grounding sources for attribution & URI matching
        val groundingSources = mutableListOf<GroundingSource>()
        val groundingMeta = candidate.optJSONObject("groundingMetadata")
        val chunks = groundingMeta?.optJSONArray("groundingChunks")
        if (chunks != null) {
            val seenUris = mutableSetOf<String>()
            for (i in 0 until chunks.length()) {
                val chunk = chunks.optJSONObject(i) ?: continue
                val mapsObj = chunk.optJSONObject("maps")
                if (mapsObj != null) {
                    val uri = mapsObj.optString("uri", "").trim()
                    val title = mapsObj.optString("title", "").trim().ifBlank { "Google Maps" }
                    if (uri.isNotBlank() && seenUris.add(uri)) {
                        groundingSources.add(GroundingSource(title = title, uri = uri))
                    }
                } else {
                    val webObj = chunk.optJSONObject("web")
                    if (webObj != null) {
                        val uri = webObj.optString("uri", "").trim()
                        val title = webObj.optString("title", "").trim().ifBlank { "Source" }
                        if (uri.isNotBlank() && seenUris.add(uri)) {
                            groundingSources.add(GroundingSource(title = title, uri = uri))
                        }
                    }
                }
            }
        }

        // 2. Concatenate text parts
        val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
        val fullTextBuilder = StringBuilder()
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val text = parts.optJSONObject(i)?.optString("text").orEmpty()
                if (text.isNotBlank()) fullTextBuilder.append(text).append('\n')
            }
        }
        val rawText = fullTextBuilder.toString().trim()

        val shops = mutableListOf<MechanicShop>()
        val jsonArrayStr = extractJsonArray(rawText)
        if (jsonArrayStr != null) {
            try {
                val arr = JSONArray(jsonArrayStr)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = obj.optString("name", "").trim()
                    if (name.isBlank()) continue

                    val address = obj.optString("address", "").trim()
                    val phone = obj.optString("phone", "").trim()
                    val specialty = obj.optString("specialty", "").trim()
                        .ifBlank { "Auto Repair & Diagnostics" }
                    val rating = obj.optDouble("rating", 0.0).toFloat().coerceIn(0f, 5f)
                    val reviewCount = obj.optInt("reviewCount", 0).coerceAtLeast(0)
                    val isOpenNow = if (obj.has("isOpenNow") && !obj.isNull("isOpenNow")) {
                        obj.optBoolean("isOpenNow")
                    } else {
                        null
                    }
                    val lat = obj.optDouble("latitude", 0.0)
                    val lng = obj.optDouble("longitude", 0.0)
                    val modelDistance = obj.optDouble("distanceKm", -1.0)
                    val distanceKm = when {
                        userLat != null && userLng != null && (lat != 0.0 || lng != 0.0) ->
                            haversineDistanceKm(userLat, userLng, lat, lng)
                        modelDistance > 0.0 -> modelDistance.toFloat()
                        else -> null
                    }

                    val matchedGroundingUri = findMatchingGroundingUri(name, groundingSources)
                    val rawUri = obj.optString("googleMapsUri", "").trim().ifBlank { null }
                    val finalMapsUri = matchedGroundingUri ?: rawUri

                    shops.add(
                        MechanicShop(
                            id = "gm_${i}_${name.lowercase(Locale.US).hashCode()}",
                            name = name,
                            rating = rating,
                            reviewCount = reviewCount,
                            address = address,
                            distanceKm = distanceKm,
                            phone = phone,
                            isOpenNow = isOpenNow,
                            specialty = specialty,
                            latitude = lat,
                            longitude = lng,
                            googleMapsUri = finalMapsUri
                        )
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to parse JSON array from Gemini grounded response: ${e.message}")
            }
        }

        // 3. If JSON failed to parse but Maps grounding chunks were returned, build real entries from them
        if (shops.isEmpty() && groundingSources.isNotEmpty()) {
            groundingSources.forEachIndexed { index, src ->
                if (src.uri.contains("google.com/maps", ignoreCase = true) ||
                    src.uri.contains("maps.app.goo.gl", ignoreCase = true)
                ) {
                    shops.add(
                        MechanicShop(
                            id = "gchunk_$index",
                            name = src.title,
                            rating = 0f,
                            reviewCount = 0,
                            address = "",
                            distanceKm = null,
                            phone = "",
                            isOpenNow = null,
                            specialty = "Auto Repair & Diagnostics",
                            latitude = 0.0,
                            longitude = 0.0,
                            googleMapsUri = src.uri
                        )
                    )
                }
            }
        }

        val sorted = sortShops(shops, userLat != null && userLng != null)
        return PlacesSearchResult.Success(
            shops = sorted,
            source = MechanicDataSource.GEMINI_MAPS_GROUNDING,
            groundingSources = groundingSources
        )
    }

    private fun searchViaOpenStreetMap(
        query: String,
        latitude: Double?,
        longitude: Double?,
        radiusMeters: Int
    ): PlacesSearchResult {
        return if (latitude != null && longitude != null) {
            searchOverpassNearby(query, latitude, longitude, radiusMeters)
        } else {
            searchNominatimText(query)
        }
    }

    private fun searchOverpassNearby(
        query: String,
        latitude: Double,
        longitude: Double,
        radiusMeters: Int
    ): PlacesSearchResult {
        val latStr = String.format(Locale.US, "%.6f", latitude)
        val lngStr = String.format(Locale.US, "%.6f", longitude)
        val overpassQuery = """
            [out:json][timeout:15];
            (
              node["shop"="car_repair"](around:$radiusMeters,$latStr,$lngStr);
              way["shop"="car_repair"](around:$radiusMeters,$latStr,$lngStr);
              node["craft"="mechanic"](around:$radiusMeters,$latStr,$lngStr);
              way["craft"="mechanic"](around:$radiusMeters,$latStr,$lngStr);
              node["amenity"="car_repair"](around:$radiusMeters,$latStr,$lngStr);
              way["amenity"="car_repair"](around:$radiusMeters,$latStr,$lngStr);
            );
            out center 25;
        """.trimIndent()

        var lastErr = "Unable to connect to OpenStreetMap Overpass."
        for (endpoint in OVERPASS_ENDPOINTS) {
            try {
                val formBody = FormBody.Builder()
                    .add("data", overpassQuery)
                    .build()

                val request = Request.Builder()
                    .url(endpoint)
                    .header("User-Agent", OSM_USER_AGENT)
                    .post(formBody)
                    .build()

                client.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        lastErr = "OpenStreetMap mirror returned HTTP ${response.code}"
                        Log.w(TAG, "Overpass $endpoint HTTP ${response.code}")
                        return@use
                    }

                    val root = JSONObject(bodyStr)
                    val elements = root.optJSONArray("elements") ?: JSONArray()
                    val shops = mutableListOf<MechanicShop>()
                    val seenKeys = mutableSetOf<String>()

                    for (i in 0 until elements.length()) {
                        val el = elements.optJSONObject(i) ?: continue
                        val tags = el.optJSONObject("tags") ?: continue
                        val name = tags.optString("name", "").trim()
                            .ifBlank { tags.optString("brand", "").trim() }
                        if (name.isBlank()) continue

                        val center = el.optJSONObject("center")
                        val lat = if (el.has("lat")) el.optDouble("lat", 0.0) else center?.optDouble("lat", 0.0) ?: 0.0
                        val lng = if (el.has("lon")) el.optDouble("lon", 0.0) else center?.optDouble("lon", 0.0) ?: 0.0
                        if (lat == 0.0 && lng == 0.0) continue

                        val dedupeKey = "${name.lowercase(Locale.US)}_${(lat * 1000).toInt()}_${(lng * 1000).toInt()}"
                        if (!seenKeys.add(dedupeKey)) continue

                        val address = formatOsmAddress(tags)
                        val phone = tags.optString("phone", "").trim()
                            .ifBlank { tags.optString("contact:phone", "").trim() }
                            .ifBlank { tags.optString("mobile", "").trim() }
                        val openingHours = tags.optString("opening_hours", "").trim()
                        val isOpenNow = if (openingHours.equals("24/7", ignoreCase = true)) true else null
                        val specialty = deriveOsmSpecialty(tags)
                        val distanceKm = haversineDistanceKm(latitude, longitude, lat, lng)

                        shops.add(
                            MechanicShop(
                                id = "osm_${el.optLong("id", i.toLong())}",
                                name = name,
                                rating = 0f,
                                reviewCount = 0,
                                address = address,
                                distanceKm = distanceKm,
                                phone = phone,
                                isOpenNow = isOpenNow,
                                specialty = specialty,
                                latitude = lat,
                                longitude = lng,
                                googleMapsUri = null
                            )
                        )
                    }

                    val keywords = extractCustomKeywords(query)
                    val sorted = shops.sortedWith(
                        compareByDescending<MechanicShop> { shop ->
                            keywords.any { kw ->
                                shop.name.contains(kw, ignoreCase = true) ||
                                    shop.specialty.contains(kw, ignoreCase = true)
                            }
                        }.thenBy { it.distanceKm ?: Float.MAX_VALUE }
                    )

                    return PlacesSearchResult.Success(
                        shops = sorted,
                        source = MechanicDataSource.OPENSTREETMAP
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "Overpass $endpoint failed: ${e.message}")
                lastErr = e.localizedMessage ?: lastErr
            }
        }

        return PlacesSearchResult.Error(lastErr)
    }

    private fun searchNominatimText(query: String): PlacesSearchResult {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://nominatim.openstreetmap.org/search?format=json&addressdetails=1&extratags=1&limit=15&q=$encoded"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", OSM_USER_AGENT)
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return PlacesSearchResult.Error("OpenStreetMap search failed (HTTP ${response.code}).")
                }

                val arr = JSONArray(bodyStr)
                val shops = mutableListOf<MechanicShop>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val displayName = obj.optString("display_name", "").trim()
                    val name = obj.optString("name", "").trim()
                        .ifBlank { displayName.substringBefore(",").trim() }
                    if (name.isBlank()) continue

                    val lat = obj.optString("lat", "0").toDoubleOrNull() ?: 0.0
                    val lng = obj.optString("lon", "0").toDoubleOrNull() ?: 0.0
                    val extraTags = obj.optJSONObject("extratags")
                    val phone = extraTags?.optString("phone", "")?.trim().orEmpty()
                        .ifBlank { extraTags?.optString("contact:phone", "")?.trim().orEmpty() }

                    shops.add(
                        MechanicShop(
                            id = "nom_${obj.optLong("place_id", i.toLong())}",
                            name = name,
                            rating = 0f,
                            reviewCount = 0,
                            address = displayName,
                            distanceKm = null,
                            phone = phone,
                            isOpenNow = null,
                            specialty = "Auto Repair & Mechanic",
                            latitude = lat,
                            longitude = lng,
                            googleMapsUri = null
                        )
                    )
                }

                PlacesSearchResult.Success(
                    shops = shops,
                    source = MechanicDataSource.OPENSTREETMAP
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Nominatim search failed", e)
            PlacesSearchResult.Error(
                e.localizedMessage ?: "Unable to connect to nearby shop search. Check your internet connection."
            )
        }
    }

    private fun formatOsmAddress(tags: JSONObject): String {
        val house = tags.optString("addr:housenumber", "").trim()
        val street = tags.optString("addr:street", "").trim()
        val city = tags.optString("addr:city", "").trim()
            .ifBlank { tags.optString("addr:suburb", "").trim() }
        val postcode = tags.optString("addr:postcode", "").trim()

        val streetLine = listOf(house, street).filter { it.isNotBlank() }.joinToString(" ")
        val parts = listOf(streetLine, city, postcode).filter { it.isNotBlank() }
        return if (parts.isNotEmpty()) parts.joinToString(", ") else ""
    }

    private fun deriveOsmSpecialty(tags: JSONObject): String {
        val specialties = mutableListOf<String>()
        if (tags.optString("service:vehicle:engine") == "yes") specialties.add("Engine Repair")
        if (tags.optString("service:vehicle:diagnostics") == "yes") specialties.add("Diagnostics")
        if (tags.optString("service:vehicle:transmission") == "yes") specialties.add("Transmission")
        if (tags.optString("service:vehicle:electrical") == "yes") specialties.add("Auto Electrical")
        if (tags.optString("service:vehicle:brakes") == "yes") specialties.add("Brakes")
        val brand = tags.optString("brand", "").trim()
        if (specialties.isNotEmpty()) return specialties.take(2).joinToString(" · ")
        if (brand.isNotBlank()) return "$brand Service & Repair"
        return "Auto Repair & Mechanic"
    }

    private fun extractCustomKeywords(query: String): List<String> {
        val generic = setOf("auto", "car", "repair", "mechanic", "shop", "engine", "diagnostics", "near", "me")
        return query.lowercase(Locale.US)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 && it !in generic }
    }

    private fun findMatchingGroundingUri(shopName: String, sources: List<GroundingSource>): String? {
        val normShop = shopName.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
        if (normShop.isBlank()) return null
        return sources.firstOrNull { src ->
            val normSrc = src.title.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
            normSrc.isNotBlank() && (normSrc.contains(normShop) || normShop.contains(normSrc))
        }?.uri
    }

    private fun extractJsonArray(raw: String): String? {
        val cleaned = raw
            .replace(Regex("```json\\s*", RegexOption.IGNORE_CASE), "")
            .replace("```", "")
            .trim()
        val start = cleaned.indexOf('[')
        val end = cleaned.lastIndexOf(']')
        return if (start >= 0 && end > start) cleaned.substring(start, end + 1) else null
    }

    private fun sortShops(shops: List<MechanicShop>, hasGps: Boolean): List<MechanicShop> {
        return if (hasGps) {
            shops.sortedWith(
                compareBy<MechanicShop> { it.distanceKm ?: Float.MAX_VALUE }
                    .thenByDescending { it.rating }
            )
        } else {
            shops.sortedByDescending { it.rating }
        }
    }

    private fun haversineDistanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return (r * c).toFloat()
    }
}
