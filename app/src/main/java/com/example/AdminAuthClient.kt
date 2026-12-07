package com.example

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

object AdminAuthClient {
  private val jsonMedia = "application/json; charset=utf-8".toMediaType()

  private fun resolveHttpsBase(rawUrl: String): String? {
    val clean = rawUrl.trim().trimEnd('/')
    return if (clean.startsWith("https://", ignoreCase = true)) clean else null
  }

  suspend fun checkAuthStatus(backendUrl: String): String =
    withContext(Dispatchers.IO) {
      val base = resolveHttpsBase(backendUrl)
        ?: return@withContext JSONObject()
          .put("ok", false)
          .put("configured", false)
          .put(
            "message",
            "Enter your HTTPS ILMORA Backend URL to sign in securely as Admin.",
          )
          .toString()

      runCatching {
          val req =
            Request.Builder()
              .url("$base/api/admin/auth/status")
              .header("Accept", "application/json")
              .header("User-Agent", IlmoraHttpClient.userAgent)
              .get()
              .build()
          IlmoraHttpClient.shared.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject()
            if (!resp.isSuccessful) {
              obj.put("ok", false)
              if (!obj.has("message")) {
                obj.put("message", "Backend auth check failed (HTTP ${resp.code}).")
              }
            } else {
              obj.put("configured", true)
            }
            obj.toString()
          }
        }
        .getOrElse { err ->
          JSONObject()
            .put("ok", false)
            .put("configured", true)
            .put("message", err.localizedMessage ?: "Unable to reach Admin auth backend.")
            .toString()
        }
    }

  suspend fun setupInitialAdmin(backendUrl: String, username: String, password: String): String =
    postJson(
      backendUrl = backendUrl,
      path = "/api/admin/auth/setup",
      body =
        JSONObject()
          .put("username", username.trim())
          .put("password", password),
    )

  suspend fun loginAdmin(backendUrl: String, username: String, password: String): String =
    postJson(
      backendUrl = backendUrl,
      path = "/api/admin/auth/login",
      body =
        JSONObject()
          .put("username", username.trim())
          .put("password", password),
    )

  suspend fun changePassword(
    backendUrl: String,
    bearerToken: String,
    currentPassword: String,
    newPassword: String,
  ): String =
    postJson(
      backendUrl = backendUrl,
      path = "/api/admin/auth/change-password",
      body =
        JSONObject()
          .put("currentPassword", currentPassword)
          .put("newPassword", newPassword),
      bearerToken = bearerToken,
    )

  suspend fun logoutAdmin(backendUrl: String, bearerToken: String): String =
    postJson(
      backendUrl = backendUrl,
      path = "/api/admin/auth/logout",
      body = JSONObject(),
      bearerToken = bearerToken,
    )

  private suspend fun postJson(
    backendUrl: String,
    path: String,
    body: JSONObject,
    bearerToken: String = "",
  ): String =
    withContext(Dispatchers.IO) {
      val base = resolveHttpsBase(backendUrl)
        ?: return@withContext JSONObject()
          .put("ok", false)
          .put("configured", false)
          .put("message", "A valid HTTPS Backend URL is required for Admin authentication.")
          .toString()

      runCatching {
          val reqBuilder =
            Request.Builder()
              .url("$base$path")
              .header("Accept", "application/json")
              .header("User-Agent", IlmoraHttpClient.userAgent)
              .post(body.toString().toRequestBody(jsonMedia))
          if (bearerToken.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${bearerToken.trim()}")
          }
          IlmoraHttpClient.shared.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject()
            if (!resp.isSuccessful) {
              obj.put("ok", false)
              if (!obj.has("message")) {
                obj.put("message", "Admin authentication request failed (HTTP ${resp.code}).")
              }
            }
            obj.toString()
          }
        }
        .getOrElse { err ->
          JSONObject()
            .put("ok", false)
            .put("message", err.localizedMessage ?: "Admin authentication request failed.")
            .toString()
        }
    }
}
