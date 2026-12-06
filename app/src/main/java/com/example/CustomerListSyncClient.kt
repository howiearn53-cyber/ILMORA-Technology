package com.example

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

object CustomerListSyncClient {
  private val jsonMedia = "application/json; charset=utf-8".toMediaType()

  suspend fun syncShoppingLists(context: Context, requestJson: String): String =
    withContext(Dispatchers.IO) {
      val cfg = IlmoraConfigStore.loadConfig(context)
      val base =
        cfg.syncEndpointUrl.trim().trimEnd('/').ifBlank {
          cfg.backendBaseUrl.trim().trimEnd('/')
        }
      if (!base.startsWith("https://", ignoreCase = true)) {
        return@withContext JSONObject()
          .put("ok", false)
          .put("configured", false)
          .put(
            "message",
            "Saved permanently on this device under your account. Cross-device sync activates when Admin connects an HTTPS sync backend URL."
          )
          .toString()
      }

      if (!ConnectivityObserver(context).isCurrentlyOnline()) {
        return@withContext JSONObject()
          .put("ok", false)
          .put("configured", true)
          .put("offline", true)
          .put("message", "Offline: Shopping lists saved locally and will sync when connected.")
          .toString()
      }

      runCatching {
          val parsedReq = JSONObject(requestJson)
          val customerId = parsedReq.optString("customerId", "").trim()
          val phone = parsedReq.optString("phone", "").trim()
          val authHash = parsedReq.optString("authHash", "").trim()
          if (customerId.isBlank() || phone.isBlank() || authHash.isBlank()) {
            error("Signed-in customer credentials are required for shopping list sync.")
          }
          val endpoint =
            if (base.endsWith("/api/customer/shopping-lists/sync")) base
            else "$base/api/customer/shopping-lists/sync"

          val payload =
            JSONObject()
              .put("customerId", customerId)
              .put("phone", phone)
              .put("authHash", authHash)
              .put("lists", parsedReq.optJSONArray("lists") ?: JSONArray())
              .put("deletedListIds", parsedReq.optJSONArray("deletedListIds") ?: JSONArray())
              .toString()

          val req =
            Request.Builder()
              .url(endpoint)
              .header("Accept", "application/json")
              .header("User-Agent", IlmoraHttpClient.userAgent)
              .post(payload.toRequestBody(jsonMedia))
              .build()

          IlmoraHttpClient.shared.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val json = runCatching { JSONObject(raw) }.getOrNull()
            if (!resp.isSuccessful || json == null) {
              error(
                json?.optString("message")?.ifBlank { null }
                  ?: "Shopping list sync failed (HTTP ${resp.code})."
              )
            }
            json.put("configured", true).toString()
          }
        }
        .getOrElse { err ->
          JSONObject()
            .put("ok", false)
            .put("configured", true)
            .put("message", err.localizedMessage ?: "Unable to sync shopping lists.")
            .toString()
        }
    }
}
