package com.soloprono.motorsonar.data

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp

object FirebaseManager {
    private const val TAG = "FirebaseManager"

    fun isFirebaseInitialized(context: Context): Boolean {
        return try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            FirebaseApp.getApps(context).isNotEmpty()
        } catch (e: Exception) {
            Log.w(TAG, "Firebase not initialized: ${e.message}")
            false
        }
    }

    suspend fun fetchAiExpertInsight(context: Context, scan: EngineScan): String {
        return when (val result = GeminiDiagnosticManager.analyzeEngineScan(context, scan)) {
            is GeminiResult.Success -> result.data
            is GeminiResult.Error -> result.userFriendlyMessage
        }
    }
}
