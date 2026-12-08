package com.example

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale

enum class UpdateImportance {
  OPTIONAL,
  IMPORTANT,
  MANDATORY,
}

data class RemoteVersionManifest(
  val versionName: String,
  val versionCode: Int,
  val minSupportedVersionCode: Int,
  val apkDownloadUrl: String,
  val releaseNotes: String,
  val releaseDate: String,
  val updateAvailable: Boolean,
  val mandatory: Boolean,
  val importance: UpdateImportance,
  val source: String,
  val releaseTag: String = "",
  val releaseTitle: String = "",
  val apkSha256: String = "",
  val apkSizeBytes: Long = 0L,
  val packageId: String = "",
  val signingSha256: String = "",
  val hasApkAsset: Boolean = false,
  val validationError: String = "",
  val rollback: Boolean = false,
) {
  val hasTrustedChecksum: Boolean
    get() = UpdateManager.normalizeSha256Hex(apkSha256).length == 64
}

data class UpdateUiState(
  val checking: Boolean = false,
  val showDialog: Boolean = false,
  val mandatory: Boolean = false,
  val importance: UpdateImportance = UpdateImportance.OPTIONAL,
  val versionName: String = "",
  val versionCode: Int = 0,
  val releaseTitle: String = "",
  val releaseTag: String = "",
  val releaseNotes: String = "",
  val releaseDate: String = "",
  val apkUrl: String = "",
  val apkSha256: String = "",
  val signingSha256: String = "",
  val apkSizeBytes: Long = 0L,
  val downloading: Boolean = false,
  val progressPercent: Int = 0,
  val checksumVerified: Boolean = false,
  val verifiedApkPath: String? = null,
  val needsUnknownSourcesPermission: Boolean = false,
  val statusMessage: String? = null,
  val errorMessage: String? = null,
)

sealed class ApkInstallLaunchResult {
  data object InstallerLaunched : ApkInstallLaunchResult()
  data class PermissionRequired(val apkFile: File) : ApkInstallLaunchResult()
}

data class UpdateCacheFiles(
  val partFile: File,
  val etagFile: File,
  val apkFile: File,
)

object UpdateManager {
  private val jsonMedia = "application/json; charset=utf-8".toMediaType()
  private val checkMutex = Mutex()
  private val downloadMutex = Mutex()

  private val httpClient
    get() = IlmoraHttpClient.shared

  suspend fun checkForUpdates(
    context: Context,
    config: IlmoraNativeConfig = IlmoraConfigStore.loadConfig(context),
  ): Result<RemoteVersionManifest> =
    withContext(Dispatchers.IO) {
      checkMutex.withLock {
        runCatching {
          if (!ConnectivityObserver(context).isCurrentlyOnline()) {
            error("No internet connection. Connect to Wi-Fi or mobile data to check for ILMORA updates.")
          }

          val backendUrl = config.backendBaseUrl.trim().trimEnd('/')
          val owner = config.githubOwner.trim()
          val repo = config.githubRepo.trim()
          val manifestUrl = config.updateManifestUrl.trim()

          if (config.shareVersionTelemetry && backendUrl.startsWith("https://", ignoreCase = true)) {
            runCatching { reportAnonymousVersionTelemetry(backendUrl) }
          }

          val result =
            when {
              backendUrl.startsWith("https://", ignoreCase = true) -> {
                runCatching { fetchManifestBlocking("$backendUrl/api/updates/latest") }
                  .getOrElse { backendErr ->
                    if (owner.isNotBlank() && repo.isNotBlank()) {
                      fetchOfficialGitHubOrStableBlocking(
                        owner = owner,
                        repo = repo,
                        assetPattern = config.githubAssetPattern,
                        fallbackManifestUrl = manifestUrl,
                      )
                    } else if (manifestUrl.startsWith("https://", ignoreCase = true)) {
                      fetchManifestBlocking(manifestUrl)
                    } else {
                      throw backendErr
                    }
                  }
              }
              manifestUrl.startsWith("https://", ignoreCase = true) ->
                runCatching { fetchManifestBlocking(manifestUrl) }
                  .getOrElse { mErr ->
                    if (owner.isNotBlank() && repo.isNotBlank()) {
                      fetchOfficialGitHubOrStableBlocking(
                        owner = owner,
                        repo = repo,
                        assetPattern = config.githubAssetPattern,
                        fallbackManifestUrl = "",
                      )
                    } else {
                      throw mErr
                    }
                  }
              owner.isNotBlank() && repo.isNotBlank() ->
                fetchOfficialGitHubOrStableBlocking(
                  owner = owner,
                  repo = repo,
                  assetPattern = config.githubAssetPattern,
                  fallbackManifestUrl = manifestUrl,
                )
              else ->
                error(
                  "Update source is not configured. Configure the GitHub repository owner & name (or an HTTPS backend/manifest URL) in Admin -> Technology Center."
                )
            }

          if (result.validationError.isNotBlank()) {
            error(result.validationError)
          }

          IlmoraConfigStore.recordUpdateCheckTimestamp(context)
          result
        }
      }
    }

  private fun fetchOfficialGitHubOrStableBlocking(
    owner: String,
    repo: String,
    assetPattern: String,
    fallbackManifestUrl: String = "",
    currentVersionCode: Int = BuildConfig.VERSION_CODE,
    currentVersionName: String = BuildConfig.VERSION_NAME,
  ): RemoteVersionManifest {
    val stableUrl = IlmoraConfigStore.buildStableMetadataUrl(owner, repo)
    val rawStable =
      runCatching { fetchManifestBlocking(stableUrl, currentVersionCode, currentVersionName) }
        .getOrNull()

    val releaseResult =
      runCatching {
        fetchLatestGitHubReleaseBlocking(
          owner = owner,
          repo = repo,
          assetPattern = assetPattern,
          fallbackManifestUrl = fallbackManifestUrl,
          currentVersionCode = currentVersionCode,
          currentVersionName = currentVersionName,
        )
      }

    val rawGh = releaseResult.getOrNull()
    val stableValid = rawStable?.takeIf { it.validationError.isBlank() }
    val ghValid = rawGh?.takeIf { it.validationError.isBlank() }

    val enrichedStable =
      if (stableValid != null && !stableValid.hasTrustedChecksum && ghValid != null && ghValid.versionCode == stableValid.versionCode) {
        mergeManifestMetadata(stableValid, ghValid)
      } else if (stableValid != null && !stableValid.hasTrustedChecksum && stableValid.updateAvailable) {
        enrichWithRepoReleaseMetadataBlocking(owner, repo, stableValid, currentVersionCode, currentVersionName)
      } else {
        stableValid
      }

    val enrichedGh =
      if (ghValid != null && !ghValid.hasTrustedChecksum && enrichedStable != null && enrichedStable.versionCode == ghValid.versionCode) {
        mergeManifestMetadata(ghValid, enrichedStable)
      } else if (ghValid != null && !ghValid.hasTrustedChecksum && ghValid.updateAvailable) {
        enrichWithRepoReleaseMetadataBlocking(owner, repo, ghValid, currentVersionCode, currentVersionName)
      } else {
        ghValid
      }

    // Admin rollback pin: authoritative when APK/version.json explicitly sets rollback=true with valid checksum
    if (enrichedStable != null && enrichedStable.rollback && enrichedStable.hasTrustedChecksum) {
      return enrichedStable
    }

    if (enrichedGh != null && enrichedStable != null) {
      return when {
        enrichedStable.versionCode > enrichedGh.versionCode && enrichedStable.hasTrustedChecksum ->
          enrichedStable
        enrichedStable.versionCode == enrichedGh.versionCode ->
          if (enrichedGh.hasTrustedChecksum) mergeManifestMetadata(enrichedGh, enrichedStable)
          else mergeManifestMetadata(enrichedStable, enrichedGh)
        enrichedGh.updateAvailable && enrichedGh.hasTrustedChecksum ->
          enrichedGh
        enrichedStable.versionCode > enrichedGh.versionCode ->
          enrichedStable
        else -> enrichedGh
      }
    }

    if (enrichedGh != null) return enrichedGh
    if (enrichedStable != null) return enrichedStable

    return releaseResult.getOrThrow()
  }

  private fun mergeManifestMetadata(
    primary: RemoteVersionManifest,
    secondary: RemoteVersionManifest,
  ): RemoteVersionManifest {
    if (primary.versionCode != secondary.versionCode) return primary
    val mergedSha = normalizeSha256Hex(primary.apkSha256).ifEmpty { normalizeSha256Hex(secondary.apkSha256) }
    val mergedSigning = primary.signingSha256.ifBlank { secondary.signingSha256 }
    val mergedSize = if (primary.apkSizeBytes > 0L) primary.apkSizeBytes else secondary.apkSizeBytes
    val mergedUrl = primary.apkDownloadUrl.takeIf { isDirectApkAssetUrl(it) } ?: secondary.apkDownloadUrl
    val mergedNotes = primary.releaseNotes.ifBlank { secondary.releaseNotes }
    val mergedTitle = primary.releaseTitle.ifBlank { secondary.releaseTitle }
    val mergedDate = primary.releaseDate.ifBlank { secondary.releaseDate }
    val mergedPkg = primary.packageId.ifBlank { secondary.packageId }
    val mergedTag = primary.releaseTag.ifBlank { secondary.releaseTag }
    return primary.copy(
      apkDownloadUrl = mergedUrl,
      apkSha256 = mergedSha,
      signingSha256 = mergedSigning,
      apkSizeBytes = mergedSize,
      releaseNotes = mergedNotes,
      releaseTitle = mergedTitle,
      releaseDate = mergedDate,
      packageId = mergedPkg,
      releaseTag = mergedTag,
      hasApkAsset = isDirectApkAssetUrl(mergedUrl),
    )
  }

  private fun enrichWithRepoReleaseMetadataBlocking(
    owner: String,
    repo: String,
    candidate: RemoteVersionManifest,
    currentVersionCode: Int,
    currentVersionName: String,
  ): RemoteVersionManifest {
    if (candidate.hasTrustedChecksum) return candidate
    var updated = candidate
    val repoReleaseUrl = IlmoraConfigStore.buildRepoReleaseMetadataUrl(owner, repo)
    val repoRelManifest =
      runCatching { fetchManifestBlocking(repoReleaseUrl, currentVersionCode, currentVersionName) }
        .getOrNull()
    if (repoRelManifest != null && repoRelManifest.validationError.isBlank() && repoRelManifest.versionCode == candidate.versionCode) {
      updated = mergeManifestMetadata(updated, repoRelManifest)
    }
    if (!updated.hasTrustedChecksum) {
      val sumsUrl = IlmoraConfigStore.buildRepoShaSumsUrl(owner, repo)
      val sumsText = runCatching { fetchTextBlocking(sumsUrl) }.getOrNull().orEmpty()
      val apkFileName = updated.apkDownloadUrl.substringAfterLast('/').substringBefore('?')
      if (sumsText.isNotBlank() && repoRelManifest?.versionCode == updated.versionCode) {
        val extracted = extractSha256FromChecksumText(sumsText, apkFileName)
        if (extracted.isNotEmpty()) {
          updated = updated.copy(apkSha256 = extracted)
        }
      }
    }
    return updated
  }

  private fun reportAnonymousVersionTelemetry(backendUrl: String) {
    val payload =
      JSONObject()
        .put("versionCode", BuildConfig.VERSION_CODE)
        .put("versionName", BuildConfig.VERSION_NAME)
        .put("platform", "android")
        .toString()
    val req =
      Request.Builder()
        .url("$backendUrl/api/updates/telemetry")
        .header("User-Agent", IlmoraHttpClient.userAgent)
        .post(payload.toRequestBody(jsonMedia))
        .build()
    httpClient.newCall(req).execute().close()
  }

  suspend fun fetchManifest(manifestUrl: String): Result<RemoteVersionManifest> =
    withContext(Dispatchers.IO) {
      runCatching { fetchManifestBlocking(manifestUrl) }
    }

  private fun fetchManifestBlocking(
    manifestUrl: String,
    currentVersionCode: Int = BuildConfig.VERSION_CODE,
    currentVersionName: String = BuildConfig.VERSION_NAME,
  ): RemoteVersionManifest {
    val trimmed = manifestUrl.trim()
    require(trimmed.startsWith("https://", ignoreCase = true)) {
      "Update manifest URL must use HTTPS."
    }
    val request =
      Request.Builder()
        .url(trimmed)
        .header("Accept", "application/json")
        .header("User-Agent", IlmoraHttpClient.userAgent)
        .get()
        .build()

    httpClient.newCall(request).execute().use { response ->
      val body = response.body?.string()?.trim().orEmpty()
      if (!response.isSuccessful) {
        if (response.code == 401 || response.code == 403 || response.code == 429) {
          error(IlmoraHttpClient.formatGitHubHttpError(response, body))
        }
        error("Update check failed with HTTP ${response.code}.")
      }
      require(body.isNotEmpty()) { "Empty version manifest response." }
      return parseManifestJson(
        body = body,
        currentVersionCode = currentVersionCode,
        currentVersionName = currentVersionName,
      )
    }
  }

  private fun fetchTextBlocking(url: String, acceptHeader: String = "text/plain, application/json"): String? {
    val trimmed = url.trim()
    if (!trimmed.startsWith("https://", ignoreCase = true)) return null
    val request =
      Request.Builder()
        .url(trimmed)
        .header("Accept", acceptHeader)
        .header("User-Agent", IlmoraHttpClient.userAgent)
        .get()
        .build()
    return httpClient.newCall(request).execute().use { resp ->
      if (resp.isSuccessful) resp.body?.string()?.trim() else null
    }
  }

  private fun fetchLatestGitHubReleaseBlocking(
    owner: String,
    repo: String,
    assetPattern: String,
    fallbackManifestUrl: String = "",
    currentVersionCode: Int = BuildConfig.VERSION_CODE,
    currentVersionName: String = BuildConfig.VERSION_NAME,
  ): RemoteVersionManifest {
    require(isValidGitHubSegment(owner) && isValidGitHubSegment(repo)) {
      "Invalid GitHub repository owner or name."
    }

    val apiUrl = "https://api.github.com/repos/$owner/$repo/releases/latest"
    val req =
      Request.Builder()
        .url(apiUrl)
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")
        .header("User-Agent", IlmoraHttpClient.userAgent)
        .get()
        .build()

    httpClient.newCall(req).execute().use { response ->
      val raw = response.body?.string()?.trim().orEmpty()
      if (response.code == 401 || response.code == 403 || response.code == 429) {
        error(IlmoraHttpClient.formatGitHubHttpError(response, raw))
      }
      if (response.code == 404) {
        if (fallbackManifestUrl.startsWith("https://", ignoreCase = true)) {
          return fetchManifestBlocking(fallbackManifestUrl, currentVersionCode, currentVersionName)
        }
        error(diagnoseGitHub404(owner, repo))
      }
      if (!response.isSuccessful) {
        error("GitHub Releases API returned HTTP ${response.code}.")
      }
      val releaseObj = JSONObject(raw)

      var companionManifestJson: String? = null
      var companionChecksumHex = ""
      var preferredApkFileName = ""
      val assets = releaseObj.optJSONArray("assets")
      if (assets != null) {
        for (i in 0 until assets.length()) {
          val a = assets.optJSONObject(i) ?: continue
          val name = a.optString("name", "").trim()
          val lower = name.lowercase(Locale.US)
          if (lower.endsWith(".apk")) {
            val pat = assetPattern.trim().lowercase(Locale.US)
            if (preferredApkFileName.isEmpty() || (pat.isNotEmpty() && lower.contains(pat))) {
              preferredApkFileName = name
            }
          }
        }
        for (i in 0 until assets.length()) {
          val a = assets.optJSONObject(i) ?: continue
          val name = a.optString("name", "").lowercase(Locale.US)
          val url = a.optString("browser_download_url", "").trim()
          if (!url.startsWith("https://", ignoreCase = true)) continue
          if (
            companionManifestJson == null &&
              (name == "version.json" || name == "ilmora-version.json" || name == "manifest.json")
          ) {
            companionManifestJson = runCatching { fetchTextBlocking(url, "application/json") }.getOrNull()
          } else if (
            companionChecksumHex.isEmpty() &&
              (name.endsWith(".sha256") || name == "sha256sums.txt" || name == "checksums.txt")
          ) {
            val rawSum = runCatching { fetchTextBlocking(url) }.getOrNull().orEmpty()
            companionChecksumHex = extractSha256FromChecksumText(rawSum, preferredApkFileName)
          }
        }
      }

      return parseGitHubReleaseJson(
        releaseRaw = raw,
        companionManifestRaw = companionManifestJson,
        assetPattern = assetPattern,
        currentVersionCode = currentVersionCode,
        currentVersionName = currentVersionName,
        companionChecksumHex = companionChecksumHex,
      )
    }
  }

  /**
   * When `/releases/latest` returns HTTP 404, distinguish cleanly between:
   * - Repo does not exist or is Private (HTTP 404 on `/repos/owner/repo`)
   * - Repo is Public with only Draft/Pre-release entries
   * - Repo is Public with 0 published releases
   */
  private fun diagnoseGitHub404(owner: String, repo: String): String {
    val repoReq =
      Request.Builder()
        .url("https://api.github.com/repos/$owner/$repo")
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")
        .header("User-Agent", IlmoraHttpClient.userAgent)
        .get()
        .build()

    val repoCheck =
      runCatching {
          httpClient.newCall(repoReq).execute().use { r ->
            val b = r.body?.string().orEmpty()
            when (r.code) {
              404 ->
                "GitHub repository '$owner/$repo' was not found or is currently private (HTTP 404). Make sure https://github.com/$owner/$repo exists and is Public."
              401, 403, 429 -> IlmoraHttpClient.formatGitHubHttpError(r, b)
              in 200..299 -> ""
              else -> "GitHub repository check failed (HTTP ${r.code})."
            }
          }
        }
        .getOrElse {
          return "Unable to verify GitHub repository $owner/$repo: ${it.localizedMessage ?: "network error"}."
        }

    if (repoCheck.isNotBlank()) return repoCheck

    val listReq =
      Request.Builder()
        .url("https://api.github.com/repos/$owner/$repo/releases?per_page=10")
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")
        .header("User-Agent", IlmoraHttpClient.userAgent)
        .get()
        .build()

    val hasPreOrDraft =
      runCatching {
          httpClient.newCall(listReq).execute().use { r ->
            if (!r.isSuccessful) false
            else {
              val arr = JSONArray(r.body?.string().orEmpty().ifBlank { "[]" })
              arr.length() > 0
            }
          }
        }
        .getOrDefault(false)

    return if (hasPreOrDraft) {
      "Repository '$owner/$repo' only has draft or pre-release entries. Publish a stable GitHub Release with a signed .apk asset."
    } else {
      "Repository '$owner/$repo' is public, but no GitHub Release has been published yet."
    }
  }

  fun parseManifestJson(
    body: String,
    currentVersionCode: Int = BuildConfig.VERSION_CODE,
    currentVersionName: String = BuildConfig.VERSION_NAME,
    expectedPackageId: String = BuildConfig.APPLICATION_ID,
  ): RemoteVersionManifest {
    val json = JSONObject(body)
    val versionName =
      json.optString("versionName", "").ifBlank {
        json.optString("latestVersionName", currentVersionName)
      }
    val versionCode =
      when {
        json.has("versionCode") -> json.optInt("versionCode", currentVersionCode)
        json.has("latestVersionCode") -> json.optInt("latestVersionCode", currentVersionCode)
        else -> currentVersionCode
      }
    val minCode =
      when {
        json.has("minimumSupportedVersion") -> json.optInt("minimumSupportedVersion", 1)
        json.has("minSupportedVersionCode") -> json.optInt("minSupportedVersionCode", 1)
        else -> 1
      }
    val apkUrl =
      json.optString("apkDownloadUrl", "").trim().ifBlank {
        json.optString("apkUrl", "").trim()
      }
    val releaseTitle = json.optString("releaseTitle", "").trim()
    val releaseTag = json.optString("releaseTag", "").trim()
    val releaseNotes = json.optString("releaseNotes", "").trim()
    val releaseDate = json.optString("releaseDate", "").trim()
    val apkSha256 =
      normalizeSha256Hex(
        json.optString("apkSha256", "").ifBlank { json.optString("sha256", "") }
      )
    val apkSizeBytes = json.optLong("apkSizeBytes", 0L)
    val packageId =
      json.optString("packageId", "").trim().ifBlank {
        json.optString("packageName", "").trim()
      }
    val signingSha256 = json.optString("signingSha256", "").trim().uppercase(Locale.US)
    val rollbackFlag = json.optBoolean("rollback", false)

    val rawMandatory =
      when {
        json.has("mandatoryUpdate") -> json.optBoolean("mandatoryUpdate", false)
        json.has("mandatory") -> json.optBoolean("mandatory", false)
        else -> false
      }
    val rawImportance = json.optString("importance", "").trim().lowercase(Locale.US)
    val flagAvailable = json.optBoolean("updateAvailable", versionCode > currentVersionCode)

    val isMandatory = rawMandatory || rawImportance == "mandatory" || (currentVersionCode < minCode)
    val importance =
      when {
        isMandatory -> UpdateImportance.MANDATORY
        rawImportance == "important" -> UpdateImportance.IMPORTANT
        else -> UpdateImportance.OPTIONAL
      }
    val isNewerByCode = versionCode > currentVersionCode
    val isNewer = (flagAvailable && isNewerByCode) || (currentVersionCode < minCode)
    val validApkUrl = isDirectApkAssetUrl(apkUrl)
    val pkgMismatch = packageId.isNotBlank() && packageId != expectedPackageId

    val validationError =
      when {
        pkgMismatch ->
          "Release package ID mismatch ($packageId). Expected $expectedPackageId."
        isNewer && !validApkUrl ->
          "Update v$versionName (Build $versionCode) was announced, but no valid HTTPS .apk asset URL was attached."
        else -> ""
      }

    return RemoteVersionManifest(
      versionName = versionName,
      versionCode = versionCode,
      minSupportedVersionCode = minCode,
      apkDownloadUrl = apkUrl,
      releaseNotes = releaseNotes,
      releaseDate = releaseDate,
      updateAvailable = isNewer && validApkUrl && !pkgMismatch,
      mandatory = isMandatory,
      importance = importance,
      source = json.optString("source", "manifest_json").ifBlank { "manifest_json" },
      releaseTag = releaseTag,
      releaseTitle = releaseTitle,
      apkSha256 = apkSha256,
      apkSizeBytes = apkSizeBytes,
      packageId = packageId,
      signingSha256 = signingSha256,
      hasApkAsset = validApkUrl,
      validationError = validationError,
      rollback = rollbackFlag,
    )
  }

  fun parseGitHubReleaseJson(
    releaseRaw: String,
    companionManifestRaw: String? = null,
    assetPattern: String = ".apk",
    currentVersionCode: Int = BuildConfig.VERSION_CODE,
    currentVersionName: String = BuildConfig.VERSION_NAME,
    expectedPackageId: String = BuildConfig.APPLICATION_ID,
    companionChecksumHex: String = "",
  ): RemoteVersionManifest {
    val releaseObj = JSONObject(releaseRaw)
    val tag = releaseObj.optString("tag_name", "").trim()
    val relTitle = releaseObj.optString("name", "").trim()
    val relBody = releaseObj.optString("body", "").trim()
    val htmlUrl = releaseObj.optString("html_url", "").trim()
    val publishedAt = releaseObj.optString("published_at", "").trim()
    val isDraft = releaseObj.optBoolean("draft", false)
    val isPrerelease = releaseObj.optBoolean("prerelease", false)
    val assets = releaseObj.optJSONArray("assets")

    var matchedApkUrl = ""
    var matchedApkSize = 0L
    var matchedAssetDigest = ""
    var fallbackApkUrl = ""
    var fallbackApkSize = 0L
    var fallbackAssetDigest = ""

    val pattern = assetPattern.trim().lowercase(Locale.US)
    if (assets != null) {
      for (i in 0 until assets.length()) {
        val asset = assets.optJSONObject(i) ?: continue
        val name = asset.optString("name", "").trim()
        val url = asset.optString("browser_download_url", "").trim()
        val size = asset.optLong("size", 0L)
        val rawDigest = asset.optString("digest", "").removePrefix("sha256:").trim()
        if (!name.lowercase(Locale.US).endsWith(".apk")) continue
        if (!isDirectApkAssetUrl(url) || url == htmlUrl) continue
        if (fallbackApkUrl.isEmpty()) {
          fallbackApkUrl = url
          fallbackApkSize = size
          fallbackAssetDigest = normalizeSha256Hex(rawDigest)
        }
        if (pattern.isNotEmpty() && name.lowercase(Locale.US).contains(pattern)) {
          matchedApkUrl = url
          matchedApkSize = size
          matchedAssetDigest = normalizeSha256Hex(rawDigest)
          break
        }
      }
    }

    val resolvedApkUrl = matchedApkUrl.ifEmpty { fallbackApkUrl }
    val resolvedApkSize = if (matchedApkUrl.isNotEmpty()) matchedApkSize else fallbackApkSize
    val resolvedAssetSha = if (matchedApkUrl.isNotEmpty()) matchedAssetDigest else fallbackAssetDigest
    val hasValidAssetUrl = isDirectApkAssetUrl(resolvedApkUrl)

    if (isDraft || isPrerelease) {
      return RemoteVersionManifest(
        versionName = tag.removePrefix("v").removePrefix("V").ifBlank { currentVersionName },
        versionCode = currentVersionCode,
        minSupportedVersionCode = 1,
        apkDownloadUrl = resolvedApkUrl,
        releaseNotes = relBody,
        releaseDate = publishedAt.take(10),
        updateAvailable = false,
        mandatory = false,
        importance = UpdateImportance.OPTIONAL,
        source = "github_releases",
        releaseTag = tag,
        releaseTitle = relTitle.ifBlank { "ILMORA $tag" },
        apkSha256 = resolvedAssetSha,
        apkSizeBytes = resolvedApkSize,
        hasApkAsset = hasValidAssetUrl,
        validationError =
          if (isDraft) "Draft GitHub release '$tag' ignored."
          else "Pre-release GitHub build '$tag' ignored.",
      )
    }

    if (!companionManifestRaw.isNullOrBlank()) {
      val parsedManifest =
        parseManifestJson(
          body = companionManifestRaw,
          currentVersionCode = currentVersionCode,
          currentVersionName = currentVersionName,
          expectedPackageId = expectedPackageId,
        )
      val finalApkUrl =
        parsedManifest.apkDownloadUrl.takeIf { isDirectApkAssetUrl(it) } ?: resolvedApkUrl
      val finalNotes = parsedManifest.releaseNotes.ifBlank { relBody }
      val finalDate = parsedManifest.releaseDate.ifBlank { publishedAt.take(10) }
      val cleanCompanionSha = normalizeSha256Hex(companionChecksumHex)
      val finalSha =
        parsedManifest.apkSha256
          .ifBlank { resolvedAssetSha }
          .ifBlank { cleanCompanionSha }
      val finalSize = if (parsedManifest.apkSizeBytes > 0L) parsedManifest.apkSizeBytes else resolvedApkSize
      val finalTitle = parsedManifest.releaseTitle.ifBlank { relTitle.ifBlank { "ILMORA $tag" } }
      val finalHasApk = isDirectApkAssetUrl(finalApkUrl)
      val pkgMismatch =
        parsedManifest.packageId.isNotBlank() && parsedManifest.packageId != expectedPackageId
      val isNewer =
        (parsedManifest.versionCode > currentVersionCode) ||
          (currentVersionCode < parsedManifest.minSupportedVersionCode)
      val errMsg =
        when {
          pkgMismatch ->
            "Release package ID mismatch (${parsedManifest.packageId}). Expected $expectedPackageId."
          isNewer && !finalHasApk ->
            "Release ${tag.ifBlank { parsedManifest.versionName }} is published on GitHub, but no installable .apk asset is attached."
          else -> ""
        }
      return parsedManifest.copy(
        apkDownloadUrl = finalApkUrl,
        releaseNotes = finalNotes,
        releaseDate = finalDate,
        releaseTitle = finalTitle,
        apkSha256 = finalSha,
        apkSizeBytes = finalSize,
        updateAvailable = isNewer && finalHasApk && !pkgMismatch,
        source = "github_releases",
        releaseTag = parsedManifest.releaseTag.ifBlank { tag },
        hasApkAsset = finalHasApk,
        validationError = errMsg,
      )
    }

    val metaFromBody = extractMetadataFromReleaseBody(relBody)
    val parsedTagVersion = tag.removePrefix("v").removePrefix("V").ifBlank { relTitle }
    val versionName = metaFromBody.versionName ?: parsedTagVersion.ifBlank { currentVersionName }
    val cleanCompanionSha = normalizeSha256Hex(companionChecksumHex)
    val resolvedSha =
      metaFromBody.apkSha256
        .ifBlank { resolvedAssetSha }
        .ifBlank { cleanCompanionSha }

    val versionCode =
      metaFromBody.versionCode
        ?: if (compareSemver(versionName, currentVersionName) > 0) {
          currentVersionCode + 1
        } else {
          currentVersionCode
        }
    val minCode = metaFromBody.minSupportedVersion ?: 1
    val isMandatory =
      metaFromBody.mandatory ||
        metaFromBody.importance == UpdateImportance.MANDATORY ||
        (currentVersionCode < minCode)
    val importance =
      when {
        isMandatory -> UpdateImportance.MANDATORY
        metaFromBody.importance == UpdateImportance.IMPORTANT -> UpdateImportance.IMPORTANT
        else -> UpdateImportance.OPTIONAL
      }
    val isNewer = (versionCode > currentVersionCode) || (currentVersionCode < minCode)
    val pkgMismatch =
      metaFromBody.packageId.isNotBlank() && metaFromBody.packageId != expectedPackageId
    val validationError =
      when {
        pkgMismatch ->
          "Release package ID mismatch (${metaFromBody.packageId}). Expected $expectedPackageId."
        isNewer && !hasValidAssetUrl ->
          "Release ${tag.ifBlank { versionName }} is published on GitHub, but no installable .apk asset is attached."
        else -> ""
      }

    return RemoteVersionManifest(
      versionName = versionName,
      versionCode = versionCode,
      minSupportedVersionCode = minCode,
      apkDownloadUrl = resolvedApkUrl,
      releaseNotes = relBody.ifBlank { "Published release $tag" },
      releaseDate = publishedAt.take(10),
      updateAvailable = isNewer && hasValidAssetUrl && !pkgMismatch,
      mandatory = isMandatory,
      importance = importance,
      source = "github_releases",
      releaseTag = tag,
      releaseTitle = relTitle.ifBlank { "ILMORA $tag" },
      apkSha256 = resolvedSha,
      apkSizeBytes = resolvedApkSize,
      packageId = metaFromBody.packageId,
      signingSha256 = metaFromBody.signingSha256,
      hasApkAsset = hasValidAssetUrl,
      validationError = validationError,
    )
  }

  private data class ParsedReleaseBodyMeta(
    val versionName: String? = null,
    val versionCode: Int? = null,
    val minSupportedVersion: Int? = null,
    val mandatory: Boolean = false,
    val importance: UpdateImportance = UpdateImportance.OPTIONAL,
    val apkSha256: String = "",
    val packageId: String = "",
    val signingSha256: String = "",
  )

  private fun extractMetadataFromReleaseBody(body: String): ParsedReleaseBodyMeta {
    var vName: String? = null
    var vCode: Int? = null
    var minVer: Int? = null
    var mandatory = false
    var imp = UpdateImportance.OPTIONAL
    var apkSha = ""
    var pkgId = ""
    var signSha = ""

    body.lineSequence().forEach { line ->
      val clean = line.trim().removePrefix("-").removePrefix("*").trim()
      val idx = clean.indexOf(':')
      if (idx > 0) {
        val key = clean.substring(0, idx).trim().lowercase(Locale.US)
        val valStr = clean.substring(idx + 1).trim()
        when (key) {
          "versionname", "version_name" -> if (valStr.isNotBlank()) vName = valStr
          "versioncode", "version_code" -> vCode = valStr.toIntOrNull() ?: vCode
          "minimumsupportedversion", "minsupportedversioncode", "min_supported_version" ->
            minVer = valStr.toIntOrNull() ?: minVer
          "mandatory", "mandatoryupdate", "mandatory_update" ->
            mandatory = valStr.equals("true", ignoreCase = true) || valStr == "1"
          "importance", "updatetype", "update_type" ->
            imp =
              when (valStr.lowercase(Locale.US)) {
                "mandatory" -> UpdateImportance.MANDATORY
                "important" -> UpdateImportance.IMPORTANT
                else -> UpdateImportance.OPTIONAL
              }
          "apksha256", "apk_sha256", "sha256" -> {
            val normalized = normalizeSha256Hex(valStr)
            if (normalized.isNotEmpty()) apkSha = normalized
          }
          "packageid", "package_id", "applicationid" -> if (valStr.isNotBlank()) pkgId = valStr
          "signingsha256", "signing_sha256" -> if (valStr.isNotBlank()) signSha = valStr.uppercase(Locale.US)
        }
      }
    }
    return ParsedReleaseBodyMeta(vName, vCode, minVer, mandatory, imp, apkSha, pkgId, signSha)
  }

  fun compareSemver(a: String, b: String): Int {
    val pa = a.split('.', '-', '_').mapNotNull { it.toIntOrNull() }
    val pb = b.split('.', '-', '_').mapNotNull { it.toIntOrNull() }
    val len = maxOf(pa.size, pb.size)
    for (i in 0 until len) {
      val va = pa.getOrElse(i) { 0 }
      val vb = pb.getOrElse(i) { 0 }
      if (va != vb) return va.compareTo(vb)
    }
    return 0
  }

  private fun isValidGitHubSegment(seg: String): Boolean {
    return seg.isNotBlank() && seg.all { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' }
  }

  fun isDirectApkAssetUrl(url: String): Boolean {
    val clean = url.trim().lowercase(Locale.US)
    if (!clean.startsWith("https://")) return false
    if (clean.contains("/releases/tag/")) return false
    return clean.endsWith(".apk") || clean.contains(".apk?") || clean.contains("/releases/download/")
  }

  fun normalizeSha256Hex(raw: String): String {
    val clean = raw.trim().removePrefix("sha256:").removePrefix("SHA256:").lowercase(Locale.US)
    return if (clean.length == 64 && clean.all { it in '0'..'9' || it in 'a'..'f' }) clean else ""
  }

  fun extractSha256FromChecksumText(raw: String, preferredFileName: String = ""): String {
    if (raw.isBlank()) return ""
    val cleanPreferred = preferredFileName.trim().lowercase(Locale.US)
    val lines = raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    val hexLineRegex = Regex("^([a-fA-F0-9]{64})(?:\\s+\\*?(.+))?$")
    if (cleanPreferred.isNotEmpty()) {
      for (line in lines) {
        val m = hexLineRegex.matchEntire(line) ?: continue
        val filePart = (m.groupValues.getOrNull(2) ?: "").trim().lowercase(Locale.US)
        if (filePart == cleanPreferred || filePart.endsWith("/$cleanPreferred")) {
          return m.groupValues[1].lowercase(Locale.US)
        }
      }
    }
    for (line in lines) {
      val m = hexLineRegex.matchEntire(line) ?: continue
      val filePart = (m.groupValues.getOrNull(2) ?: "").trim().lowercase(Locale.US)
      if (filePart.endsWith(".apk")) {
        return m.groupValues[1].lowercase(Locale.US)
      }
    }
    for (line in lines) {
      val m = hexLineRegex.matchEntire(line)
      if (m != null) return m.groupValues[1].lowercase(Locale.US)
    }
    val anyHex = Regex("\\b([a-fA-F0-9]{64})\\b").find(raw)
    return anyHex?.groupValues?.getOrNull(1)?.lowercase(Locale.US).orEmpty()
  }

  fun computeFileSha256Hex(file: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    FileInputStream(file).use { fis ->
      val buf = ByteArray(16 * 1024)
      while (true) {
        val read = fis.read(buf)
        if (read <= 0) break
        md.update(buf, 0, read)
      }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
  }

  fun getUpdateCacheFiles(updatesDir: File, expectedMinVersionCode: Int): UpdateCacheFiles {
    val versionTag = "v${expectedMinVersionCode.coerceAtLeast(1)}"
    return UpdateCacheFiles(
      partFile = File(updatesDir, "ilmora_update_${versionTag}.apk.part"),
      etagFile = File(updatesDir, "ilmora_update_${versionTag}.etag"),
      apkFile = File(updatesDir, "ilmora_update_${versionTag}.apk"),
    )
  }

  fun cleanupStaleUpdateFiles(updatesDir: File, keepVersionCode: Int) {
    val keepMarker = "_v${keepVersionCode.coerceAtLeast(1)}."
    updatesDir.listFiles()?.forEach { file ->
      if (file.isFile && !file.name.contains(keepMarker)) {
        runCatching { file.delete() }
      }
    }
  }

  private fun getAvailableBytes(dir: File): Long {
    return runCatching { StatFs(dir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
  }

  suspend fun downloadAndVerifyApk(
    context: Context,
    apkUrl: String,
    expectedMinVersionCode: Int = BuildConfig.VERSION_CODE + 1,
    expectedApkSha256: String = "",
    expectedSigningSha256: String = "",
    expectedSizeBytes: Long = 0L,
    requireTrustedChecksum: Boolean = true,
    onProgress: (Int) -> Unit,
  ): Result<File> =
    withContext(Dispatchers.IO) {
      downloadMutex.withLock {
        try {
          if (!ConnectivityObserver(context).isCurrentlyOnline()) {
            error("No internet connection. Connect to Wi-Fi or mobile data to download the update.")
          }
          require(isDirectApkAssetUrl(apkUrl)) {
            "Update URL must point directly to a verified HTTPS .apk asset."
          }
          val cleanExpectedSha = normalizeSha256Hex(expectedApkSha256)
          if (requireTrustedChecksum && cleanExpectedSha.isEmpty()) {
            error(
              "This release does not provide a trusted SHA-256 checksum. Installation blocked to protect your device."
            )
          }

          val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
          cleanupStaleUpdateFiles(updatesDir, expectedMinVersionCode)
          val cacheFiles = getUpdateCacheFiles(updatesDir, expectedMinVersionCode)
          val partFile = cacheFiles.partFile
          val etagFile = cacheFiles.etagFile
          val apkFile = cacheFiles.apkFile

          val minRequiredBytes =
            if (expectedSizeBytes > 0L) expectedSizeBytes + 20L * 1024L * 1024L
            else 40L * 1024L * 1024L
          val availBefore = getAvailableBytes(updatesDir)
          if (availBefore < minRequiredBytes) {
            error(
              "Insufficient free storage space (${availBefore / (1024L * 1024L)} MB available). Free up space and retry."
            )
          }

          val existingBytes = if (partFile.exists()) partFile.length() else 0L
          val storedEtag = if (etagFile.exists()) etagFile.readText().trim() else ""
          val canAttemptResume = existingBytes > 0L && storedEtag.isNotBlank()
          if (existingBytes > 0L && !canAttemptResume) {
            partFile.delete()
          }

          val reqBuilder =
            Request.Builder()
              .url(apkUrl)
              .header("User-Agent", IlmoraHttpClient.userAgent)
              .get()
          if (canAttemptResume) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
            reqBuilder.header("If-Range", storedEtag)
          }

          httpClient.newCall(reqBuilder.build()).execute().use { response ->
            val appendMode = response.code == 206 && canAttemptResume
            if (response.code == 401 || response.code == 403 || response.code == 429) {
              error(IlmoraHttpClient.formatGitHubHttpError(response))
            }
            if (response.code == 416 && partFile.exists()) {
              partFile.delete()
              etagFile.delete()
              error("Download offset expired. Tap Update Now to restart cleanly.")
            }
            if (!response.isSuccessful) {
              error("APK download failed with HTTP ${response.code}.")
            }
            val body = response.body ?: error("Empty APK download response.")
            val contentLen = body.contentLength()
            val totalBytes = if (appendMode && contentLen > 0) existingBytes + contentLen else contentLen
            var downloaded = if (appendMode) existingBytes else 0L

            val remainingToWrite = if (totalBytes > 0) (totalBytes - downloaded).coerceAtLeast(0L) else 0L
            if (remainingToWrite > 0L) {
              val availNow = getAvailableBytes(updatesDir)
              if (availNow < remainingToWrite + 10L * 1024L * 1024L) {
                error("Insufficient free storage to complete APK download.")
              }
            }

            if (!appendMode && partFile.exists()) {
              partFile.delete()
            }
            val respEtag = response.header("ETag")?.trim().orEmpty()
            if (respEtag.isNotBlank()) {
              runCatching { etagFile.writeText(respEtag) }
            }

            body.byteStream().use { input ->
              FileOutputStream(partFile, appendMode).use { output ->
                val buffer = ByteArray(16 * 1024)
                var lastPct = -1
                while (true) {
                  currentCoroutineContext().ensureActive()
                  val read = input.read(buffer)
                  if (read <= 0) break
                  output.write(buffer, 0, read)
                  downloaded += read
                  if (totalBytes > 0) {
                    val pct = ((downloaded * 100) / totalBytes).toInt().coerceIn(0, 100)
                    if (pct != lastPct) {
                      lastPct = pct
                      onProgress(pct)
                    }
                  }
                }
                output.fd.sync()
              }
            }
            if (totalBytes > 0 && downloaded != totalBytes) {
              error("Download interrupted ($downloaded of $totalBytes bytes). Tap Retry Download to resume.")
            }
          }

          currentCoroutineContext().ensureActive()
          if (apkFile.exists()) apkFile.delete()
          if (!partFile.renameTo(apkFile)) {
            partFile.copyTo(apkFile, overwrite = true)
            partFile.delete()
          }
          etagFile.delete()

          verifyDownloadedApkCompatibility(
            context = context,
            apkFile = apkFile,
            expectedMinVersionCode = expectedMinVersionCode,
            expectedApkSha256 = cleanExpectedSha,
            expectedSigningSha256 = expectedSigningSha256,
            requireSha256 = requireTrustedChecksum,
          )
          Result.success(apkFile)
        } catch (ce: CancellationException) {
          throw ce
        } catch (t: Throwable) {
          Result.failure(t)
        }
      }
    }

  fun verifyDownloadedApkCompatibility(
    context: Context,
    apkFile: File,
    expectedMinVersionCode: Int = BuildConfig.VERSION_CODE + 1,
    expectedApkSha256: String = "",
    expectedSigningSha256: String = "",
    requireSha256: Boolean = false,
  ) {
    if (!apkFile.exists() || apkFile.length() < 100_000L) {
      error("Downloaded file is too small or missing to be a valid ILMORA APK.")
    }

    val magic = ByteArray(4)
    FileInputStream(apkFile).use { fis ->
      if (fis.read(magic) != 4 || magic[0] != 0x50.toByte() || magic[1] != 0x4B.toByte()) {
        error("Downloaded file is not a valid APK archive.")
      }
    }

    val cleanExpectedSha = normalizeSha256Hex(expectedApkSha256)
    if (requireSha256 && cleanExpectedSha.isEmpty()) {
      apkFile.delete()
      error("Missing published SHA-256 checksum. Installation aborted for security.")
    }
    if (cleanExpectedSha.isNotEmpty()) {
      val actualSha = computeFileSha256Hex(apkFile)
      if (!actualSha.equals(cleanExpectedSha, ignoreCase = true)) {
        apkFile.delete()
        error("APK SHA-256 checksum verification failed. File may be corrupted or tampered with.")
      }
    }

    val pm = context.packageManager
    val flags =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        PackageManager.GET_SIGNING_CERTIFICATES
      } else {
        @Suppress("DEPRECATION")
        PackageManager.GET_SIGNATURES
      }

    val archiveInfo =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
      } else {
        @Suppress("DEPRECATION")
        pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
      } ?: error("Android could not parse the downloaded APK package manifest.")

    if (archiveInfo.packageName != context.packageName) {
      apkFile.delete()
      error(
        "Package ID mismatch (${archiveInfo.packageName}). Update aborted because it does not match ${context.packageName}."
      )
    }

    val archiveVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
    val installedVersionCode = getInstalledVersionCode(context)
    if (archiveVersionCode <= installedVersionCode) {
      error(
        "Downloaded APK version code ($archiveVersionCode) is not newer than installed build ($installedVersionCode)."
      )
    }
    if (archiveVersionCode < expectedMinVersionCode) {
      error(
        "Downloaded APK version code ($archiveVersionCode) does not match expected update version ($expectedMinVersionCode)."
      )
    }

    val installedCerts = getInstalledSigningSha256List(context)
    val archiveCerts = extractSigningSha256List(archiveInfo)
    val cleanExpectedSign = expectedSigningSha256.trim().replace(":", "").lowercase(Locale.US)
    if (cleanExpectedSign.length == 64 && archiveCerts.isNotEmpty()) {
      val matchesExpected =
        archiveCerts.any { it.replace(":", "").lowercase(Locale.US) == cleanExpectedSign }
      if (!matchesExpected) {
        apkFile.delete()
        error("Signing certificate does not match published ILMORA release signature.")
      }
    }
    if (installedCerts.isNotEmpty()) {
      if (archiveCerts.isEmpty() || installedCerts.intersect(archiveCerts.toSet()).isEmpty()) {
        apkFile.delete()
        error(
          "Signing certificate mismatch. The downloaded APK is signed with a different keystore than your installed ILMORA app and cannot install as an update."
        )
      }
    }
  }

  fun canInstallPackages(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      context.packageManager.canRequestPackageInstalls()
    } else {
      true
    }
  }

  fun createUnknownSourcesSettingsIntent(context: Context): Intent {
    return Intent(
      Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
      Uri.parse("package:${context.packageName}"),
    )
  }

  fun createApkInstallerIntent(context: Context, apkFile: File): Intent {
    val contentUri =
      FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
    return Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(contentUri, "application/vnd.android.package-archive")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      putExtra(Intent.EXTRA_RETURN_RESULT, true)
    }
  }

  fun launchApkInstallerWithPermissionCheck(
    context: Context,
    apkFile: File,
  ): ApkInstallLaunchResult {
    if (!canInstallPackages(context)) {
      context.startActivity(
        createUnknownSourcesSettingsIntent(context).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      )
      return ApkInstallLaunchResult.PermissionRequired(apkFile)
    }

    context.startActivity(
      createApkInstallerIntent(context, apkFile).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    )
    return ApkInstallLaunchResult.InstallerLaunched
  }

  fun getInstalledVersionCode(context: Context): Long {
    val pkg =
      runCatching {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
              context.packageName,
              PackageManager.PackageInfoFlags.of(0L),
            )
          } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
          }
        }
        .getOrNull()
    return if (pkg != null) PackageInfoCompat.getLongVersionCode(pkg)
    else BuildConfig.VERSION_CODE.toLong()
  }

  fun getInstalledSigningSha256List(context: Context): List<String> {
    val pm = context.packageManager
    val flags =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        PackageManager.GET_SIGNING_CERTIFICATES
      } else {
        @Suppress("DEPRECATION")
        PackageManager.GET_SIGNATURES
      }
    val pkgInfo =
      runCatching {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
          } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, flags)
          }
        }
        .getOrNull() ?: return emptyList()
    return extractSigningSha256List(pkgInfo)
  }

  @Suppress("DEPRECATION")
  fun extractSigningSha256List(pkgInfo: PackageInfo): List<String> {
    val sigs: Array<Signature>? =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val si = pkgInfo.signingInfo
        when {
          si == null -> null
          si.hasMultipleSigners() -> si.apkContentsSigners
          else -> si.signingCertificateHistory
        }
      } else {
        pkgInfo.signatures
      }
    if (sigs.isNullOrEmpty()) return emptyList()
    val md = MessageDigest.getInstance("SHA-256")
    return sigs.map { sig ->
      md.digest(sig.toByteArray()).joinToString(":") { b -> "%02X".format(b) }
    }
  }
}
