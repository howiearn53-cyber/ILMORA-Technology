package com.example

import android.content.Context
import org.json.JSONObject

data class IlmoraNativeConfig(
  val updateManifestUrl: String = IlmoraConfigStore.DEFAULT_MANIFEST_URL,
  val githubOwner: String = IlmoraConfigStore.DEFAULT_GITHUB_OWNER,
  val githubRepo: String = IlmoraConfigStore.DEFAULT_GITHUB_REPO,
  val githubAssetPattern: String = IlmoraConfigStore.DEFAULT_GITHUB_ASSET_PATTERN,
  val autoUpdateEnabled: Boolean = true,
  val otpWebhookUrl: String = "",
  val mapsApiKey: String = "",
  val syncEndpointUrl: String = "",
  val backendBaseUrl: String = IlmoraConfigStore.DEFAULT_BACKEND_URL,
  val remindLaterHours: Int = IlmoraConfigStore.DEFAULT_REMIND_LATER_HOURS,
  val shareVersionTelemetry: Boolean = false,
)

data class RiderLivePing(
  val riderUsername: String,
  val riderName: String,
  val lat: Double,
  val lng: Double,
  val accuracyMeters: Float,
  val updatedAtIso: String,
  val onDuty: Boolean,
)

object IlmoraConfigStore {
  // =========================================================================
  // OFFICIAL ILMORA GITHUB REPOSITORY & SECURE BACKEND CONFIGURATION
  // Never embed private GitHub Personal Access Tokens or Admin backend secrets
  // inside the Android APK. Authenticated writes go exclusively via HTTPS backend.
  // =========================================================================
  const val DEFAULT_GITHUB_OWNER = "howiearn53-cyber"
  const val DEFAULT_GITHUB_REPO = "ILMORA-Technology"
  const val DEFAULT_GITHUB_ASSET_PATTERN = ".apk"
  const val DEFAULT_MANIFEST_URL = ""
  const val DEFAULT_STABLE_MANIFEST_PATH = "APK/version.json"
  val DEFAULT_BACKEND_URL: String
    get() =
      BuildConfig.ILMORA_BACKEND_BASE_URL.trim()
        .trimEnd('/')
        .takeIf { it.startsWith("https://", ignoreCase = true) }
        ?: ""
  const val DEFAULT_REMIND_LATER_HOURS = 24

  private const val AUTO_UPDATE_INTERVAL_MS = 6L * 60L * 60L * 1000L // 6 hours

  private const val PREFS_NAME = "ilmora_native_config_v1"
  private const val KEY_UPDATE_URL = "update_manifest_url"
  private const val KEY_GH_OWNER = "github_owner"
  private const val KEY_GH_REPO = "github_repo"
  private const val KEY_GH_ASSET = "github_asset_pattern"
  private const val KEY_AUTO_UPDATE = "auto_update_enabled"
  private const val KEY_LAST_UPDATE_CHECK_MS = "last_auto_update_check_ms"
  private const val KEY_DISMISSED_OPTIONAL_CODE = "dismissed_optional_version_code"
  private const val KEY_DISMISSED_OPTIONAL_AT_MS = "dismissed_optional_at_ms"
  private const val KEY_LAST_NOTIFIED_VERSION_CODE = "last_notified_version_code"
  private const val KEY_REMIND_LATER_HOURS = "remind_later_hours"
  private const val KEY_SHARE_TELEMETRY = "share_version_telemetry"
  private const val KEY_BACKEND_URL = "backend_base_url"
  private const val KEY_OTP_URL = "otp_webhook_url"
  private const val KEY_MAPS_KEY = "maps_api_key"
  private const val KEY_SYNC_URL = "sync_endpoint_url"

  private const val KEY_RIDER_ON_DUTY = "rider_on_duty"
  private const val KEY_RIDER_USER = "rider_user"
  private const val KEY_RIDER_NAME = "rider_name"
  private const val KEY_RIDER_LAT = "rider_lat"
  private const val KEY_RIDER_LNG = "rider_lng"
  private const val KEY_RIDER_ACC = "rider_acc"
  private const val KEY_RIDER_AT = "rider_at"

  fun loadConfig(context: Context): IlmoraNativeConfig {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val owner =
      (prefs.getString(KEY_GH_OWNER, DEFAULT_GITHUB_OWNER) ?: DEFAULT_GITHUB_OWNER)
        .ifBlank { DEFAULT_GITHUB_OWNER }
    val rawRepo =
      (prefs.getString(KEY_GH_REPO, DEFAULT_GITHUB_REPO) ?: DEFAULT_GITHUB_REPO)
        .ifBlank { DEFAULT_GITHUB_REPO }
    val repo =
      if (owner.equals(DEFAULT_GITHUB_OWNER, ignoreCase = true) &&
          rawRepo.equals("ilmora-technologies", ignoreCase = true)
      ) {
        prefs.edit().putString(KEY_GH_REPO, DEFAULT_GITHUB_REPO).apply()
        DEFAULT_GITHUB_REPO
      } else {
        rawRepo
      }
    val rawManifestUrl = prefs.getString(KEY_UPDATE_URL, DEFAULT_MANIFEST_URL) ?: DEFAULT_MANIFEST_URL
    val manifestUrl =
      if (rawManifestUrl.contains("howiearn53-cyber/ilmora-technologies", ignoreCase = true)) {
        val migratedUrl =
          rawManifestUrl.replace("howiearn53-cyber/ilmora-technologies", "howiearn53-cyber/ILMORA-Technology", ignoreCase = true)
        prefs.edit().putString(KEY_UPDATE_URL, migratedUrl).apply()
        migratedUrl
      } else {
        rawManifestUrl
      }
      val savedBackendUrl =
        (prefs.getString(KEY_BACKEND_URL, "") ?: "").trim().trimEnd('/')
      return IlmoraNativeConfig(
      updateManifestUrl = manifestUrl,
      githubOwner = owner,
      githubRepo = repo,
      githubAssetPattern =
        (prefs.getString(KEY_GH_ASSET, DEFAULT_GITHUB_ASSET_PATTERN) ?: DEFAULT_GITHUB_ASSET_PATTERN)
          .ifBlank { DEFAULT_GITHUB_ASSET_PATTERN },
      autoUpdateEnabled = prefs.getBoolean(KEY_AUTO_UPDATE, true),
      otpWebhookUrl = prefs.getString(KEY_OTP_URL, "") ?: "",
      mapsApiKey = prefs.getString(KEY_MAPS_KEY, "") ?: "",
      syncEndpointUrl = prefs.getString(KEY_SYNC_URL, "") ?: "",
      backendBaseUrl = savedBackendUrl.ifBlank { DEFAULT_BACKEND_URL },
      remindLaterHours =
        prefs.getInt(KEY_REMIND_LATER_HOURS, DEFAULT_REMIND_LATER_HOURS).coerceIn(1, 720),
      shareVersionTelemetry = prefs.getBoolean(KEY_SHARE_TELEMETRY, false),
    )
  }

  fun saveConfig(context: Context, cfg: IlmoraNativeConfig) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().apply {
      putString(KEY_UPDATE_URL, cfg.updateManifestUrl.trim())
      putString(KEY_GH_OWNER, cfg.githubOwner.trim().ifBlank { DEFAULT_GITHUB_OWNER })
      putString(KEY_GH_REPO, cfg.githubRepo.trim().ifBlank { DEFAULT_GITHUB_REPO })
      putString(
        KEY_GH_ASSET,
        cfg.githubAssetPattern.trim().ifBlank { DEFAULT_GITHUB_ASSET_PATTERN },
      )
      putBoolean(KEY_AUTO_UPDATE, cfg.autoUpdateEnabled)
      putString(KEY_OTP_URL, cfg.otpWebhookUrl.trim())
      putString(KEY_MAPS_KEY, cfg.mapsApiKey.trim())
      putString(KEY_SYNC_URL, cfg.syncEndpointUrl.trim())
      putString(KEY_BACKEND_URL, cfg.backendBaseUrl.trim().trimEnd('/'))
      putInt(KEY_REMIND_LATER_HOURS, cfg.remindLaterHours.coerceIn(1, 720))
      putBoolean(KEY_SHARE_TELEMETRY, cfg.shareVersionTelemetry)
      apply()
    }
  }

  fun setAutoUpdateEnabled(context: Context, enabled: Boolean) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().apply {
      putBoolean(KEY_AUTO_UPDATE, enabled)
      apply()
    }
  }

  fun isUpdateSourceConfigured(cfg: IlmoraNativeConfig): Boolean {
    val hasBackend = cfg.backendBaseUrl.startsWith("https://", ignoreCase = true)
    val hasGitHub = cfg.githubOwner.isNotBlank() && cfg.githubRepo.isNotBlank()
    val hasManifest = cfg.updateManifestUrl.startsWith("https://", ignoreCase = true)
    return hasBackend || hasGitHub || hasManifest
  }

  fun shouldRunAutoUpdateCheck(
    context: Context,
    nowMs: Long = System.currentTimeMillis(),
    toleranceMs: Long = 0L,
  ): Boolean {
    val cfg = loadConfig(context)
    if (!cfg.autoUpdateEnabled || !isUpdateSourceConfigured(cfg)) return false
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val lastCheck = prefs.getLong(KEY_LAST_UPDATE_CHECK_MS, 0L)
    val effectiveInterval = (AUTO_UPDATE_INTERVAL_MS - toleranceMs).coerceAtLeast(60_000L)
    return (nowMs - lastCheck) >= effectiveInterval
  }

  fun recordUpdateCheckTimestamp(
    context: Context,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().apply {
      putLong(KEY_LAST_UPDATE_CHECK_MS, nowMs)
      apply()
    }
  }

  fun getLastUpdateCheckMs(context: Context): Long {
    return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .getLong(KEY_LAST_UPDATE_CHECK_MS, 0L)
  }

  fun markOptionalVersionDismissed(
    context: Context,
    versionCode: Int,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().apply {
      putInt(KEY_DISMISSED_OPTIONAL_CODE, versionCode)
      putLong(KEY_DISMISSED_OPTIONAL_AT_MS, nowMs)
      apply()
    }
  }

  fun getDismissedOptionalVersionCode(context: Context): Int {
    return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .getInt(KEY_DISMISSED_OPTIONAL_CODE, 0)
  }

  fun isReminderSuppressed(
    context: Context,
    versionCode: Int,
    nowMs: Long = System.currentTimeMillis(),
  ): Boolean {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val dismissedCode = prefs.getInt(KEY_DISMISSED_OPTIONAL_CODE, 0)
    if (dismissedCode != versionCode || versionCode <= 0) return false
    val dismissedAt = prefs.getLong(KEY_DISMISSED_OPTIONAL_AT_MS, 0L)
    if (dismissedAt <= 0L) return true
    val hours = prefs.getInt(KEY_REMIND_LATER_HOURS, DEFAULT_REMIND_LATER_HOURS).coerceIn(1, 720)
    return (nowMs - dismissedAt) < hours.toLong() * 3600_000L
  }

  fun getLastNotifiedVersionCode(context: Context): Int {
    return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .getInt(KEY_LAST_NOTIFIED_VERSION_CODE, 0)
  }

  fun markVersionNotified(context: Context, versionCode: Int) {
    if (versionCode <= 0) return
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().apply {
      putInt(KEY_LAST_NOTIFIED_VERSION_CODE, versionCode)
      apply()
    }
  }

  fun shouldNotifyVersion(context: Context, versionCode: Int): Boolean {
    return versionCode > 0 && getLastNotifiedVersionCode(context) != versionCode
  }

  fun buildStableMetadataUrl(owner: String, repo: String): String {
    val cleanOwner = owner.trim().ifBlank { DEFAULT_GITHUB_OWNER }
    val cleanRepo = repo.trim().ifBlank { DEFAULT_GITHUB_REPO }
    return "https://raw.githubusercontent.com/$cleanOwner/$cleanRepo/main/$DEFAULT_STABLE_MANIFEST_PATH"
  }

  fun buildRepoReleaseMetadataUrl(owner: String, repo: String): String {
    val cleanOwner = owner.trim().ifBlank { DEFAULT_GITHUB_OWNER }
    val cleanRepo = repo.trim().ifBlank { DEFAULT_GITHUB_REPO }
    return "https://raw.githubusercontent.com/$cleanOwner/$cleanRepo/main/ILMORA/Release/release.json"
  }

  fun buildRepoShaSumsUrl(owner: String, repo: String): String {
    val cleanOwner = owner.trim().ifBlank { DEFAULT_GITHUB_OWNER }
    val cleanRepo = repo.trim().ifBlank { DEFAULT_GITHUB_REPO }
    return "https://raw.githubusercontent.com/$cleanOwner/$cleanRepo/main/ILMORA/Release/SHA256SUMS.txt"
  }

  fun toJsonString(context: Context): String {
    val cfg = loadConfig(context)
    val signingSha = UpdateManager.getInstalledSigningSha256List(context).firstOrNull().orEmpty()
    return JSONObject()
      .apply {
        put("updateManifestUrl", cfg.updateManifestUrl)
        put("stableMetadataUrl", buildStableMetadataUrl(cfg.githubOwner, cfg.githubRepo))
        put("githubOwner", cfg.githubOwner)
        put("githubRepo", cfg.githubRepo)
        put("githubAssetPattern", cfg.githubAssetPattern)
        put("backendBaseUrl", cfg.backendBaseUrl)
        put("backendConfigured", cfg.backendBaseUrl.startsWith("https://", ignoreCase = true))
        put("remindLaterHours", cfg.remindLaterHours)
        put("shareVersionTelemetry", cfg.shareVersionTelemetry)
        put("autoUpdateEnabled", cfg.autoUpdateEnabled)
        put("lastUpdateCheckMs", getLastUpdateCheckMs(context))
        put("lastNotifiedVersionCode", getLastNotifiedVersionCode(context))
        put("updateSourceConfigured", isUpdateSourceConfigured(cfg))
        put("otpWebhookUrl", cfg.otpWebhookUrl)
        put("mapsApiKeyConfigured", cfg.mapsApiKey.isNotBlank())
        put("syncEndpointUrl", cfg.syncEndpointUrl)
        put("versionCode", BuildConfig.VERSION_CODE)
        put("versionName", BuildConfig.VERSION_NAME)
        put("applicationId", BuildConfig.APPLICATION_ID)
        put("signingSha256", signingSha)
      }
      .toString()
  }

  fun updateFromJson(context: Context, jsonStr: String) {
    val obj = JSONObject(jsonStr)
    val current = loadConfig(context)
    saveConfig(
      context,
      IlmoraNativeConfig(
        updateManifestUrl =
          if (obj.has("updateManifestUrl")) obj.optString("updateManifestUrl")
          else current.updateManifestUrl,
        githubOwner =
          if (obj.has("githubOwner")) obj.optString("githubOwner").ifBlank { DEFAULT_GITHUB_OWNER }
          else current.githubOwner,
        githubRepo =
          if (obj.has("githubRepo")) obj.optString("githubRepo").ifBlank { DEFAULT_GITHUB_REPO }
          else current.githubRepo,
        githubAssetPattern =
          if (obj.has("githubAssetPattern")) {
            obj.optString("githubAssetPattern").ifBlank { DEFAULT_GITHUB_ASSET_PATTERN }
          } else current.githubAssetPattern,
        autoUpdateEnabled =
          if (obj.has("autoUpdateEnabled")) obj.optBoolean("autoUpdateEnabled", current.autoUpdateEnabled)
          else current.autoUpdateEnabled,
        otpWebhookUrl =
          if (obj.has("otpWebhookUrl")) obj.optString("otpWebhookUrl") else current.otpWebhookUrl,
        mapsApiKey =
          if (obj.has("mapsApiKey") && obj.optString("mapsApiKey").isNotBlank()) {
            obj.optString("mapsApiKey")
          } else {
            current.mapsApiKey
          },
        syncEndpointUrl =
          if (obj.has("syncEndpointUrl")) obj.optString("syncEndpointUrl") else current.syncEndpointUrl,
        backendBaseUrl =
          if (obj.has("backendBaseUrl")) obj.optString("backendBaseUrl") else current.backendBaseUrl,
        remindLaterHours =
          if (obj.has("remindLaterHours")) {
            obj.optInt("remindLaterHours", current.remindLaterHours).coerceIn(1, 720)
          } else current.remindLaterHours,
        shareVersionTelemetry =
          if (obj.has("shareVersionTelemetry")) {
            obj.optBoolean("shareVersionTelemetry", current.shareVersionTelemetry)
          } else current.shareVersionTelemetry,
      ),
    )
  }

  fun saveRiderLivePing(context: Context, ping: RiderLivePing) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().apply {
      putBoolean(KEY_RIDER_ON_DUTY, ping.onDuty)
      putString(KEY_RIDER_USER, ping.riderUsername)
      putString(KEY_RIDER_NAME, ping.riderName)
      putString(KEY_RIDER_LAT, ping.lat.toString())
      putString(KEY_RIDER_LNG, ping.lng.toString())
      putFloat(KEY_RIDER_ACC, ping.accuracyMeters)
      putString(KEY_RIDER_AT, ping.updatedAtIso)
      apply()
    }
  }

  fun setRiderOffDuty(context: Context, riderUsername: String) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().apply {
      putBoolean(KEY_RIDER_ON_DUTY, false)
      putString(KEY_RIDER_USER, riderUsername)
      apply()
    }
  }

  fun isRiderOnDuty(context: Context): Boolean {
    return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .getBoolean(KEY_RIDER_ON_DUTY, false)
  }

  fun getActiveRiderUsername(context: Context): String {
    return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .getString(KEY_RIDER_USER, "") ?: ""
  }
}
