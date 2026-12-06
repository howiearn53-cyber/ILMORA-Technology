package com.example

import okhttp3.OkHttpClient
import okhttp3.Response
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.max

/**
 * Shared OkHttpClient and GitHub API HTTP helpers used across
 * UpdateManager, GitHubControlClient, and OtpGatewayClient.
 */
object IlmoraHttpClient {
  val userAgent: String
    get() = "ILMORA-Android/${BuildConfig.VERSION_NAME}"

  val shared: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(60, TimeUnit.SECONDS)
      .writeTimeout(120, TimeUnit.SECONDS)
      .retryOnConnectionFailure(true)
      .build()
  }

  /**
   * Formats HTTP 401/403/429 GitHub responses cleanly, surfacing rate-limit reset wait times
   * when unauthenticated clients hit api.github.com quota.
   */
  fun formatGitHubHttpError(response: Response, rawBody: String = ""): String {
    val code = response.code
    val jsonMsg =
      runCatching { JSONObject(rawBody).optString("message", "").trim() }.getOrNull().orEmpty()
    val remaining = response.header("X-RateLimit-Remaining")?.trim()
    val resetEpochSec = response.header("X-RateLimit-Reset")?.trim()?.toLongOrNull()
    val retryAfterSec = response.header("Retry-After")?.trim()?.toLongOrNull()

    val isRateLimit =
      code == 429 ||
        (code == 403 &&
          (remaining == "0" ||
            jsonMsg.contains("rate limit", ignoreCase = true) ||
            jsonMsg.contains("abuse", ignoreCase = true)))

    if (isRateLimit) {
      val waitSec =
        when {
          retryAfterSec != null && retryAfterSec > 0 -> retryAfterSec
          resetEpochSec != null -> max(1L, resetEpochSec - (System.currentTimeMillis() / 1000L))
          else -> null
        }
      val waitHint =
        if (waitSec != null) {
          val mins = (waitSec + 59L) / 60L
          " Try again in ~$mins min."
        } else {
          " Please wait a few minutes and try again."
        }
      return "GitHub API rate limit exceeded (HTTP $code).$waitHint"
    }

    if (code == 401 || code == 403) {
      return "GitHub API rejected the request (HTTP $code). Ensure the repository is public or configure a secure backend proxy."
    }

    return jsonMsg.ifBlank { "GitHub API returned HTTP $code." }
  }
}
