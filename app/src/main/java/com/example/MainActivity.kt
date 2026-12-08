package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.IlmoraLightGrey
import com.example.ui.theme.IlmoraOrange
import com.example.ui.theme.IlmoraRoyalBlue
import com.example.ui.theme.IlmoraSlateText
import com.example.ui.theme.IlmoraTheme
import com.example.ui.theme.IlmoraWhite
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.StandardCharsets

private const val ILMORA_APP_URL = "https://appassets.androidplatform.net/assets/index.html"
private const val ILMORA_ASSET_HOST = "appassets.androidplatform.net"

class MainActivity : ComponentActivity() {
  private var externalUpdateCheckNonce by mutableStateOf(0)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    configureAppCheck(this, intent)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(0xFF0F5132.toInt()),
      navigationBarStyle = SystemBarStyle.light(0xFFFFFFFF.toInt(), 0xFF0B1510.toInt()),
    )

    // Keep periodic WorkManager update checks aligned with config (6h when enabled).
    UpdateScheduler.schedulePeriodicCheck(applicationContext)
    val openUpdateFromNotification =
      intent?.getBooleanExtra(UpdateNotificationHelper.EXTRA_OPEN_UPDATE_CHECK, false) == true
    val connectivityObserver = ConnectivityObserver(applicationContext)

    setContent {
      IlmoraTheme {
        IlmoraRootScreen(
          connectivityObserver = connectivityObserver,
          savedInstanceState = savedInstanceState,
          initialOpenUpdateCheck = openUpdateFromNotification,
          externalUpdateCheckNonce = externalUpdateCheckNonce,
          onFinishApp = { finish() },
        )
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    if (intent.getBooleanExtra(UpdateNotificationHelper.EXTRA_OPEN_UPDATE_CHECK, false)) {
      externalUpdateCheckNonce++
    }
  }
}

private fun dispatchJsCallback(webView: WebView?, fnName: String, argJsonOrString: String) {
  val escaped = JSONObject.quote(argJsonOrString)
  webView?.post {
    webView.evaluateJavascript("window.$fnName && window.$fnName($escaped);", null)
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun IlmoraRootScreen(
  connectivityObserver: ConnectivityObserver,
  savedInstanceState: Bundle?,
  initialOpenUpdateCheck: Boolean = false,
  externalUpdateCheckNonce: Int = 0,
  onFinishApp: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val isOnline by
    connectivityObserver.isOnline.collectAsStateWithLifecycle(
      initialValue = connectivityObserver.isCurrentlyOnline()
    )
  val riderPing by RiderTrackingBus.latestPing.collectAsStateWithLifecycle()

  var pageLoaded by rememberSaveable { mutableStateOf(false) }
  var minSplashElapsed by rememberSaveable { mutableStateOf(false) }
  var mainFrameError by remember { mutableStateOf<String?>(null) }
  var offlineBannerDismissed by rememberSaveable { mutableStateOf(false) }
  var wasOnline by remember { mutableStateOf(isOnline) }

  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
  var pendingSaveContent by remember { mutableStateOf<String?>(null) }
  var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
  var pendingLocationPurpose by remember { mutableStateOf<String?>(null) } // "checkout" | "tracking"
  var pendingRiderUser by remember { mutableStateOf("") }
  var pendingRiderName by remember { mutableStateOf("") }

  var updateUiState by remember { mutableStateOf(UpdateUiState()) }
  var lastCheckedManifest by remember { mutableStateOf<RemoteVersionManifest?>(null) }
  var activeDownloadJob by remember { mutableStateOf<Job?>(null) }

  fun buildCombinedUpdateStateJson(
    manifestOverride: RemoteVersionManifest? = lastCheckedManifest,
    okOverride: Boolean = true,
    extraMessage: String? = null,
  ): String {
    val cfg = IlmoraConfigStore.loadConfig(context)
    val m = manifestOverride
    val releaseTag = updateUiState.releaseTag.ifBlank { m?.releaseTag.orEmpty() }
    val releaseHtmlUrl =
      if (releaseTag.isNotBlank() && cfg.githubOwner.isNotBlank() && cfg.githubRepo.isNotBlank()) {
        "https://github.com/${cfg.githubOwner}/${cfg.githubRepo}/releases/tag/$releaseTag"
      } else {
        "https://github.com/${cfg.githubOwner}/${cfg.githubRepo}/releases"
      }
    val resolvedVersionCode = if (m != null) m.versionCode else updateUiState.versionCode
    val resolvedVersionName = if (m != null) m.versionName else updateUiState.versionName
    val resolvedUpdateAvail = m?.updateAvailable ?: (resolvedVersionCode > BuildConfig.VERSION_CODE)
    return JSONObject()
      .put("ok", okOverride)
      .put("checking", updateUiState.checking)
      .put("downloading", updateUiState.downloading)
      .put("progressPercent", updateUiState.progressPercent)
      .put("checksumVerified", updateUiState.checksumVerified)
      .put("verifiedApkReady", !updateUiState.verifiedApkPath.isNullOrBlank())
      .put("needsUnknownSourcesPermission", updateUiState.needsUnknownSourcesPermission)
      .put("statusMessage", updateUiState.statusMessage ?: extraMessage ?: "")
      .put("errorMessage", updateUiState.errorMessage ?: (if (!okOverride) extraMessage ?: "" else ""))
      .put("message", extraMessage ?: updateUiState.errorMessage ?: updateUiState.statusMessage ?: "")
      .put("updateAvailable", resolvedUpdateAvail)
      .put("mandatory", m?.mandatory ?: updateUiState.mandatory)
      .put("importance", (m?.importance ?: updateUiState.importance).name.lowercase())
      .put("latestVersionName", resolvedVersionName)
      .put("latestVersionCode", resolvedVersionCode)
      .put("releaseTitle", m?.releaseTitle ?: updateUiState.releaseTitle)
      .put("releaseTag", releaseTag)
      .put("releaseUrl", releaseHtmlUrl)
      .put("releaseNotes", m?.releaseNotes ?: updateUiState.releaseNotes)
      .put("releaseDate", m?.releaseDate ?: updateUiState.releaseDate)
      .put("apkDownloadUrl", m?.apkDownloadUrl ?: updateUiState.apkUrl)
      .put("apkSha256", m?.apkSha256 ?: updateUiState.apkSha256)
      .put("signingSha256", m?.signingSha256 ?: updateUiState.signingSha256)
      .put("apkSizeBytes", m?.apkSizeBytes ?: updateUiState.apkSizeBytes)
      .put("minSupportedVersion", m?.minSupportedVersionCode ?: 1)
      .put("hasApkAsset", m?.hasApkAsset ?: updateUiState.apkUrl.isNotBlank())
      .put("rollback", m?.rollback ?: false)
      .put("validationError", m?.validationError ?: "")
      .put("source", m?.source ?: "github_releases")
      .put("currentVersionName", BuildConfig.VERSION_NAME)
      .put("currentVersionCode", BuildConfig.VERSION_CODE)
      .put("packageName", BuildConfig.APPLICATION_ID)
      .toString()
  }

  fun pushUpdateStateToWebView(
    manifestOverride: RemoteVersionManifest? = lastCheckedManifest,
    okOverride: Boolean = true,
    extraMessage: String? = null,
  ) {
    dispatchJsCallback(
      webViewRef,
      "__ilmoraOnUpdateCheckResult",
      buildCombinedUpdateStateJson(manifestOverride, okOverride, extraMessage),
    )
  }

  fun manifestToUpdateJson(manifest: RemoteVersionManifest): String =
    buildCombinedUpdateStateJson(manifestOverride = manifest, okOverride = true)

  fun applyManifestToUpdateUiState(
    manifest: RemoteVersionManifest,
    openDialog: Boolean,
  ) {
    updateUiState =
      updateUiState.copy(
        showDialog = if (openDialog) true else updateUiState.showDialog,
        mandatory = manifest.mandatory,
        importance = manifest.importance,
        versionName = manifest.versionName,
        versionCode = manifest.versionCode,
        releaseTitle = manifest.releaseTitle,
        releaseTag = manifest.releaseTag,
        releaseNotes = manifest.releaseNotes,
        releaseDate = manifest.releaseDate,
        apkUrl = manifest.apkDownloadUrl,
        apkSha256 = manifest.apkSha256,
        signingSha256 = manifest.signingSha256,
        apkSizeBytes = manifest.apkSizeBytes,
      )
  }

  fun openUpdateDialogFromManifest(manifest: RemoteVersionManifest) {
    applyManifestToUpdateUiState(manifest, openDialog = true)
  }

  LaunchedEffect(Unit) {
    delay(850L)
    minSplashElapsed = true
  }

  val installApkLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
      when (res.resultCode) {
        Activity.RESULT_CANCELED -> {
          updateUiState =
            updateUiState.copy(
              statusMessage = null,
              errorMessage = "Installation cancelled. Tap Install Update to try again.",
            )
          pushUpdateStateToWebView()
        }
        Activity.RESULT_OK -> {
          updateUiState =
            updateUiState.copy(
              errorMessage = null,
              statusMessage = "Update installer completed.",
            )
          pushUpdateStateToWebView()
        }
      }
    }

  val unknownSourcesSettingsLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
      if (UpdateManager.canInstallPackages(context)) {
        updateUiState =
          updateUiState.copy(
            needsUnknownSourcesPermission = false,
            errorMessage = null,
            statusMessage = "Install permission enabled. Tap Install Update to continue.",
          )
        pushUpdateStateToWebView()
      }
    }

  fun launchApkInstallFlow(apkFile: File) {
    if (!UpdateManager.canInstallPackages(context)) {
      runCatching {
          unknownSourcesSettingsLauncher.launch(UpdateManager.createUnknownSourcesSettingsIntent(context))
        }
        .onFailure {
          updateUiState =
            updateUiState.copy(
              errorMessage = "Unable to open install permission settings. Please try again.",
            )
          pushUpdateStateToWebView()
        }
      updateUiState =
        updateUiState.copy(
          checksumVerified = true,
          verifiedApkPath = apkFile.absolutePath,
          needsUnknownSourcesPermission = true,
          errorMessage = null,
          statusMessage =
            "Enable 'Allow from this source' in Android Settings, then return and tap Install Update.",
        )
      pushUpdateStateToWebView()
      return
    }

    runCatching {
        installApkLauncher.launch(UpdateManager.createApkInstallerIntent(context, apkFile))
      }
      .onSuccess {
        updateUiState =
          updateUiState.copy(
            checksumVerified = true,
            verifiedApkPath = apkFile.absolutePath,
            needsUnknownSourcesPermission = false,
            errorMessage = null,
            statusMessage = "Installer opened. Please confirm installation when prompted.",
          )
        pushUpdateStateToWebView()
      }
      .onFailure {
        updateUiState =
          updateUiState.copy(
            errorMessage = "Unable to start installation right now. Please try again.",
          )
        pushUpdateStateToWebView()
      }
  }

  fun startVerifiedApkDownloadOrInstall() {
    val verifiedFile = updateUiState.verifiedApkPath?.let { File(it) }?.takeIf { it.exists() }
    if (verifiedFile != null) {
      runCatching {
          UpdateManager.verifyDownloadedApkCompatibility(
            context = context,
            apkFile = verifiedFile,
            expectedMinVersionCode = updateUiState.versionCode.coerceAtLeast(BuildConfig.VERSION_CODE + 1),
            expectedApkSha256 = updateUiState.apkSha256,
            expectedSigningSha256 = updateUiState.signingSha256,
            requireSha256 = updateUiState.apkSha256.isNotBlank(),
          )
          launchApkInstallFlow(verifiedFile)
        }
        .onFailure {
          updateUiState =
            updateUiState.copy(
              verifiedApkPath = null,
              checksumVerified = false,
              errorMessage = "Unable to verify update package. Please try again.",
            )
          pushUpdateStateToWebView()
        }
      return
    }

    val url = updateUiState.apkUrl.ifBlank { lastCheckedManifest?.apkDownloadUrl.orEmpty() }
    if (url.isBlank()) {
      updateUiState =
        updateUiState.copy(
          errorMessage = "Unable to start update right now. Please check for updates again.",
        )
      pushUpdateStateToWebView()
      return
    }
    val expectedCode =
      updateUiState.versionCode
        .takeIf { it > 0 }
        ?: lastCheckedManifest?.versionCode
        ?: (BuildConfig.VERSION_CODE + 1)
    var expectedSha = updateUiState.apkSha256.ifBlank { lastCheckedManifest?.apkSha256.orEmpty() }
    var expectedSignSha =
      updateUiState.signingSha256.ifBlank { lastCheckedManifest?.signingSha256.orEmpty() }
    var expectedSize =
      updateUiState.apkSizeBytes.takeIf { it > 0L } ?: (lastCheckedManifest?.apkSizeBytes ?: 0L)
    var resolvedUrl = url
    var resolvedCode = expectedCode

    updateUiState =
      updateUiState.copy(
        downloading = true,
        progressPercent = 0,
        errorMessage = null,
        statusMessage = "Downloading app update…",
      )
    pushUpdateStateToWebView()

    activeDownloadJob?.cancel()
    activeDownloadJob =
      scope.launch {
        try {
          if (UpdateManager.normalizeSha256Hex(expectedSha).isEmpty()) {
            val refreshed = UpdateManager.checkForUpdates(context).getOrNull()
            if (refreshed != null) {
              lastCheckedManifest = refreshed
              applyManifestToUpdateUiState(refreshed, openDialog = false)
              if (refreshed.apkSha256.isNotBlank()) expectedSha = refreshed.apkSha256
              if (refreshed.signingSha256.isNotBlank()) expectedSignSha = refreshed.signingSha256
              if (refreshed.apkSizeBytes > 0L) expectedSize = refreshed.apkSizeBytes
              if (refreshed.apkDownloadUrl.isNotBlank()) resolvedUrl = refreshed.apkDownloadUrl
              if (refreshed.versionCode > 0) resolvedCode = refreshed.versionCode
            }
          }
          UpdateManager.downloadAndVerifyApk(
              context = context,
              apkUrl = resolvedUrl,
              expectedMinVersionCode = resolvedCode.coerceAtLeast(BuildConfig.VERSION_CODE + 1),
              expectedApkSha256 = expectedSha,
              expectedSigningSha256 = expectedSignSha,
              expectedSizeBytes = expectedSize,
              requireTrustedChecksum = true,
            ) { pct ->
              scope.launch(Dispatchers.Main) {
                updateUiState = updateUiState.copy(progressPercent = pct)
                pushUpdateStateToWebView()
              }
            }
            .onSuccess { apkFile ->
              withContext(Dispatchers.Main) {
                activeDownloadJob = null
                updateUiState =
                  updateUiState.copy(
                    downloading = false,
                    progressPercent = 100,
                    checksumVerified = true,
                    verifiedApkPath = apkFile.absolutePath,
                    errorMessage = null,
                    statusMessage = "Update verified and ready to install.",
                  )
                pushUpdateStateToWebView()
                launchApkInstallFlow(apkFile)
              }
            }
            .onFailure {
              withContext(Dispatchers.Main) {
                activeDownloadJob = null
                updateUiState =
                  updateUiState.copy(
                    downloading = false,
                    verifiedApkPath = null,
                    checksumVerified = false,
                    statusMessage = null,
                    errorMessage = "Unable to complete the update right now. Please try again.",
                  )
                pushUpdateStateToWebView()
              }
            }
        } catch (_: CancellationException) {
          withContext(Dispatchers.Main) {
            activeDownloadJob = null
            updateUiState =
              updateUiState.copy(
                downloading = false,
                statusMessage = "Download cancelled.",
              )
            pushUpdateStateToWebView()
          }
        }
      }
  }

  suspend fun runAutomaticUpdateCheck() {
    val cfg = IlmoraConfigStore.loadConfig(context)
    if (!cfg.autoUpdateEnabled || !IlmoraConfigStore.isUpdateSourceConfigured(cfg)) return
    if (!connectivityObserver.isCurrentlyOnline()) return
    if (!IlmoraConfigStore.shouldRunAutoUpdateCheck(context)) return
    if (updateUiState.checking || updateUiState.downloading) return
    updateUiState = updateUiState.copy(checking = true)
    try {
      UpdateManager.checkForUpdates(context, cfg)
        .onSuccess { manifest ->
          lastCheckedManifest = manifest
          if (manifest.updateAvailable && manifest.hasTrustedChecksum) {
            dispatchJsCallback(webViewRef, "__ilmoraOnUpdateCheckResult", manifestToUpdateJson(manifest))
            val suppressed = IlmoraConfigStore.isReminderSuppressed(context, manifest.versionCode)
            if (manifest.mandatory || !suppressed) {
              IlmoraConfigStore.markVersionNotified(context, manifest.versionCode)
              openUpdateDialogFromManifest(manifest)
            }
          }
        }
        // Fail silently on transient network/offline conditions during automatic background checks.
    } finally {
      updateUiState = updateUiState.copy(checking = false)
    }
  }

  suspend fun runManualOrNotificationUpdateCheck() {
    if (!connectivityObserver.isCurrentlyOnline()) return
    if (updateUiState.checking || updateUiState.downloading) return
    updateUiState = updateUiState.copy(checking = true)
    try {
      UpdateManager.checkForUpdates(context).onSuccess { manifest ->
        lastCheckedManifest = manifest
        if (manifest.updateAvailable) {
          IlmoraConfigStore.markVersionNotified(context, manifest.versionCode)
          openUpdateDialogFromManifest(manifest)
          dispatchJsCallback(webViewRef, "__ilmoraOnUpdateCheckResult", manifestToUpdateJson(manifest))
        }
      }
    } finally {
      updateUiState = updateUiState.copy(checking = false)
    }
  }

  // Run rate-limited automatic update check when app UI finishes loading
  LaunchedEffect(pageLoaded) {
    if (pageLoaded) {
      delay(1200L)
      runAutomaticUpdateCheck()
    }
  }

  // Clear offline banner & check for updates when connectivity recovers
  LaunchedEffect(isOnline) {
    if (isOnline) {
      offlineBannerDismissed = false
      if (!wasOnline && pageLoaded) {
        runAutomaticUpdateCheck()
      }
    }
    wasOnline = isOnline
  }

  // Triggered when user taps an update notification on cold launch
  LaunchedEffect(initialOpenUpdateCheck) {
    if (initialOpenUpdateCheck) {
      delay(600L)
      runManualOrNotificationUpdateCheck()
    }
  }

  // Triggered when user taps an ILMORA update notification while app is already open
  LaunchedEffect(externalUpdateCheckNonce) {
    if (externalUpdateCheckNonce > 0) {
      runManualOrNotificationUpdateCheck()
    }
  }

  LaunchedEffect(pageLoaded, lastCheckedManifest) {
    val manifest = lastCheckedManifest ?: return@LaunchedEffect
    if (pageLoaded && manifest.updateAvailable) {
      dispatchJsCallback(webViewRef, "__ilmoraOnUpdateCheckResult", manifestToUpdateJson(manifest))
    }
  }

  // Refresh permission guidance smoothly when returning from Android Settings & run rate-limited resume check
  LifecycleResumeEffect(Unit) {
    if (
      updateUiState.showDialog &&
        updateUiState.needsUnknownSourcesPermission &&
        UpdateManager.canInstallPackages(context)
    ) {
      updateUiState =
        updateUiState.copy(
          needsUnknownSourcesPermission = false,
          errorMessage = null,
          statusMessage = "Install permission enabled. Tap Install Update to continue.",
        )
    }
    val resumeJob =
      scope.launch {
        if (pageLoaded) {
          runAutomaticUpdateCheck()
        }
      }
    onPauseOrDispose { resumeJob.cancel() }
  }

  // Forward active rider foreground location pings into WebView immediately
  LaunchedEffect(riderPing, pageLoaded) {
    val ping = riderPing ?: return@LaunchedEffect
    if (!pageLoaded) return@LaunchedEffect
    val json =
      JSONObject()
        .apply {
          put("riderUsername", ping.riderUsername)
          put("riderName", ping.riderName)
          put("lat", ping.lat)
          put("lng", ping.lng)
          put("accuracyMeters", ping.accuracyMeters.toDouble())
          put("updatedAtIso", ping.updatedAtIso)
          put("onDuty", ping.onDuty)
        }
        .toString()
    dispatchJsCallback(webViewRef, "__ilmoraOnRiderLocationUpdate", json)
  }

  val showSplash = !minSplashElapsed || !pageLoaded

  // Zero-permission Storage Access Framework launcher for Backup (.json) and Reports (.csv)
  val createDocumentLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
      val content = pendingSaveContent
      pendingSaveContent = null
      if (uri != null && content != null) {
        val saved =
          runCatching {
              context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(content.toByteArray(StandardCharsets.UTF_8))
              }
            }
            .isSuccess
        val msg = if (saved) "File saved successfully" else "Unable to save file"
        dispatchJsCallback(webViewRef, "__ilmoraShowToast", msg)
      }
    }

  // Zero-permission Storage Access Framework file picker for web <input type="file">
  val openDocumentLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      val cb = pendingFileCallback
      pendingFileCallback = null
      if (cb != null) {
        cb.onReceiveValue(if (uri != null) arrayOf(uri) else null)
      }
    }

  // Zero-permission SAF picker for Admin APK Release Upload & Compatibility Inspection
  val pickApkLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri == null) {
        dispatchJsCallback(
          webViewRef,
          "__ilmoraOnApkSelected",
          JSONObject().put("ok", false).put("cancelled", true).toString(),
        )
        return@rememberLauncherForActivityResult
      }
      scope.launch {
        val json =
          withContext(Dispatchers.IO) {
            val inspected = ApkInspector.stageAndInspectApkUri(context, uri)
            ApkInspector.toJsonString(context, inspected)
          }
        dispatchJsCallback(webViewRef, "__ilmoraOnApkSelected", json)
      }
    }

  // Zero-permission SAF picker for Admin Controlled Repository File Upload
  val pickRepoFileLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri == null) {
        dispatchJsCallback(
          webViewRef,
          "__ilmoraOnRepoFilePicked",
          JSONObject().put("ok", false).put("cancelled", true).toString(),
        )
        return@rememberLauncherForActivityResult
      }
      scope.launch {
        val json =
          withContext(Dispatchers.IO) {
            ApkInspector.readPermittedRepoUploadFileJson(context, uri)
          }
        dispatchJsCallback(webViewRef, "__ilmoraOnRepoFilePicked", json)
      }
    }

  // Zero-permission Photo Picker for private landmark photos (Gallery)
  val pickVisualMediaLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri == null) {
        dispatchJsCallback(
          webViewRef,
          "__ilmoraOnPhotoResult",
          JSONObject().put("ok", false).put("cancelled", true).toString(),
        )
        return@rememberLauncherForActivityResult
      }
      scope.launch {
        val resultJson =
          withContext(Dispatchers.IO) { MediaCaptureHelper.processImageUriToDataUrlJson(context, uri) }
        dispatchJsCallback(webViewRef, "__ilmoraOnPhotoResult", resultJson)
      }
    }

  // Zero-permission Camera capture via FileProvider for private landmark photos
  val takePictureLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
      val uri = pendingCameraUri
      pendingCameraUri = null
      if (!captured || uri == null) {
        dispatchJsCallback(
          webViewRef,
          "__ilmoraOnPhotoResult",
          JSONObject().put("ok", false).put("cancelled", true).toString(),
        )
        return@rememberLauncherForActivityResult
      }
      scope.launch {
        val resultJson =
          withContext(Dispatchers.IO) { MediaCaptureHelper.processImageUriToDataUrlJson(context, uri) }
        dispatchJsCallback(webViewRef, "__ilmoraOnPhotoResult", resultJson)
      }
    }

  // Runtime permission launcher for Location (+ Notification permission for Rider duty foreground service)
  val locationPermissionsLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
      val purpose = pendingLocationPurpose
      pendingLocationPurpose = null
      if (!LocationHelper.hasLocationPermission(context)) {
        dispatchJsCallback(
          webViewRef,
          "__ilmoraOnLocationResult",
          LocationFixResult.PermissionDenied.toJson(),
        )
        return@rememberLauncherForActivityResult
      }
      if (!LocationHelper.isLocationEnabled(context)) {
        dispatchJsCallback(
          webViewRef,
          "__ilmoraOnLocationResult",
          LocationFixResult.LocationDisabled.toJson(),
        )
        return@rememberLauncherForActivityResult
      }
      if (purpose == "tracking" && pendingRiderUser.isNotBlank()) {
        RiderTrackingService.start(context, pendingRiderUser, pendingRiderName)
        dispatchJsCallback(
          webViewRef,
          "__ilmoraOnRiderLocationUpdate",
          JSONObject()
            .put("riderUsername", pendingRiderUser)
            .put("onDuty", true)
            .put("status", "TRACKING_STARTED")
            .toString(),
        )
      } else {
        LocationHelper.requestFreshLocation(context) { res ->
          val json =
            when (res) {
              is LocationFixResult.Success -> res.toJson()
              LocationFixResult.LocationDisabled -> LocationFixResult.LocationDisabled.toJson()
              LocationFixResult.PermissionDenied -> LocationFixResult.PermissionDenied.toJson()
              is LocationFixResult.Error -> res.toJson()
            }
          dispatchJsCallback(webViewRef, "__ilmoraOnLocationResult", json)
        }
      }
    }

  fun requestLocationFlow(purpose: String, riderUsername: String = "", riderName: String = "") {
    if (!LocationHelper.isLocationEnabled(context)) {
      dispatchJsCallback(
        webViewRef,
        "__ilmoraOnLocationResult",
        LocationFixResult.LocationDisabled.toJson(),
      )
      return
    }
    val hasLoc = LocationHelper.hasLocationPermission(context)
    if (!hasLoc) {
      pendingLocationPurpose = purpose
      pendingRiderUser = riderUsername
      pendingRiderName = riderName
      val perms =
        mutableListOf(
          Manifest.permission.ACCESS_FINE_LOCATION,
          Manifest.permission.ACCESS_COARSE_LOCATION,
        )
      if (purpose == "tracking" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        perms.add(Manifest.permission.POST_NOTIFICATIONS)
      }
      locationPermissionsLauncher.launch(perms.toTypedArray())
      return
    }
    if (purpose == "tracking" && riderUsername.isNotBlank()) {
      RiderTrackingService.start(context, riderUsername, riderName)
      dispatchJsCallback(
        webViewRef,
        "__ilmoraOnRiderLocationUpdate",
        JSONObject()
          .put("riderUsername", riderUsername)
          .put("onDuty", true)
          .put("status", "TRACKING_STARTED")
          .toString(),
      )
      return
    }
    LocationHelper.requestFreshLocation(context) { res ->
      val json =
        when (res) {
          is LocationFixResult.Success -> res.toJson()
          LocationFixResult.LocationDisabled -> LocationFixResult.LocationDisabled.toJson()
          LocationFixResult.PermissionDenied -> LocationFixResult.PermissionDenied.toJson()
          is LocationFixResult.Error -> res.toJson()
        }
      dispatchJsCallback(webViewRef, "__ilmoraOnLocationResult", json)
    }
  }

  BackHandler {
    val wv = webViewRef
    if (wv != null) {
      wv.evaluateJavascript(
        "(function(){ return window.__ilmoraHandleBack ? window.__ilmoraHandleBack() : 'exit'; })()"
      ) { result ->
        val clean = result?.replace("\"", "") ?: "exit"
        if (clean != "handled") {
          if (wv.canGoBack()) {
            wv.goBack()
          } else {
            onFinishApp()
          }
        }
      }
    } else {
      onFinishApp()
    }
  }

  Scaffold(
    containerColor = IlmoraLightGrey,
    contentWindowInsets = WindowInsets.safeDrawing,
  ) { innerPadding ->
    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
      Column(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
          visible = !isOnline && !offlineBannerDismissed && mainFrameError == null,
          enter = expandVertically(),
          exit = shrinkVertically(),
        ) {
          Surface(
            color = Color(0xFF0F172A),
            contentColor = IlmoraWhite,
            modifier = Modifier.fillMaxWidth().testTag("offline_banner"),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
              ) {
                Icon(
                  imageVector = Icons.Filled.CloudOff,
                  contentDescription = stringResource(R.string.cd_offline_icon),
                  tint = IlmoraOrange,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text = stringResource(R.string.offline_banner_text),
                  fontSize = 11.sp,
                  fontWeight = FontWeight.SemiBold,
                  lineHeight = 14.sp,
                )
              }
              TextButton(
                onClick = {
                  if (connectivityObserver.isCurrentlyOnline()) {
                    mainFrameError = null
                    webViewRef?.reload()
                  } else {
                    offlineBannerDismissed = true
                  }
                },
                modifier = Modifier.testTag("offline_retry_button"),
              ) {
                Text(
                  text =
                    if (connectivityObserver.isCurrentlyOnline()) {
                      stringResource(R.string.action_reload)
                    } else {
                      stringResource(R.string.action_dismiss)
                    },
                  color = IlmoraOrange,
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Bold,
                )
              }
            }
          }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
          AndroidView(
            modifier = Modifier.fillMaxSize().testTag("ilmora_webview"),
            factory = { ctx ->
              WebView(ctx).apply {
                webViewRef = this
                setBackgroundColor(0xFFF8FAF8.toInt())

                settings.apply {
                  javaScriptEnabled = true
                  domStorageEnabled = true
                  allowContentAccess = true
                  allowFileAccess = false
                  useWideViewPort = true
                  loadWithOverviewMode = true
                  setSupportZoom(false)
                  builtInZoomControls = false
                  displayZoomControls = false
                  cacheMode = WebSettings.LOAD_DEFAULT
                  mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                  mediaPlaybackRequiresUserGesture = false
                }

                isHorizontalScrollBarEnabled = false
                overScrollMode = WebView.OVER_SCROLL_IF_CONTENT_SCROLLS

                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)

                addJavascriptInterface(
                  IlmoraAndroidBridge(
                    context = ctx,
                    onSaveFile = { fileName, _, content ->
                      post {
                        pendingSaveContent = content
                        runCatching { createDocumentLauncher.launch(fileName) }
                          .onFailure { pendingSaveContent = null }
                      }
                    },
                    onPrint = {
                      post {
                        val printManager =
                          ctx.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                        if (printManager != null) {
                          val adapter = createPrintDocumentAdapter("ILMORA_Report")
                          printManager.print(
                            "ILMORA_Makli_Report",
                            adapter,
                            PrintAttributes.Builder().build(),
                          )
                        }
                      }
                    },
                    onRequestCurrentLocation = {
                      post { requestLocationFlow(purpose = "checkout") }
                    },
                    onOpenLocationSettings = {
                      post { LocationHelper.openLocationSettings(ctx) }
                    },
                    onPickLandmarkPhoto = { source ->
                      post {
                        if (source == "camera") {
                          runCatching {
                              val (uri, _) = MediaCaptureHelper.createTempCameraUri(ctx)
                              pendingCameraUri = uri
                              takePictureLauncher.launch(uri)
                            }
                            .onFailure { err ->
                              dispatchJsCallback(
                                webViewRef,
                                "__ilmoraOnPhotoResult",
                                JSONObject()
                                  .put("ok", false)
                                  .put("message", err.localizedMessage ?: "Camera unavailable.")
                                  .toString(),
                              )
                            }
                        } else {
                          runCatching {
                              pickVisualMediaLauncher.launch(
                                PickVisualMediaRequest(
                                  ActivityResultContracts.PickVisualMedia.ImageOnly
                                )
                              )
                            }
                            .onFailure { err ->
                              dispatchJsCallback(
                                webViewRef,
                                "__ilmoraOnPhotoResult",
                                JSONObject()
                                  .put("ok", false)
                                  .put("message", err.localizedMessage ?: "Photo picker unavailable.")
                                  .toString(),
                              )
                            }
                        }
                      }
                    },
                    onStartRiderTracking = { riderUsername, riderName ->
                      post {
                        requestLocationFlow(
                          purpose = "tracking",
                          riderUsername = riderUsername,
                          riderName = riderName,
                        )
                      }
                    },
                    onStopRiderTracking = { riderUsername ->
                      post {
                        RiderTrackingService.stop(ctx, riderUsername)
                        dispatchJsCallback(
                          webViewRef,
                          "__ilmoraOnRiderLocationUpdate",
                          JSONObject()
                            .put("riderUsername", riderUsername)
                            .put("onDuty", false)
                            .put("status", "TRACKING_STOPPED")
                            .toString(),
                        )
                      }
                    },
                    onOpenExternalNavigation = { destLat, destLng, waypointsCsv ->
                      post {
                        val mapsUrl =
                          buildString {
                            append("https://www.google.com/maps/dir/?api=1")
                            append("&destination=").append(destLat).append(",").append(destLng)
                            if (waypointsCsv.isNotBlank()) {
                              append("&waypoints=").append(Uri.encode(waypointsCsv))
                            }
                            append("&travelmode=driving")
                          }
                        val navIntent =
                          Intent(Intent.ACTION_VIEW, Uri.parse(mapsUrl)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                          }
                        runCatching { ctx.startActivity(navIntent) }
                          .onFailure {
                            val geoIntent =
                              Intent(
                                  Intent.ACTION_VIEW,
                                  Uri.parse("geo:$destLat,$destLng?q=$destLat,$destLng"),
                                )
                                .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                            runCatching { ctx.startActivity(geoIntent) }
                          }
                      }
                    },
                    onCheckForAppUpdate = {
                      post {
                        if (updateUiState.checking || updateUiState.downloading) return@post
                        updateUiState = updateUiState.copy(checking = true, errorMessage = null, statusMessage = "Checking GitHub Releases…")
                        pushUpdateStateToWebView()
                        scope.launch {
                          try {
                            UpdateManager.checkForUpdates(ctx)
                              .onSuccess { manifest ->
                                lastCheckedManifest = manifest
                                applyManifestToUpdateUiState(manifest, openDialog = false)
                                updateUiState =
                                  updateUiState.copy(
                                    checking = false,
                                    errorMessage = null,
                                    statusMessage =
                                      if (manifest.updateAvailable) {
                                        "Update Available: v${manifest.versionName} (Build ${manifest.versionCode})"
                                      } else {
                                        "Already Up to Date (v${BuildConfig.VERSION_NAME}, Build ${BuildConfig.VERSION_CODE})"
                                      },
                                  )
                                pushUpdateStateToWebView(manifest, okOverride = true)
                              }
                              .onFailure { err ->
                                val msg = err.localizedMessage ?: "Update check failed."
                                updateUiState =
                                  updateUiState.copy(
                                    checking = false,
                                    statusMessage = null,
                                    errorMessage = msg,
                                  )
                                pushUpdateStateToWebView(okOverride = false, extraMessage = msg)
                              }
                          } finally {
                            updateUiState = updateUiState.copy(checking = false)
                          }
                        }
                      }
                    },
                    onOpenUpdateInstallerDialog = {
                      post {
                        val cached = lastCheckedManifest
                        if (cached != null && cached.updateAvailable) {
                          applyManifestToUpdateUiState(cached, openDialog = true)
                          startVerifiedApkDownloadOrInstall()
                        } else if (!updateUiState.checking && !updateUiState.downloading) {
                          updateUiState = updateUiState.copy(checking = true, errorMessage = null)
                          pushUpdateStateToWebView()
                          scope.launch {
                            try {
                              UpdateManager.checkForUpdates(ctx)
                                .onSuccess { m ->
                                  lastCheckedManifest = m
                                  applyManifestToUpdateUiState(m, openDialog = m.updateAvailable)
                                  if (m.updateAvailable) {
                                    startVerifiedApkDownloadOrInstall()
                                  } else {
                                    updateUiState =
                                      updateUiState.copy(
                                        checking = false,
                                        statusMessage = "Already Up to Date (v${BuildConfig.VERSION_NAME}, Build ${BuildConfig.VERSION_CODE})",
                                      )
                                    pushUpdateStateToWebView(m, okOverride = true)
                                  }
                                }
                                .onFailure { err ->
                                  val msg = err.localizedMessage ?: "Update check failed."
                                  updateUiState =
                                    updateUiState.copy(checking = false, errorMessage = msg)
                                  pushUpdateStateToWebView(okOverride = false, extraMessage = msg)
                                }
                            } finally {
                              updateUiState = updateUiState.copy(checking = false)
                            }
                          }
                        }
                      }
                    },
                    onStartAppUpdateDownload = {
                      post { startVerifiedApkDownloadOrInstall() }
                    },
                    onCancelAppUpdateDownload = {
                      post {
                        activeDownloadJob?.cancel()
                        activeDownloadJob = null
                        updateUiState =
                          updateUiState.copy(
                            downloading = false,
                            statusMessage = "Download cancelled.",
                          )
                        pushUpdateStateToWebView()
                      }
                    },
                    onGetAppUpdateState = { buildCombinedUpdateStateJson() },
                    onRemindUpdateLater = { versionCode ->
                      IlmoraConfigStore.markOptionalVersionDismissed(ctx, versionCode)
                      post { updateUiState = updateUiState.copy(showDialog = false) }
                    },
                    onAskSmartShopAssistant = { requestJson ->
                      scope.launch {
                        val res = SmartShopAssistantEngine.queryCatalogAssistant(ctx, requestJson)
                        dispatchJsCallback(webViewRef, "__ilmoraOnAssistantResult", res)
                      }
                    },
                    onSyncCustomerShoppingLists = { requestJson ->
                      scope.launch {
                        val res = CustomerListSyncClient.syncShoppingLists(ctx, requestJson)
                        dispatchJsCallback(webViewRef, "__ilmoraOnShoppingListsSynced", res)
                      }
                    },
                    onCheckLocalAdminStatus = {
                      scope.launch {
                        val res =
                          kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                            LocalAdminAuthManager.checkStatus(ctx)
                          }
                        dispatchJsCallback(webViewRef, "__ilmoraOnAdminAuthStatus", res)
                      }
                    },
                    onConfirmInitialAdminSetup = { confirmedSaved ->
                      scope.launch {
                        val res =
                          kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                            LocalAdminAuthManager.confirmInitialSetup(ctx, confirmedSaved)
                          }
                        dispatchJsCallback(webViewRef, "__ilmoraOnAdminAuthResult", res)
                      }
                    },
                    onAuthenticateLocalAdmin = { username, password ->
                      scope.launch {
                        val res =
                          kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                            LocalAdminAuthManager.authenticate(ctx, username, password)
                          }
                        dispatchJsCallback(webViewRef, "__ilmoraOnAdminAuthResult", res)
                      }
                    },
                    onChangeLocalAdminPassword = { sessionToken, currentPassword, newPassword, confirmPassword ->
                      scope.launch {
                        val res =
                          kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                            LocalAdminAuthManager.changePassword(
                              context = ctx,
                              sessionToken = sessionToken,
                              currentPassword = currentPassword,
                              newPassword = newPassword,
                              confirmPassword = confirmPassword,
                            )
                          }
                        dispatchJsCallback(webViewRef, "__ilmoraOnAdminPasswordChanged", res)
                      }
                    },
                    onLogoutLocalAdminSession = { sessionToken ->
                      LocalAdminAuthManager.logout(sessionToken)
                    },
                    onGenerateStrongPassword = {
                      LocalAdminAuthManager.generateStrongPassword()
                    },
                    onCopySensitiveText = { label, text ->
                      runCatching {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = ClipData.newPlainText(label.ifBlank { "ILMORA Credential" }, text)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                          clip.description.extras =
                            PersistableBundle().apply {
                              putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                            }
                        }
                        cm.setPrimaryClip(clip)
                        true
                      }.getOrDefault(false)
                    },
                    onFetchGitHubControlCenter = { owner, repo ->
                      scope.launch {
                        val json = GitHubControlClient.fetchControlCenterSnapshot(owner, repo)
                        dispatchJsCallback(webViewRef, "__ilmoraOnGitHubSnapshot", json)
                      }
                    },
                    onFetchGitHubCommitDetail = { owner, repo, sha ->
                      scope.launch {
                        val json = GitHubControlClient.fetchCommitDetail(owner, repo, sha)
                        dispatchJsCallback(webViewRef, "__ilmoraOnGitHubCommitDetail", json)
                      }
                    },
                    onFetchGitHubContents = { owner, repo, path, branch ->
                      scope.launch {
                        val json = GitHubControlClient.fetchRepoContents(owner, repo, path, branch)
                        dispatchJsCallback(webViewRef, "__ilmoraOnGitHubContents", json)
                      }
                    },
                    onCheckBackendStatus = { backendUrl, adminSecret ->
                      scope.launch {
                        val resolvedUrl =
                          backendUrl.ifBlank { IlmoraConfigStore.loadConfig(ctx).backendBaseUrl }
                        val json = GitHubControlClient.fetchBackendStatus(resolvedUrl, adminSecret)
                        dispatchJsCallback(webViewRef, "__ilmoraOnBackendStatus", json)
                      }
                    },
                    onSelectApkFromDevice = {
                      post {
                        runCatching {
                            pickApkLauncher.launch(
                              arrayOf("application/vnd.android.package-archive", "*/*")
                            )
                          }
                          .onFailure { err ->
                            dispatchJsCallback(
                              webViewRef,
                              "__ilmoraOnApkSelected",
                              JSONObject()
                                .put("ok", false)
                                .put("message", err.localizedMessage ?: "APK picker unavailable.")
                                .toString(),
                            )
                          }
                      }
                    },
                    onPickRepoUploadFile = {
                      post {
                        runCatching { pickRepoFileLauncher.launch(arrayOf("*/*")) }
                          .onFailure { err ->
                            dispatchJsCallback(
                              webViewRef,
                              "__ilmoraOnRepoFilePicked",
                              JSONObject()
                                .put("ok", false)
                                .put("message", err.localizedMessage ?: "File picker unavailable.")
                                .toString(),
                            )
                          }
                      }
                    },
                    onCommitRepoFileViaBackend = {
                      backendUrl,
                      adminSecret,
                      path,
                      branch,
                      message,
                      contentText,
                      contentBase64,
                      sha,
                      adminId, ->
                      scope.launch {
                        val resolvedUrl =
                          backendUrl.ifBlank { IlmoraConfigStore.loadConfig(ctx).backendBaseUrl }
                        val json =
                          GitHubControlClient.commitFileViaBackend(
                            backendBaseUrl = resolvedUrl,
                            adminSecret = adminSecret,
                            path = path,
                            branch = branch,
                            commitMessage = message,
                            contentText = contentText,
                            contentBase64 = contentBase64,
                            sha = sha,
                            adminId = adminId,
                          )
                        dispatchJsCallback(webViewRef, "__ilmoraOnRepoCommitResult", json)
                      }
                    },
                    onPublishReleaseViaBackend = {
                      backendUrl,
                      adminSecret,
                      stagedPath,
                      versionName,
                      versionCode,
                      releaseTag,
                      releaseTitle,
                      releaseNotes,
                      importance,
                      mandatory,
                      minVersion,
                      adminId, ->
                      scope.launch {
                        val resolvedUrl =
                          backendUrl.ifBlank { IlmoraConfigStore.loadConfig(ctx).backendBaseUrl }
                        val json =
                          GitHubControlClient.uploadAndPublishReleaseViaBackend(
                            context = ctx,
                            backendBaseUrl = resolvedUrl,
                            adminSecret = adminSecret,
                            stagedApkPath = stagedPath,
                            versionName = versionName,
                            versionCode = versionCode,
                            releaseTag = releaseTag,
                            releaseTitle = releaseTitle,
                            releaseNotes = releaseNotes,
                            importance = importance,
                            mandatory = mandatory,
                            minSupportedVersion = minVersion,
                            adminId = adminId,
                          ) { pct ->
                            dispatchJsCallback(
                              webViewRef,
                              "__ilmoraOnReleasePublishProgress",
                              JSONObject().put("percent", pct).toString(),
                            )
                          }
                        dispatchJsCallback(webViewRef, "__ilmoraOnReleasePublishResult", json)
                      }
                    },
                  ),
                  "IlmoraAndroidBridge",
                )

                webChromeClient =
                  object : WebChromeClient() {
                    override fun onShowFileChooser(
                      webView: WebView?,
                      filePathCallback: ValueCallback<Array<Uri>>?,
                      fileChooserParams: FileChooserParams?,
                    ): Boolean {
                      pendingFileCallback?.onReceiveValue(null)
                      pendingFileCallback = filePathCallback

                      val acceptTypes =
                        fileChooserParams?.acceptTypes?.filter { it.isNotBlank() }
                          ?: emptyList()
                      val mimeTypes =
                        when {
                          acceptTypes.any { it.contains("image") } -> arrayOf("image/*")
                          acceptTypes.any { it.contains("json") } ->
                            arrayOf("application/json", "text/plain", "*/*")
                          else -> arrayOf("*/*")
                        }
                      return try {
                        openDocumentLauncher.launch(mimeTypes)
                        true
                      } catch (_: Exception) {
                        pendingFileCallback = null
                        false
                      }
                    }
                  }

                webViewClient =
                  object : WebViewClient() {
                    override fun shouldInterceptRequest(
                      view: WebView?,
                      request: WebResourceRequest?,
                    ): WebResourceResponse? {
                      val uri = request?.url ?: return null
                      if (uri.host == ILMORA_ASSET_HOST && uri.path == "/assets/index.html") {
                        return try {
                          val bytes = ctx.assets.open("index.html").use { it.readBytes() }
                          WebResourceResponse(
                            "text/html",
                            "UTF-8",
                            ByteArrayInputStream(bytes),
                          )
                        } catch (_: Exception) {
                          null
                        }
                      }
                      return super.shouldInterceptRequest(view, request)
                    }

                    override fun shouldOverrideUrlLoading(
                      view: WebView?,
                      request: WebResourceRequest?,
                    ): Boolean {
                      val uri = request?.url ?: return false
                      val scheme = uri.scheme?.lowercase() ?: ""
                      if (uri.host == ILMORA_ASSET_HOST) {
                        return false
                      }
                      if (scheme == "tel") {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, uri)) }
                        return true
                      }
                      if (scheme == "mailto") {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, uri)) }
                        return true
                      }
                      if (scheme == "http" || scheme == "https" || scheme == "geo") {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                        return true
                      }
                      return true
                    }

                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                      super.onPageStarted(view, url, favicon)
                      mainFrameError = null
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                      super.onPageFinished(view, url)
                      pageLoaded = true
                    }

                    override fun onReceivedError(
                      view: WebView?,
                      request: WebResourceRequest?,
                      error: WebResourceError?,
                    ) {
                      super.onReceivedError(view, request, error)
                      if (request?.isForMainFrame == true) {
                        mainFrameError = error?.description?.toString() ?: "Unable to load app."
                        pageLoaded = true
                      }
                    }
                  }

                if (savedInstanceState != null) {
                  restoreState(savedInstanceState)
                  if (url.isNullOrBlank()) {
                    loadUrl(ILMORA_APP_URL)
                  }
                } else {
                  loadUrl(ILMORA_APP_URL)
                }
              }
            },
          )

          DisposableEffect(Unit) {
            onDispose {
              val wv = webViewRef
              webViewRef = null
              wv?.apply {
                stopLoading()
                removeJavascriptInterface("IlmoraAndroidBridge")
                clearHistory()
                removeAllViews()
                destroy()
              }
            }
          }

          if (mainFrameError != null) {
            Box(
              modifier = Modifier.fillMaxSize().background(IlmoraLightGrey).padding(24.dp),
              contentAlignment = Alignment.Center,
            ) {
              Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = IlmoraWhite),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
              ) {
                Column(
                  modifier = Modifier.padding(24.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                  Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = stringResource(R.string.cd_error_icon),
                    tint = IlmoraOrange,
                    modifier = Modifier.size(48.dp),
                  )
                  Spacer(modifier = Modifier.height(12.dp))
                  Text(
                    text = stringResource(R.string.error_title),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    color = IlmoraSlateText,
                  )
                  Spacer(modifier = Modifier.height(8.dp))
                  Text(
                    text = mainFrameError ?: stringResource(R.string.error_default_desc),
                    fontSize = 13.sp,
                    color = Color(0xFF475569),
                    textAlign = TextAlign.Center,
                  )
                  Spacer(modifier = Modifier.height(20.dp))
                  Button(
                    onClick = {
                      mainFrameError = null
                      webViewRef?.loadUrl(ILMORA_APP_URL)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = IlmoraRoyalBlue),
                    modifier = Modifier.testTag("reload_error_button"),
                  ) {
                    Icon(
                      imageVector = Icons.Filled.Refresh,
                      contentDescription = null,
                      modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.action_reload))
                  }
                }
              }
            }
          }
        }
      }

      // GitHub Releases / Manifest Update Notification Dialog (supports Optional, Important, Mandatory)
      if (updateUiState.showDialog) {
        val badgeLabel =
          when (updateUiState.importance) {
            UpdateImportance.MANDATORY -> "MANDATORY UPDATE"
            UpdateImportance.IMPORTANT -> "IMPORTANT UPDATE"
            UpdateImportance.OPTIONAL -> "OPTIONAL UPDATE"
          }
        val badgeColor =
          when (updateUiState.importance) {
            UpdateImportance.MANDATORY -> Color(0xFFB91C1C)
            UpdateImportance.IMPORTANT -> IlmoraOrange
            UpdateImportance.OPTIONAL -> IlmoraRoyalBlue
          }

        AlertDialog(
          onDismissRequest = {
            if (!updateUiState.mandatory && !updateUiState.downloading) {
              IlmoraConfigStore.markOptionalVersionDismissed(context, updateUiState.versionCode)
              updateUiState = updateUiState.copy(showDialog = false)
            }
          },
          properties =
            DialogProperties(
              dismissOnBackPress = !updateUiState.mandatory && !updateUiState.downloading,
              dismissOnClickOutside = !updateUiState.mandatory && !updateUiState.downloading,
            ),
          title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Surface(
                color = badgeColor.copy(alpha = 0.14f),
                shape = RoundedCornerShape(99.dp),
              ) {
                Text(
                  text = badgeLabel,
                  color = badgeColor,
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Black,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
              }
              Text(
                text =
                  when {
                    updateUiState.releaseTitle.isNotBlank() -> updateUiState.releaseTitle
                    updateUiState.versionName.isNotBlank() ->
                      "ILMORA v${updateUiState.versionName} Available"
                    else -> stringResource(R.string.update_dialog_title)
                  },
                fontWeight = FontWeight.Black,
                fontSize = 17.sp,
                color = IlmoraRoyalBlue,
                modifier = Modifier.testTag("update_dialog_title"),
              )
              if (updateUiState.versionName.isNotBlank()) {
                val sizeLabel =
                  if (updateUiState.apkSizeBytes > 0L) {
                    val mb = updateUiState.apkSizeBytes / (1024.0 * 1024.0)
                    String.format(java.util.Locale.US, " • %.1f MB", mb)
                  } else ""
                Text(
                  text = "Version ${updateUiState.versionName}$sizeLabel",
                  fontSize = 11.sp,
                  color = IlmoraSlateText,
                )
              }
            }
          },
          text = {
            Column(
              modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              if (updateUiState.mandatory) {
                Surface(
                  color = Color(0xFFFEF2F2),
                  shape = RoundedCornerShape(10.dp),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text = stringResource(R.string.update_mandatory_notice),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF991B1B),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                  )
                }
              }
              if (updateUiState.checksumVerified) {
                Surface(
                  color = Color(0xFFECFDF5),
                  shape = RoundedCornerShape(10.dp),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text = stringResource(R.string.update_checksum_verified),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF065F46),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                  )
                }
              }
              val cleanNotes =
                remember(updateUiState.releaseNotes) {
                  updateUiState.releaseNotes
                    .lineSequence()
                    .map { it.trim() }
                    .filter { line ->
                      line.isNotBlank() &&
                        !line.startsWith("---") &&
                        !line.contains("http://", ignoreCase = true) &&
                        !line.contains("https://", ignoreCase = true) &&
                        !line.contains("sha-256", ignoreCase = true) &&
                        !line.contains("sha256", ignoreCase = true) &&
                        !Regex("^[0-9a-fA-F]{32,64}$").matches(line)
                    }
                    .joinToString("\n")
                }
              if (cleanNotes.isNotBlank()) {
                Surface(
                  color = IlmoraLightGrey,
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Column(modifier = Modifier.padding(10.dp)) {
                    Text(
                      text = "What's New",
                      fontSize = 11.sp,
                      fontWeight = FontWeight.Black,
                      color = IlmoraRoyalBlue,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                      text = cleanNotes,
                      fontSize = 12.sp,
                      color = IlmoraSlateText,
                      lineHeight = 17.sp,
                    )
                  }
                }
              }
              if (updateUiState.downloading) {
                Text(
                  text = "${stringResource(R.string.update_downloading)} ${updateUiState.progressPercent}%",
                  fontSize = 12.sp,
                  fontWeight = FontWeight.Bold,
                  color = IlmoraRoyalBlue,
                )
                LinearProgressIndicator(
                  progress = { (updateUiState.progressPercent / 100f).coerceIn(0f, 1f) },
                  modifier = Modifier.fillMaxWidth(),
                  color = IlmoraOrange,
                )
              }
              if (updateUiState.statusMessage != null) {
                Text(
                  text = updateUiState.statusMessage.orEmpty(),
                  color = Color(0xFF065F46),
                  fontSize = 12.sp,
                  fontWeight = FontWeight.SemiBold,
                )
              }
              if (updateUiState.errorMessage != null) {
                Text(
                  text = "Unable to complete update right now. Please try again.",
                  color = Color(0xFFB91C1C),
                  fontSize = 12.sp,
                  fontWeight = FontWeight.SemiBold,
                )
              }
            }
          },
          dismissButton =
            when {
              updateUiState.downloading -> {
                {
                  TextButton(
                    onClick = {
                      activeDownloadJob?.cancel()
                      activeDownloadJob = null
                      updateUiState =
                        updateUiState.copy(
                          downloading = false,
                          statusMessage = "Download paused. Tap Update to try again.",
                          errorMessage = null,
                        )
                    },
                    modifier = Modifier.testTag("update_cancel_button"),
                  ) {
                    Text(
                      text = stringResource(R.string.update_cancel_button),
                      fontWeight = FontWeight.Bold,
                      color = Color(0xFFB91C1C),
                    )
                  }
                }
              }
              !updateUiState.mandatory -> {
                {
                  TextButton(
                    onClick = {
                      IlmoraConfigStore.markOptionalVersionDismissed(context, updateUiState.versionCode)
                      updateUiState = updateUiState.copy(showDialog = false)
                    },
                    modifier = Modifier.testTag("update_later_button"),
                  ) {
                    Text(
                      text = stringResource(R.string.update_later_button),
                      fontWeight = FontWeight.Bold,
                      color = Color(0xFF475569),
                    )
                  }
                }
              }
              else -> null
            },
          confirmButton = {
            val verifiedFile = updateUiState.verifiedApkPath?.let { File(it) }?.takeIf { it.exists() }
            Button(
              enabled = !updateUiState.downloading,
              colors = ButtonDefaults.buttonColors(containerColor = IlmoraOrange),
              modifier = Modifier.testTag("update_now_button"),
              onClick = { startVerifiedApkDownloadOrInstall() },
            ) {
              Text(
                text =
                  when {
                    updateUiState.needsUnknownSourcesPermission ->
                      stringResource(R.string.update_open_permission_settings)
                    verifiedFile != null -> stringResource(R.string.update_install_ready_button)
                    updateUiState.errorMessage != null -> stringResource(R.string.update_retry_button)
                    else -> stringResource(R.string.update_now_button)
                  },
                fontWeight = FontWeight.Black,
                color = IlmoraWhite,
              )
            }
          },
        )
      }

      IlmoraSplashOverlay(
        visible = showSplash,
        versionName = BuildConfig.VERSION_NAME,
      )
    }
  }
}

class IlmoraAndroidBridge(
  private val context: Context,
  private val onSaveFile: (fileName: String, mimeType: String, content: String) -> Unit,
  private val onPrint: () -> Unit,
  private val onRequestCurrentLocation: () -> Unit,
  private val onOpenLocationSettings: () -> Unit,
  private val onPickLandmarkPhoto: (source: String) -> Unit,
  private val onStartRiderTracking: (riderUsername: String, riderName: String) -> Unit,
  private val onStopRiderTracking: (riderUsername: String) -> Unit,
  private val onOpenExternalNavigation: (destLat: Double, destLng: Double, waypointsCsv: String) -> Unit,
  private val onCheckForAppUpdate: () -> Unit,
  private val onOpenUpdateInstallerDialog: () -> Unit,
  private val onStartAppUpdateDownload: () -> Unit,
  private val onCancelAppUpdateDownload: () -> Unit,
  private val onGetAppUpdateState: () -> String,
  private val onRemindUpdateLater: (versionCode: Int) -> Unit,
  private val onAskSmartShopAssistant: (requestJson: String) -> Unit,
  private val onSyncCustomerShoppingLists: (requestJson: String) -> Unit,
  private val onCheckLocalAdminStatus: () -> Unit,
  private val onConfirmInitialAdminSetup: (confirmedSaved: Boolean) -> Unit,
  private val onAuthenticateLocalAdmin: (username: String, password: String) -> Unit,
  private val onChangeLocalAdminPassword: (sessionToken: String, currentPassword: String, newPassword: String, confirmPassword: String) -> Unit,
  private val onLogoutLocalAdminSession: (sessionToken: String) -> Unit,
  private val onGenerateStrongPassword: () -> String,
  private val onCopySensitiveText: (label: String, text: String) -> Boolean,
  private val onFetchGitHubControlCenter: (owner: String, repo: String) -> Unit,
  private val onFetchGitHubCommitDetail: (owner: String, repo: String, sha: String) -> Unit,
  private val onFetchGitHubContents: (owner: String, repo: String, path: String, branch: String) -> Unit,
  private val onCheckBackendStatus: (backendUrl: String, adminSecret: String) -> Unit,
  private val onSelectApkFromDevice: () -> Unit,
  private val onPickRepoUploadFile: () -> Unit,
  private val onCommitRepoFileViaBackend: (
    backendUrl: String,
    adminSecret: String,
    path: String,
    branch: String,
    message: String,
    contentText: String,
    contentBase64: String,
    sha: String,
    adminId: String,
  ) -> Unit,
  private val onPublishReleaseViaBackend: (
    backendUrl: String,
    adminSecret: String,
    stagedPath: String,
    versionName: String,
    versionCode: Long,
    releaseTag: String,
    releaseTitle: String,
    releaseNotes: String,
    importance: String,
    mandatory: Boolean,
    minVersion: Int,
    adminId: String,
  ) -> Unit,
) {
  @JavascriptInterface
  fun saveFile(fileName: String, mimeType: String, content: String) {
    onSaveFile(fileName, mimeType, content)
  }

  @JavascriptInterface
  fun printPage() {
    onPrint()
  }

  @JavascriptInterface
  fun requestCurrentLocation() {
    onRequestCurrentLocation()
  }

  @JavascriptInterface
  fun isLocationEnabled(): Boolean = LocationHelper.isLocationEnabled(context)

  @JavascriptInterface
  fun openLocationSettings() {
    onOpenLocationSettings()
  }

  @JavascriptInterface
  fun pickLandmarkPhoto(source: String) {
    onPickLandmarkPhoto(source)
  }

  @JavascriptInterface
  fun startRiderTracking(riderUsername: String, riderName: String) {
    onStartRiderTracking(riderUsername, riderName)
  }

  @JavascriptInterface
  fun stopRiderTracking(riderUsername: String) {
    onStopRiderTracking(riderUsername)
  }

  @JavascriptInterface
  fun openExternalNavigation(destLat: Double, destLng: Double, waypointsCsv: String) {
    onOpenExternalNavigation(destLat, destLng, waypointsCsv)
  }

  @JavascriptInterface
  fun getNativeConfig(): String = IlmoraConfigStore.toJsonString(context)

  @JavascriptInterface
  fun getDeviceOptimizationProfile(): String = DeviceOptimizationHelper.toJsonString(context)

  @JavascriptInterface
  fun saveNativeConfig(jsonStr: String): Boolean {
    return runCatching {
        IlmoraConfigStore.updateFromJson(context, jsonStr)
        UpdateScheduler.schedulePeriodicCheck(context)
        true
      }
      .getOrDefault(false)
  }

  @JavascriptInterface
  fun checkForAppUpdate() {
    onCheckForAppUpdate()
  }

  @JavascriptInterface
  fun openUpdateInstallerDialog() {
    onOpenUpdateInstallerDialog()
  }

  @JavascriptInterface
  fun startAppUpdateDownload() {
    onStartAppUpdateDownload()
  }

  @JavascriptInterface
  fun cancelAppUpdateDownload() {
    onCancelAppUpdateDownload()
  }

  @JavascriptInterface
  fun getAppUpdateState(): String = onGetAppUpdateState()

  @JavascriptInterface
  fun remindUpdateLater(versionCode: Int) {
    onRemindUpdateLater(versionCode)
  }

  @JavascriptInterface
  fun setAutoUpdateEnabled(enabled: Boolean): Boolean {
    return runCatching {
        IlmoraConfigStore.setAutoUpdateEnabled(context, enabled)
        UpdateScheduler.schedulePeriodicCheck(context)
        true
      }
      .getOrDefault(false)
  }

  @JavascriptInterface
  fun askSmartShopAssistant(requestJson: String) {
    onAskSmartShopAssistant(requestJson)
  }

  @JavascriptInterface
  fun syncCustomerShoppingLists(requestJson: String) {
    onSyncCustomerShoppingLists(requestJson)
  }

  @JavascriptInterface
  fun checkLocalAdminStatus() {
    onCheckLocalAdminStatus()
  }

  @JavascriptInterface
  fun confirmInitialAdminSetup(confirmedSaved: Boolean) {
    onConfirmInitialAdminSetup(confirmedSaved)
  }

  @JavascriptInterface
  fun authenticateLocalAdmin(username: String, password: String) {
    onAuthenticateLocalAdmin(username, password)
  }

  @JavascriptInterface
  fun changeLocalAdminPassword(
    sessionToken: String,
    currentPassword: String,
    newPassword: String,
    confirmPassword: String,
  ) {
    onChangeLocalAdminPassword(sessionToken, currentPassword, newPassword, confirmPassword)
  }

  @JavascriptInterface
  fun logoutLocalAdminSession(sessionToken: String) {
    onLogoutLocalAdminSession(sessionToken)
  }

  @JavascriptInterface
  fun generateStrongAdminPassword(): String = onGenerateStrongPassword()

  @JavascriptInterface
  fun copySensitiveText(label: String, text: String): Boolean = onCopySensitiveText(label, text)

  @JavascriptInterface
  fun fetchGitHubControlCenter(owner: String, repo: String) {
    onFetchGitHubControlCenter(owner, repo)
  }

  @JavascriptInterface
  fun fetchGitHubCommitDetail(owner: String, repo: String, sha: String) {
    onFetchGitHubCommitDetail(owner, repo, sha)
  }

  @JavascriptInterface
  fun fetchGitHubContents(owner: String, repo: String, path: String, branch: String) {
    onFetchGitHubContents(owner, repo, path, branch)
  }

  @JavascriptInterface
  fun checkBackendStatus(backendUrl: String, adminSecret: String) {
    onCheckBackendStatus(backendUrl, adminSecret)
  }

  @JavascriptInterface
  fun selectApkFromDevice() {
    onSelectApkFromDevice()
  }

  @JavascriptInterface
  fun pickRepoUploadFile() {
    onPickRepoUploadFile()
  }

  @JavascriptInterface
  fun commitRepoFileViaBackend(
    backendUrl: String,
    adminSecret: String,
    path: String,
    branch: String,
    message: String,
    contentText: String,
    contentBase64: String,
    sha: String,
    adminId: String,
  ) {
    onCommitRepoFileViaBackend(
      backendUrl,
      adminSecret,
      path,
      branch,
      message,
      contentText,
      contentBase64,
      sha,
      adminId,
    )
  }

  @JavascriptInterface
  fun publishReleaseViaBackend(
    backendUrl: String,
    adminSecret: String,
    stagedPath: String,
    versionName: String,
    versionCode: Long,
    releaseTag: String,
    releaseTitle: String,
    releaseNotes: String,
    importance: String,
    mandatory: Boolean,
    minVersion: Int,
    adminId: String,
  ) {
    onPublishReleaseViaBackend(
      backendUrl,
      adminSecret,
      stagedPath,
      versionName,
      versionCode,
      releaseTag,
      releaseTitle,
      releaseNotes,
      importance,
      mandatory,
      minVersion,
      adminId,
    )
  }
}
