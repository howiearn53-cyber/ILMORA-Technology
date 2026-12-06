package com.example

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

object OtpGatewayClient {
  private val jsonMedia = "application/json; charset=utf-8".toMediaType()

  suspend fun requestRecoveryOtp(webhookUrl: String, identifier: String): String =
    withContext(Dispatchers.IO) {
      val trimmed = webhookUrl.trim()
      if (!trimmed.startsWith("https://", ignoreCase = true)) {
        return@withContext JSONObject()
          .apply {
            put("ok", false)
            put("configured", false)
            put(
              "message",
              "OTP delivery service is not configured. Configure an HTTPS SMS/Email OTP endpoint in Admin Settings or Build Secrets.",
            )
          }
          .toString()
      }

      val cleanIdent = identifier.trim()
      if (cleanIdent.length < 5) {
        return@withContext JSONObject()
          .apply {
            put("ok", false)
            put("configured", true)
            put("message", "Enter a valid registered mobile number or email address.")
          }
          .toString()
      }

      runCatching {
          val payload =
            JSONObject()
              .apply {
                put("action", "request_otp")
                put("identifier", cleanIdent)
                put("appId", BuildConfig.APPLICATION_ID)
              }
              .toString()
          val req =
            Request.Builder()
              .url(trimmed)
              .header("User-Agent", IlmoraHttpClient.userAgent)
              .post(payload.toRequestBody(jsonMedia))
              .build()
          IlmoraHttpClient.shared.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
              JSONObject()
                .apply {
                  put("ok", false)
                  put("configured", true)
                  put("message", "OTP service returned HTTP ${resp.code}.")
                }
                .toString()
            } else {
              val parsed = runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject()
              parsed.put("configured", true)
              if (!parsed.has("ok")) parsed.put("ok", true)
              parsed.toString()
            }
          }
        }
        .getOrElse { err ->
          JSONObject()
            .apply {
              put("ok", false)
              put("configured", true)
              put("message", err.localizedMessage ?: "Failed to reach OTP service.")
            }
            .toString()
        }
    }

  suspend fun verifyRecoveryOtp(
    webhookUrl: String,
    identifier: String,
    otpCode: String,
  ): String =
    withContext(Dispatchers.IO) {
      val trimmed = webhookUrl.trim()
      if (!trimmed.startsWith("https://", ignoreCase = true)) {
        return@withContext JSONObject()
          .apply {
            put("ok", false)
            put("configured", false)
            put("message", "OTP verification service is not configured.")
          }
          .toString()
      }

      val cleanIdent = identifier.trim()
      val cleanOtp = otpCode.trim()
      if (cleanIdent.length < 5 || cleanOtp.isEmpty()) {
        return@withContext JSONObject()
          .apply {
            put("ok", false)
            put("configured", true)
            put("message", "Registered identifier and verification code are required.")
          }
          .toString()
      }

      runCatching {
          val payload =
            JSONObject()
              .apply {
                put("action", "verify_otp")
                put("identifier", cleanIdent)
                put("otp", cleanOtp)
                put("appId", BuildConfig.APPLICATION_ID)
              }
              .toString()
          val req =
            Request.Builder()
              .url(trimmed)
              .header("User-Agent", IlmoraHttpClient.userAgent)
              .post(payload.toRequestBody(jsonMedia))
              .build()
          IlmoraHttpClient.shared.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val parsed = runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject()
            parsed.put("configured", true)
            if (!resp.isSuccessful) {
              parsed.put("ok", false)
              if (!parsed.has("message")) parsed.put("message", "Invalid or expired verification code.")
            }
            parsed.toString()
          }
        }
        .getOrElse { err ->
          JSONObject()
            .apply {
              put("ok", false)
              put("configured", true)
              put("message", err.localizedMessage ?: "Verification request failed.")
            }
            .toString()
        }
    }
}
