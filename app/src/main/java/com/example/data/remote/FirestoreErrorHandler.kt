package com.example.data.remote

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

fun handleFirestoreError(exception: Throwable, operationType: OperationType, path: String?): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = try { FirebaseAuth.getInstance().currentUser } catch (_: Exception) { null }
    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

fun friendlyFirestoreMessage(error: Throwable, projectId: String = "", databaseId: String = ""): String {
    val msg = error.message.orEmpty()
    return when {
        msg.contains("Free daily read units", ignoreCase = true) || msg.contains("Quota exceeded", ignoreCase = true) -> {
            val base = "Free daily Firebase quota reached. Sync will pause until tomorrow (you will not be charged on Spark)."
            if (projectId.isNotBlank() && databaseId.isNotBlank()) {
                "$base Details: https://console.firebase.google.com/project/$projectId/firestore/databases/$databaseId/data?openUpgradeDialog=true"
            } else base
        }
        msg.contains("PERMISSION_DENIED", ignoreCase = true) ->
            "Permission denied. Make sure your verified Google email is listed in the 3-owner shop settings."
        msg.contains("UNAVAILABLE", ignoreCase = true) || msg.contains("offline", ignoreCase = true) ->
            "Offline — changes are saved safely on this phone and will sync automatically when connected."
        else -> msg.ifBlank { "Sync failed. Queued to retry automatically." }
    }
}
