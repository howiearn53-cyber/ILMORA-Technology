package com.example

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.nio.charset.StandardCharsets
import java.util.Locale

object GitHubControlClient {
  private val jsonMedia = "application/json; charset=utf-8".toMediaType()
  private val apkMedia = "application/vnd.android.package-archive".toMediaType()

  private val client
    get() = IlmoraHttpClient.shared

  private val protectedFilePatterns =
    listOf(
      Regex("^\\.git(/|$)", RegexOption.IGNORE_CASE),
      Regex("\\.jks$", RegexOption.IGNORE_CASE),
      Regex("\\.keystore$", RegexOption.IGNORE_CASE),
      Regex("debug\\.keystore", RegexOption.IGNORE_CASE),
      Regex("local\\.properties$", RegexOption.IGNORE_CASE),
      Regex("(^|/)\\.env($|\\.)", RegexOption.IGNORE_CASE),
      Regex("google-services\\.json$", RegexOption.IGNORE_CASE),
      Regex("signingConfigs", RegexOption.IGNORE_CASE),
    )

  fun isProtectedRepoPath(path: String): Boolean {
    val clean = path.trim().replace('\\', '/').trimStart('/')
    if (clean.isBlank() || clean.contains("..")) return true
    return protectedFilePatterns.any { it.containsMatchIn(clean) }
  }

  private fun isValidSegment(seg: String): Boolean {
    return seg.isNotBlank() && seg.all { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' }
  }

  suspend fun fetchControlCenterSnapshot(owner: String, repo: String): String =
    withContext(Dispatchers.IO) {
      runCatching {
          val cleanOwner = owner.trim().ifBlank { IlmoraConfigStore.DEFAULT_GITHUB_OWNER }
          val cleanRepo = repo.trim().ifBlank { IlmoraConfigStore.DEFAULT_GITHUB_REPO }
          require(isValidSegment(cleanOwner) && isValidSegment(cleanRepo)) {
            "Invalid GitHub repository owner or name."
          }

          val base = "https://api.github.com/repos/$cleanOwner/$cleanRepo"
          val repoCall = getGitHubJsonObject(base)
          if (!repoCall.ok || repoCall.obj == null) {
            val friendlyMsg =
              when {
                repoCall.status == 404 ->
                  "GitHub repository '$cleanOwner/$cleanRepo' was not found or is currently private (HTTP 404). Make sure https://github.com/$cleanOwner/$cleanRepo exists and is Public."
                repoCall.errorMessage.isNotBlank() -> repoCall.errorMessage
                else -> "Unable to reach GitHub repository $cleanOwner/$cleanRepo (HTTP ${repoCall.status})."
              }
            return@runCatching JSONObject()
              .put("ok", false)
              .put("status", repoCall.status)
              .put("message", friendlyMsg)
              .toString()
          }

          val repoObj = repoCall.obj
          val defaultBranch = repoObj.optString("default_branch", "main")
          val branchesArr = getGitHubJsonArray("$base/branches?per_page=30").arr ?: JSONArray()
          val commitsArr = getGitHubJsonArray("$base/commits?per_page=20").arr ?: JSONArray()
          val tagsArr = getGitHubJsonArray("$base/tags?per_page=30").arr ?: JSONArray()
          val releasesArr = getGitHubJsonArray("$base/releases?per_page=20").arr ?: JSONArray()
          val workflowsObj = getGitHubJsonObject("$base/actions/workflows").obj
          val runsObj = getGitHubJsonObject("$base/actions/runs?per_page=15").obj

          val releasesParsed = JSONArray()
          for (i in 0 until releasesArr.length()) {
            val rel = releasesArr.optJSONObject(i) ?: continue
            val assetsArr = rel.optJSONArray("assets")
            val apkAsset = findApkAsset(assetsArr)
            var companionJson: String? = null
            var companionSha = ""
            if (i < 5 && assetsArr != null) {
              val apkName = apkAsset?.optString("name", "").orEmpty()
              for (j in 0 until assetsArr.length()) {
                val a = assetsArr.optJSONObject(j) ?: continue
                val aname = a.optString("name", "").lowercase(Locale.US)
                val aurl = a.optString("browser_download_url", "").trim()
                if (!aurl.startsWith("https://", ignoreCase = true)) continue
                if (companionJson == null && (aname == "version.json" || aname == "ilmora-version.json" || aname == "manifest.json")) {
                  companionJson = fetchPublicText(aurl)
                } else if (companionSha.isEmpty() && (aname.endsWith(".sha256") || aname == "sha256sums.txt" || aname == "checksums.txt")) {
                  val txt = fetchPublicText(aurl).orEmpty()
                  companionSha = UpdateManager.extractSha256FromChecksumText(txt, apkName)
                }
              }
            }
            val parsedMeta =
              UpdateManager.parseGitHubReleaseJson(
                releaseRaw = rel.toString(),
                companionManifestRaw = companionJson,
                currentVersionCode = BuildConfig.VERSION_CODE,
                currentVersionName = BuildConfig.VERSION_NAME,
                companionChecksumHex = companionSha,
              )
            releasesParsed.put(
              JSONObject()
                .put("id", rel.optLong("id", 0L))
                .put("tagName", rel.optString("tag_name", ""))
                .put("name", rel.optString("name", ""))
                .put("htmlUrl", rel.optString("html_url", ""))
                .put("publishedAt", rel.optString("published_at", ""))
                .put("prerelease", rel.optBoolean("prerelease", false))
                .put("draft", rel.optBoolean("draft", false))
                .put("versionName", parsedMeta.versionName)
                .put("versionCode", parsedMeta.versionCode)
                .put("releaseNotes", parsedMeta.releaseNotes)
                .put("importance", parsedMeta.importance.name.lowercase(Locale.US))
                .put("apkDownloadUrl", parsedMeta.apkDownloadUrl)
                .put("apkSizeBytes", parsedMeta.apkSizeBytes)
                .put("apkSha256", parsedMeta.apkSha256)
                .put("apkFileName", apkAsset?.optString("name", "") ?: "")
                .put("downloadCount", apkAsset?.optInt("download_count", 0) ?: 0)
            )
          }

          val compactCommits = JSONArray()
          for (i in 0 until commitsArr.length()) {
            val c = commitsArr.optJSONObject(i) ?: continue
            val commitObj = c.optJSONObject("commit")
            val authorObj = commitObj?.optJSONObject("author")
            compactCommits.put(
              JSONObject()
                .put("sha", c.optString("sha", ""))
                .put("shortSha", c.optString("sha", "").take(7))
                .put("message", commitObj?.optString("message", "") ?: "")
                .put("author", authorObj?.optString("name", "Unknown") ?: "Unknown")
                .put("date", authorObj?.optString("date", "") ?: "")
                .put("htmlUrl", c.optString("html_url", ""))
            )
          }

          val compactBranches = JSONArray()
          for (i in 0 until branchesArr.length()) {
            val b = branchesArr.optJSONObject(i) ?: continue
            val cObj = b.optJSONObject("commit")
            val name = b.optString("name", "")
            compactBranches.put(
              JSONObject()
                .put("name", name)
                .put("isDefault", name == defaultBranch)
                .put("protected", b.optBoolean("protected", false))
                .put("commitSha", cObj?.optString("sha", "") ?: "")
            )
          }

          val compactTags = JSONArray()
          for (i in 0 until tagsArr.length()) {
            val t = tagsArr.optJSONObject(i) ?: continue
            compactTags.put(
              JSONObject()
                .put("name", t.optString("name", ""))
                .put("commitSha", t.optJSONObject("commit")?.optString("sha", "") ?: "")
            )
          }

          val latestRelease = if (releasesParsed.length() > 0) releasesParsed.optJSONObject(0) else null
          val latestCommit = if (compactCommits.length() > 0) compactCommits.optJSONObject(0) else null

          JSONObject()
            .apply {
              put("ok", true)
              put("syncedAt", java.time.Instant.now().toString())
              put(
                "repo",
                JSONObject()
                  .put("owner", cleanOwner)
                  .put("name", cleanRepo)
                  .put("fullName", repoObj.optString("full_name", "$cleanOwner/$cleanRepo"))
                  .put("htmlUrl", repoObj.optString("html_url", "https://github.com/$cleanOwner/$cleanRepo"))
                  .put("visibility", repoObj.optString("visibility", if (repoObj.optBoolean("private")) "private" else "public"))
                  .put("defaultBranch", defaultBranch)
                  .put("openIssues", repoObj.optInt("open_issues_count", 0))
                  .put("stars", repoObj.optInt("stargazers_count", 0))
                  .put("pushedAt", repoObj.optString("pushed_at", ""))
                  .put("updatedAt", repoObj.optString("updated_at", ""))
              )
              put("latestCommit", latestCommit ?: JSONObject.NULL)
              put("latestRelease", latestRelease ?: JSONObject.NULL)
              put("branches", compactBranches)
              put("commits", compactCommits)
              put("tags", compactTags)
              put("releases", releasesParsed)
              put("workflows", workflowsObj?.optJSONArray("workflows") ?: JSONArray())
              put("workflowRuns", compactWorkflowRuns(runsObj?.optJSONArray("workflow_runs")))
            }
            .toString()
        }
        .getOrElse { err ->
          JSONObject()
            .put("ok", false)
            .put("message", err.localizedMessage ?: "Failed to sync GitHub repository.")
            .toString()
        }
    }

  private fun findApkAsset(assets: JSONArray?): JSONObject? {
    if (assets == null) return null
    for (i in 0 until assets.length()) {
      val a = assets.optJSONObject(i) ?: continue
      if (a.optString("name", "").lowercase(Locale.US).endsWith(".apk")) return a
    }
    return null
  }

  private fun compactWorkflowRuns(runs: JSONArray?): JSONArray {
    val out = JSONArray()
    if (runs == null) return out
    for (i in 0 until runs.length()) {
      val r = runs.optJSONObject(i) ?: continue
      out.put(
        JSONObject()
          .put("id", r.optLong("id", 0L))
          .put("name", r.optString("name", ""))
          .put("status", r.optString("status", ""))
          .put("conclusion", r.optString("conclusion", ""))
          .put("branch", r.optString("head_branch", ""))
          .put("event", r.optString("event", ""))
          .put("headSha", r.optString("head_sha", "").take(7))
          .put("createdAt", r.optString("created_at", ""))
          .put("htmlUrl", r.optString("html_url", ""))
      )
    }
    return out
  }

  suspend fun fetchCommitDetail(owner: String, repo: String, sha: String): String =
    withContext(Dispatchers.IO) {
      runCatching {
          require(isValidSegment(owner) && isValidSegment(repo) && sha.matches(Regex("^[a-fA-F0-9]{6,40}$"))) {
            "Invalid commit lookup parameters."
          }
          val call = getGitHubJsonObject("https://api.github.com/repos/$owner/$repo/commits/$sha")
          if (!call.ok || call.obj == null) {
            return@runCatching JSONObject()
              .put("ok", false)
              .put("message", call.errorMessage.ifBlank { "Commit lookup failed (HTTP ${call.status})." })
              .toString()
          }
          val files = JSONArray()
          val rawFiles = call.obj.optJSONArray("files")
          if (rawFiles != null) {
            for (i in 0 until rawFiles.length()) {
              val f = rawFiles.optJSONObject(i) ?: continue
              files.put(
                JSONObject()
                  .put("filename", f.optString("filename", ""))
                  .put("status", f.optString("status", ""))
                  .put("additions", f.optInt("additions", 0))
                  .put("deletions", f.optInt("deletions", 0))
              )
            }
          }
          val cObj = call.obj.optJSONObject("commit")
          JSONObject()
            .put("ok", true)
            .put("sha", call.obj.optString("sha", sha))
            .put("message", cObj?.optString("message", "") ?: "")
            .put("author", cObj?.optJSONObject("author")?.optString("name", "") ?: "")
            .put("date", cObj?.optJSONObject("author")?.optString("date", "") ?: "")
            .put("stats", call.obj.optJSONObject("stats") ?: JSONObject())
            .put("files", files)
            .toString()
        }
        .getOrElse { err ->
          JSONObject().put("ok", false).put("message", err.localizedMessage ?: "Commit lookup error.").toString()
        }
    }

  suspend fun fetchRepoContents(owner: String, repo: String, path: String, branch: String): String =
    withContext(Dispatchers.IO) {
      runCatching {
          require(isValidSegment(owner) && isValidSegment(repo)) { "Invalid GitHub repository." }
          val cleanPath = path.trim().replace('\\', '/').trim('/')
          require(!cleanPath.contains("..")) { "Invalid repository path." }
          val encodedPath =
            if (cleanPath.isEmpty()) ""
            else cleanPath.split('/').joinToString("/") { android.net.Uri.encode(it) }
          val refParam = if (branch.isNotBlank()) "?ref=${android.net.Uri.encode(branch.trim())}" else ""
          val url =
            if (encodedPath.isEmpty()) "https://api.github.com/repos/$owner/$repo/contents$refParam"
            else "https://api.github.com/repos/$owner/$repo/contents/$encodedPath$refParam"

          val req =
            Request.Builder()
              .url(url)
              .header("Accept", "application/vnd.github+json")
              .header("X-GitHub-Api-Version", "2022-11-28")
              .header("User-Agent", "ILMORA-Android/${BuildConfig.VERSION_NAME}")
              .get()
              .build()

          client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
              val msg = runCatching { JSONObject(raw).optString("message") }.getOrNull().orEmpty()
              return@runCatching JSONObject()
                .put("ok", false)
                .put("status", resp.code)
                .put("message", msg.ifBlank { "GitHub contents API returned HTTP ${resp.code}." })
                .toString()
            }

            if (raw.trimStart().startsWith("[")) {
              val rawArr = JSONArray(raw)
              val entries = JSONArray()
              for (i in 0 until rawArr.length()) {
                val item = rawArr.optJSONObject(i) ?: continue
                val itemPath = item.optString("path", "")
                entries.put(
                  JSONObject()
                    .put("name", item.optString("name", ""))
                    .put("path", itemPath)
                    .put("type", item.optString("type", "file"))
                    .put("size", item.optLong("size", 0L))
                    .put("sha", item.optString("sha", ""))
                    .put("protected", isProtectedRepoPath(itemPath))
                )
              }
              return@runCatching JSONObject()
                .put("ok", true)
                .put("kind", "dir")
                .put("path", cleanPath)
                .put("entries", entries)
                .toString()
            }

            val fileObj = JSONObject(raw)
            val filePath = fileObj.optString("path", cleanPath)
            val encoding = fileObj.optString("encoding", "")
            val b64 = fileObj.optString("content", "").replace("\n", "")
            val size = fileObj.optLong("size", 0L)
            var previewText = ""
            var decodedTooLarge = false
            if (size > 260_000L) {
              decodedTooLarge = true
            } else if (encoding == "base64" && b64.isNotBlank()) {
              runCatching {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                if (bytes.none { it == 0.toByte() }) {
                  previewText = String(bytes, StandardCharsets.UTF_8)
                }
              }
            }

            val fileHistory =
              if (encodedPath.isNotEmpty()) {
                getGitHubJsonArray("https://api.github.com/repos/$owner/$repo/commits?path=$encodedPath&per_page=8").arr
                  ?: JSONArray()
              } else JSONArray()
            val compactHist = JSONArray()
            for (i in 0 until fileHistory.length()) {
              val c = fileHistory.optJSONObject(i) ?: continue
              val cm = c.optJSONObject("commit")
              compactHist.put(
                JSONObject()
                  .put("shortSha", c.optString("sha", "").take(7))
                  .put("message", cm?.optString("message", "") ?: "")
                  .put("author", cm?.optJSONObject("author")?.optString("name", "") ?: "")
                  .put("date", cm?.optJSONObject("author")?.optString("date", "") ?: "")
              )
            }

            JSONObject()
              .put("ok", true)
              .put("kind", "file")
              .put("path", filePath)
              .put("name", fileObj.optString("name", ""))
              .put("sha", fileObj.optString("sha", ""))
              .put("size", size)
              .put("htmlUrl", fileObj.optString("html_url", ""))
              .put("protected", isProtectedRepoPath(filePath))
              .put("tooLargeToEdit", decodedTooLarge)
              .put("contentText", previewText)
              .put("history", compactHist)
              .toString()
          }
        }
        .getOrElse { err ->
          JSONObject().put("ok", false).put("message", err.localizedMessage ?: "Failed to load repository path.").toString()
        }
    }

  suspend fun fetchBackendStatus(backendBaseUrl: String, adminSecret: String): String =
    withContext(Dispatchers.IO) {
      val cleanUrl = backendBaseUrl.trim().trimEnd('/')
      if (!cleanUrl.startsWith("https://", ignoreCase = true)) {
        return@withContext JSONObject()
          .put("ok", false)
          .put("configured", false)
          .put("message", "HTTPS Secure Backend API URL is not configured yet.")
          .toString()
      }

      runCatching {
          val healthReq =
            Request.Builder()
              .url("$cleanUrl/health")
              .header("User-Agent", "ILMORA-Android/${BuildConfig.VERSION_NAME}")
              .get()
              .build()
          val healthObj =
            client.newCall(healthReq).execute().use { resp ->
              JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
            }

          if (adminSecret.isBlank()) {
            return@runCatching JSONObject()
              .put("ok", true)
              .put("configured", true)
              .put("authenticated", false)
              .put("health", healthObj)
              .put("message", "Backend reachable. Enter Admin Backend Secret to unlock authenticated write operations.")
              .toString()
          }

          val statusReq =
            Request.Builder()
              .url("$cleanUrl/api/github/status")
              .header("X-Ilmora-Admin-Secret", adminSecret.trim())
              .header("User-Agent", "ILMORA-Android/${BuildConfig.VERSION_NAME}")
              .get()
              .build()
          client.newCall(statusReq).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val parsed = runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject()
            parsed.put("configured", true)
            parsed.put("authenticated", resp.isSuccessful)
            parsed.put("health", healthObj)
            parsed.toString()
          }
        }
        .getOrElse { err ->
          JSONObject()
            .put("ok", false)
            .put("configured", true)
            .put("authenticated", false)
            .put("message", err.localizedMessage ?: "Failed to connect to Secure Backend.")
            .toString()
        }
    }

  suspend fun commitFileViaBackend(
    backendBaseUrl: String,
    adminSecret: String,
    path: String,
    branch: String,
    commitMessage: String,
    contentText: String,
    contentBase64: String,
    sha: String,
    adminId: String,
  ): String =
    withContext(Dispatchers.IO) {
      val cleanUrl = backendBaseUrl.trim().trimEnd('/')
      if (!cleanUrl.startsWith("https://", ignoreCase = true)) {
        return@withContext JSONObject()
          .put("ok", false)
          .put("message", "Secure HTTPS Backend API URL must be configured before committing files.")
          .toString()
      }
      if (adminSecret.isBlank()) {
        return@withContext JSONObject()
          .put("ok", false)
          .put("message", "Admin Backend Authorization Secret is required for repository writes.")
          .toString()
      }
      if (isProtectedRepoPath(path)) {
        return@withContext JSONObject()
          .put("ok", false)
          .put("message", "Blocked: critical repository file ($path) cannot be modified from the app.")
          .toString()
      }

      runCatching {
          val payload =
            JSONObject().apply {
              put("path", path.trim())
              put("branch", branch.trim().ifBlank { "main" })
              put("message", commitMessage.trim())
              if (contentBase64.isNotBlank()) put("contentBase64", contentBase64)
              else put("contentText", contentText)
              if (sha.isNotBlank()) put("sha", sha)
              put("adminId", adminId.ifBlank { "ADMIN" })
            }
          val req =
            Request.Builder()
              .url("$cleanUrl/api/github/files/commit")
              .header("X-Ilmora-Admin-Secret", adminSecret.trim())
              .header("User-Agent", "ILMORA-Android/${BuildConfig.VERSION_NAME}")
              .post(payload.toString().toRequestBody(jsonMedia))
              .build()

          client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val parsed = runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject()
            if (!resp.isSuccessful) {
              parsed.put("ok", false)
              if (!parsed.has("message")) {
                parsed.put("message", "Backend commit returned HTTP ${resp.code}.")
              }
            }
            parsed.toString()
          }
        }
        .getOrElse { err ->
          JSONObject()
            .put("ok", false)
            .put("message", err.localizedMessage ?: "File commit request failed.")
            .toString()
        }
    }

  suspend fun uploadAndPublishReleaseViaBackend(
    context: Context,
    backendBaseUrl: String,
    adminSecret: String,
    stagedApkPath: String,
    versionName: String,
    versionCode: Long,
    releaseTag: String,
    releaseTitle: String,
    releaseNotes: String,
    importance: String,
    mandatory: Boolean,
    minSupportedVersion: Int,
    adminId: String,
    onProgress: (Int) -> Unit,
  ): String =
    withContext(Dispatchers.IO) {
      val cleanUrl = backendBaseUrl.trim().trimEnd('/')
      if (!cleanUrl.startsWith("https://", ignoreCase = true)) {
        return@withContext JSONObject()
          .put("ok", false)
          .put("message", "Secure HTTPS Backend API URL is not configured. Cannot publish APK release without backend.")
          .toString()
      }
      if (adminSecret.isBlank()) {
        return@withContext JSONObject()
          .put("ok", false)
          .put("message", "Admin Backend Authorization Secret is required to upload and publish releases.")
          .toString()
      }

      runCatching {
          val apkFile = File(stagedApkPath)
          val inspected = ApkInspector.inspectApkFile(context, apkFile)
          if (!inspected.compatible) {
            return@runCatching JSONObject()
              .put("ok", false)
              .put("message", inspected.errorMessage.ifBlank { "Selected APK is incompatible with existing ILMORA installations." })
              .toString()
          }

          val totalLen = apkFile.length()
          val streamingBody =
            object : RequestBody() {
              override fun contentType() = apkMedia
              override fun contentLength() = totalLen
              override fun writeTo(sink: BufferedSink) {
                FileInputStream(apkFile).use { fis ->
                  val buf = ByteArray(16 * 1024)
                  var sent = 0L
                  var lastPct = -1
                  while (true) {
                    val read = fis.read(buf)
                    if (read <= 0) break
                    sink.write(buf, 0, read)
                    sent += read
                    val pct = ((sent * 100) / totalLen).toInt().coerceIn(0, 100)
                    if (pct != lastPct) {
                      lastPct = pct
                      onProgress(pct)
                    }
                  }
                }
              }
            }

          val encodedNotesB64 =
            Base64.encodeToString(releaseNotes.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)

          val req =
            Request.Builder()
              .url("$cleanUrl/api/github/releases/upload-and-publish")
              .header("X-Ilmora-Admin-Secret", adminSecret.trim())
              .header("X-Ilmora-Version-Name", versionName.trim())
              .header("X-Ilmora-Version-Code", versionCode.toString())
              .header("X-Ilmora-Release-Tag", releaseTag.trim().ifBlank { "v${versionName.trim()}" })
              .header("X-Ilmora-Release-Title", releaseTitle.trim().ifBlank { "ILMORA v${versionName.trim()}" })
              .header("X-Ilmora-Release-Notes", encodedNotesB64)
              .header("X-Ilmora-Importance", importance.trim().ifBlank { "optional" })
              .header("X-Ilmora-Mandatory", mandatory.toString())
              .header("X-Ilmora-Min-Version", minSupportedVersion.coerceAtLeast(1).toString())
              .header("X-Ilmora-Expected-Sha256", inspected.sha256)
              .header("X-Ilmora-Package-Id", inspected.packageName)
              .header("X-Ilmora-Signing-Sha256", inspected.signingSha256)
              .header("X-Ilmora-Apk-Filename", inspected.fileName.ifBlank { "ILMORA_v${versionName.trim()}.apk" })
              .header("X-Ilmora-Admin-Id", adminId.ifBlank { "ADMIN" })
              .header("User-Agent", "ILMORA-Android/${BuildConfig.VERSION_NAME}")
              .post(streamingBody)
              .build()

          client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val parsed = runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject()
            if (!resp.isSuccessful) {
              parsed.put("ok", false)
              if (!parsed.has("message")) {
                parsed.put("message", "Release publish failed (HTTP ${resp.code}).")
              }
            }
            parsed.toString()
          }
        }
        .getOrElse { err ->
          JSONObject()
            .put("ok", false)
            .put("message", err.localizedMessage ?: "APK upload & publish failed.")
            .toString()
        }
    }

  private data class HttpObjResult(val ok: Boolean, val status: Int, val obj: JSONObject?, val errorMessage: String = "")
  private data class HttpArrResult(val ok: Boolean, val status: Int, val arr: JSONArray?)

  private fun getGitHubJsonObject(url: String): HttpObjResult {
    val req =
      Request.Builder()
        .url(url)
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")
        .header("User-Agent", IlmoraHttpClient.userAgent)
        .get()
        .build()
    return client.newCall(req).execute().use { resp ->
      val raw = resp.body?.string().orEmpty()
      val obj = runCatching { JSONObject(raw) }.getOrNull()
      val errMsg = if (!resp.isSuccessful) IlmoraHttpClient.formatGitHubHttpError(resp, raw) else ""
      HttpObjResult(resp.isSuccessful, resp.code, obj, errMsg)
    }
  }

  private fun getGitHubJsonArray(url: String): HttpArrResult {
    val req =
      Request.Builder()
        .url(url)
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")
        .header("User-Agent", IlmoraHttpClient.userAgent)
        .get()
        .build()
    return client.newCall(req).execute().use { resp ->
      val raw = resp.body?.string().orEmpty()
      val arr = if (resp.isSuccessful) runCatching { JSONArray(raw) }.getOrNull() else null
      HttpArrResult(resp.isSuccessful, resp.code, arr)
    }
  }

  private fun fetchPublicText(url: String): String? {
    if (!url.startsWith("https://", ignoreCase = true)) return null
    return runCatching {
      val req =
        Request.Builder()
          .url(url)
          .header("Accept", "*/*")
          .header("User-Agent", IlmoraHttpClient.userAgent)
          .get()
          .build()
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return@use null
        resp.body?.string()?.take(256 * 1024)
      }
    }.getOrNull()
  }
}
