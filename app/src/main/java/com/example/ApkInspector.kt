package com.example

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.content.pm.PackageInfoCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets

data class InspectedApkResult(
  val ok: Boolean,
  val compatible: Boolean,
  val fileName: String,
  val stagedPath: String,
  val sizeBytes: Long,
  val sha256: String,
  val packageName: String,
  val versionName: String,
  val versionCode: Long,
  val signingSha256: String,
  val compatibilityErrors: List<String>,
  val errorMessage: String = "",
)

object ApkInspector {
  private const val MAX_STAGED_APK_BYTES = 120L * 1024L * 1024L // 120 MB
  private const val MAX_REPO_FILE_BYTES = 1_500_000L // 1.5 MB for controlled repo upload

  fun stageAndInspectApkUri(context: Context, uri: Uri): InspectedApkResult {
    return runCatching {
        val displayName = queryDisplayName(context, uri).ifBlank { "ilmora_release.apk" }
        val stagingDir = File(context.cacheDir, "staging").apply { mkdirs() }
        val stagedFile = File(stagingDir, "selected_release.apk")
        if (stagedFile.exists()) stagedFile.delete()

        var totalBytes = 0L
        context.contentResolver.openInputStream(uri)?.use { input ->
          FileOutputStream(stagedFile).use { output ->
            val buf = ByteArray(16 * 1024)
            while (true) {
              val read = input.read(buf)
              if (read <= 0) break
              totalBytes += read
              if (totalBytes > MAX_STAGED_APK_BYTES) {
                stagedFile.delete()
                error("Selected APK exceeds the 120 MB upload size limit.")
              }
              output.write(buf, 0, read)
            }
            output.fd.sync()
          }
        } ?: error("Unable to open the selected APK file.")

        inspectApkFile(context, stagedFile, displayName)
      }
      .getOrElse { err ->
        InspectedApkResult(
          ok = false,
          compatible = false,
          fileName = "",
          stagedPath = "",
          sizeBytes = 0L,
          sha256 = "",
          packageName = "",
          versionName = "",
          versionCode = 0L,
          signingSha256 = "",
          compatibilityErrors = listOf(err.localizedMessage ?: "Failed to inspect selected APK."),
          errorMessage = err.localizedMessage ?: "Failed to inspect selected APK.",
        )
      }
  }

  fun inspectApkFile(
    context: Context,
    apkFile: File,
    displayName: String = apkFile.name,
  ): InspectedApkResult {
    require(apkFile.exists() && apkFile.length() >= 100_000L) {
      "Selected file is missing or too small to be a valid Android APK."
    }
    val magic = ByteArray(4)
    FileInputStream(apkFile).use { fis ->
      if (fis.read(magic) != 4 || magic[0] != 0x50.toByte() || magic[1] != 0x4B.toByte()) {
        error("Selected file is not a valid APK/ZIP archive.")
      }
    }

    val sha256 = UpdateManager.computeFileSha256Hex(apkFile)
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
      } ?: error("Android could not parse the selected APK manifest.")

    val pkgName = archiveInfo.packageName.orEmpty()
    val verName = archiveInfo.versionName.orEmpty()
    val verCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
    val archiveCerts = UpdateManager.extractSigningSha256List(archiveInfo)
    val archiveSigningSha = archiveCerts.firstOrNull().orEmpty()

    val installedPkg = context.packageName
    val installedVerCode = UpdateManager.getInstalledVersionCode(context)
    val installedCerts = UpdateManager.getInstalledSigningSha256List(context)

    val errors = mutableListOf<String>()
    if (pkgName != installedPkg) {
      errors.add("Package ID mismatch: APK has '$pkgName', expected '$installedPkg'.")
    }
    if (verCode <= installedVerCode) {
      errors.add(
        "versionCode ($verCode) must be strictly higher than installed versionCode ($installedVerCode)."
      )
    }
    if (installedCerts.isNotEmpty()) {
      if (archiveCerts.isEmpty()) {
        errors.add("Signing certificate could not be extracted from the selected APK.")
      } else if (installedCerts.intersect(archiveCerts.toSet()).isEmpty()) {
        errors.add(
          "Signing certificate mismatch! Existing installed ILMORA users cannot update to an APK signed by a different key."
        )
      }
    }

    return InspectedApkResult(
      ok = true,
      compatible = errors.isEmpty(),
      fileName = displayName,
      stagedPath = apkFile.absolutePath,
      sizeBytes = apkFile.length(),
      sha256 = sha256,
      packageName = pkgName,
      versionName = verName,
      versionCode = verCode,
      signingSha256 = archiveSigningSha,
      compatibilityErrors = errors,
      errorMessage = errors.joinToString(" "),
    )
  }

  fun toJsonString(context: Context, res: InspectedApkResult): String {
    val installedSigning = UpdateManager.getInstalledSigningSha256List(context).firstOrNull().orEmpty()
    return JSONObject()
      .apply {
        put("ok", res.ok)
        put("compatible", res.compatible)
        put("fileName", res.fileName)
        put("stagedPath", res.stagedPath)
        put("sizeBytes", res.sizeBytes)
        put("sha256", res.sha256)
        put("packageName", res.packageName)
        put("versionName", res.versionName)
        put("versionCode", res.versionCode)
        put("signingSha256", res.signingSha256)
        put("installedPackageName", context.packageName)
        put("installedVersionCode", UpdateManager.getInstalledVersionCode(context))
        put("installedSigningSha256", installedSigning)
        put("compatibilityErrors", JSONArray(res.compatibilityErrors))
        put("errorMessage", res.errorMessage)
      }
      .toString()
  }

  fun readPermittedRepoUploadFileJson(context: Context, uri: Uri): String {
    return runCatching {
        val fileName = queryDisplayName(context, uri).ifBlank { "uploaded_file.txt" }
        val bytes =
          context.contentResolver.openInputStream(uri)?.use { input ->
            val raw = input.readBytes()
            if (raw.size.toLong() > MAX_REPO_FILE_BYTES) {
              error("Selected file exceeds 1.5 MB repository file upload limit.")
            }
            raw
          } ?: error("Unable to read selected file.")

        val isLikelyText =
          bytes.none { it == 0.toByte() } &&
            (fileName.endsWith(".md", true) ||
              fileName.endsWith(".txt", true) ||
              fileName.endsWith(".json", true) ||
              fileName.endsWith(".xml", true) ||
              fileName.endsWith(".kt", true) ||
              fileName.endsWith(".kts", true) ||
              fileName.endsWith(".html", true) ||
              fileName.endsWith(".js", true) ||
              fileName.endsWith(".css", true) ||
              fileName.endsWith(".yml", true) ||
              fileName.endsWith(".yaml", true))

        JSONObject()
          .apply {
            put("ok", true)
            put("fileName", fileName)
            put("sizeBytes", bytes.size)
            put("isText", isLikelyText)
            put("contentBase64", Base64.encodeToString(bytes, Base64.NO_WRAP))
            if (isLikelyText) {
              put("contentText", String(bytes, StandardCharsets.UTF_8))
            } else {
              put("contentText", "")
            }
          }
          .toString()
      }
      .getOrElse { err ->
        JSONObject()
          .put("ok", false)
          .put("message", err.localizedMessage ?: "Failed to read selected file.")
          .toString()
      }
  }

  private fun queryDisplayName(context: Context, uri: Uri): String {
    if (uri.scheme == "file") return File(uri.path ?: "").name
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
          ?.use { cursor ->
            if (cursor.moveToFirst()) {
              val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
              if (idx >= 0) cursor.getString(idx) else ""
            } else ""
          } ?: ""
      }
      .getOrDefault("")
  }
}
