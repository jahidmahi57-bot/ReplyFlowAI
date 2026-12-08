package com.example.auth

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.json.JSONObject

object FirebaseRuntimeConfig {
    private const val TAG = "FirebaseRuntimeCfg"
    private const val PREFS_NAME = "replyflow_firebase_runtime"
    private const val KEY_PROJECT_ID = "project_id"
    private const val KEY_PROJECT_NUMBER = "project_number"
    private const val KEY_STORAGE_BUCKET = "storage_bucket"
    private const val KEY_APP_ID = "mobilesdk_app_id"
    private const val KEY_API_KEY = "api_key"
    private const val KEY_WEB_CLIENT_ID = "web_client_id"

    fun ensureInitialized(context: Context): Boolean {
        val appContext = context.applicationContext
        if (FirebaseApp.getApps(appContext).isNotEmpty()) {
            return true
        }
        val builtInOk = runCatching {
            FirebaseApp.initializeApp(appContext) != null
        }.getOrDefault(false)
        if (builtInOk || FirebaseApp.getApps(appContext).isNotEmpty()) {
            return true
        }

        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val projectId = prefs.getString(KEY_PROJECT_ID, null).orEmpty()
        val appId = prefs.getString(KEY_APP_ID, null).orEmpty()
        val apiKey = prefs.getString(KEY_API_KEY, null).orEmpty()
        if (projectId.isBlank() || appId.isBlank() || apiKey.isBlank()) {
            return false
        }

        return runCatching {
            val builder = FirebaseOptions.Builder()
                .setProjectId(projectId)
                .setApplicationId(appId)
                .setApiKey(apiKey)
            val senderId = prefs.getString(KEY_PROJECT_NUMBER, null).orEmpty()
            if (senderId.isNotBlank()) {
                builder.setGcmSenderId(senderId)
            }
            val bucket = prefs.getString(KEY_STORAGE_BUCKET, null).orEmpty()
            if (bucket.isNotBlank()) {
                builder.setStorageBucket(bucket)
            }
            FirebaseApp.initializeApp(appContext, builder.build()) != null
        }.onFailure { err ->
            Log.e(TAG, "Failed runtime Firebase initialization", err)
        }.getOrDefault(false)
    }

    fun getWebClientId(context: Context): String? {
        val resId = context.resources.getIdentifier(
            "default_web_client_id",
            "string",
            context.packageName
        )
        if (resId != 0) {
            val fromRes = runCatching { context.getString(resId) }.getOrNull()?.trim()
            if (!fromRes.isNullOrEmpty()) return fromRes
        }
        val saved = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_WEB_CLIENT_ID, null)
            ?.trim()
        return saved?.takeIf { it.isNotEmpty() }
    }

    fun importFromUri(context: Context, uri: Uri): Result<Unit> {
        val appContext = context.applicationContext
        return runCatching {
            val rawJson = appContext.contentResolver.openInputStream(uri)?.use { stream ->
                stream.bufferedReader(Charsets.UTF_8).readText()
            } ?: error("Could not read selected file.")

            val root = JSONObject(rawJson)
            val projectInfo = root.optJSONObject("project_info")
                ?: error("Invalid google-services.json: missing project_info.")
            val projectId = projectInfo.optString("project_id").trim()
            val projectNumber = projectInfo.optString("project_number").trim()
            val storageBucket = projectInfo.optString("storage_bucket").trim()

            val clients = root.optJSONArray("client")
                ?: error("Invalid google-services.json: missing client list.")
            if (clients.length() == 0) {
                error("Invalid google-services.json: client list is empty.")
            }

            var matchedClient = clients.optJSONObject(0)
            for (i in 0 until clients.length()) {
                val candidate = clients.optJSONObject(i) ?: continue
                val pkg = candidate.optJSONObject("client_info")
                    ?.optJSONObject("android_client_info")
                    ?.optString("package_name")
                    .orEmpty()
                if (pkg == appContext.packageName) {
                    matchedClient = candidate
                    break
                }
            }
            val clientObj = matchedClient ?: error("Invalid client entry in google-services.json.")

            val appId = clientObj.optJSONObject("client_info")
                ?.optString("mobilesdk_app_id")
                .orEmpty()
                .trim()
            val apiKey = clientObj.optJSONArray("api_key")
                ?.optJSONObject(0)
                ?.optString("current_key")
                .orEmpty()
                .trim()

            var webClientId = ""
            val oauthClients = clientObj.optJSONArray("oauth_client")
            if (oauthClients != null) {
                for (i in 0 until oauthClients.length()) {
                    val oauth = oauthClients.optJSONObject(i) ?: continue
                    if (oauth.optInt("client_type") == 3) {
                        webClientId = oauth.optString("client_id").trim()
                        break
                    }
                }
            }
            if (webClientId.isEmpty()) {
                val otherClients = clientObj.optJSONObject("services")
                    ?.optJSONObject("appinvite_service")
                    ?.optJSONArray("other_platform_oauth_client")
                if (otherClients != null) {
                    for (i in 0 until otherClients.length()) {
                        val oauth = otherClients.optJSONObject(i) ?: continue
                        if (oauth.optInt("client_type") == 3) {
                            webClientId = oauth.optString("client_id").trim()
                            break
                        }
                    }
                }
            }

            require(projectId.isNotEmpty() && appId.isNotEmpty() && apiKey.isNotEmpty()) {
                "Missing project_id, mobilesdk_app_id, or api_key in google-services.json."
            }
            require(webClientId.isNotEmpty()) {
                "Missing Web OAuth client_id (client_type 3) in google-services.json."
            }

            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_PROJECT_ID, projectId)
                .putString(KEY_PROJECT_NUMBER, projectNumber)
                .putString(KEY_STORAGE_BUCKET, storageBucket)
                .putString(KEY_APP_ID, appId)
                .putString(KEY_API_KEY, apiKey)
                .putString(KEY_WEB_CLIENT_ID, webClientId)
                .apply()

            check(ensureInitialized(appContext)) {
                "Could not initialize Firebase with the imported configuration."
            }
        }
    }
}
