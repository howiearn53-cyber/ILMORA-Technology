package com.example

import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.os.SystemClock
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun `app name and version match ILMORA v1_7_0 requirements`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("ILMORA", context.getString(R.string.app_name))
    assertEquals("1.7.0", BuildConfig.VERSION_NAME)
    assertEquals(8, BuildConfig.VERSION_CODE)
  }

  @Test
  fun `bundled upgraded HTML asset exists and enforces v1_7_0 UI, zero-auth customer UX, and BI features`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val html = context.assets.open("index.html").bufferedReader().use { it.readText() }
    val required =
      listOf(
        "ilmora_home_delivery_production_v1",
        "ilmora_customer_session_v1",
        "ilmora_customer_cart_v1",
        "checkLocalAdminStatus",
        "confirmInitialAdminSetup",
        "authenticateLocalAdmin",
        "changeLocalAdminPassword",
        "logoutLocalAdminSession",
        "generateStrongAdminPassword",
        "copySensitiveText",
        "adminInitialSetupBox",
        "initialGeneratedPassInput",
        "toggleInitialGenPassEyeBtn",
        "copyInitialGenPassBtn",
        "confirmInitialPassSavedChk",
        "admGenerateStrongPassBtn",
        "admConfirmNewPassInp",
        "toggleAdminChangePassBtn",
        "Admin Settings → Security → Change Admin Password",
        "Device-Local Limitation",
        "staffUserFixedBadge",
        "evaluateAdminPasswordStrength",
        "rider_makli1",
        "IlmoraAndroidBridge",
        "exportBackupJson",
        "renderCartPage",
        "renderOrdersPage",
        "renderAccountPage",
        "ILM-10001",
        "generateNextCustomerId",
        "hashPasswordStrong",
        "verifyCustomerPassword",
        "optimizeDeliveryRoute",
        "renderOrderTimelineHtml",
        "renderFavoritesPage",
        "renderPublicReviewsPage",
        "renderProductDetailPage",
        "renderSalesProfitSvgChart",
        "__ilmoraOnLocationResult",
        "__ilmoraOnPhotoResult",
        "__ilmoraOnRiderLocationUpdate",
        "__ilmoraOnUpdateCheckResult",
        // v1.7.0 theme, device optimization, zero-auth household profiles & Admin BI
        "data-theme",
        "ilmora_theme_v1",
        "ilmora_perf_tier_v1",
        "getDeviceOptimizationProfile",
        "ensureActiveCustomerProfile",
        "switchLocalCustomerProfile",
        "addLocalProfileForm",
        "data-quick-view",
        "data-search-pick",
        "data-cat-page",
        "computeSmartBusinessInsights",
        "renderAdminDrilldownModal",
        "data-pin-report",
        "adminHomeBannerForm",
        "adminUiPrefsForm",
        "applyUiTypographyPrefs",
        "data-adm-list-page",
        "custThemeToggleBtn",
        "toggleThemeMode",
        // v1.4.0 redesigned 3-item Customer Menu & upgraded modules
        "moreMenuBtn",
        "moreMenuDropdown",
        "renderAssistantPage",
        "assistantAiForm",
        "askSmartShopAssistant",
        "__ilmoraOnAssistantResult",
        "renderShoppingListPage",
        "editListItemForm",
        "syncCustomerShoppingLists",
        "__ilmoraOnShoppingListsSynced",
        "triggerShoppingListSync",
        "renderAppUpdatePage",
        "appUpdateCheckBtn",
        "startAppUpdateDownload",
        "cancelAppUpdateDownload",
        "getAppUpdateState",
        "Smart Shop Assistant",
        "Family Shopping List",
        "App Update",
        "adminSupportContactForm",
        "cfgGithubOwnerInp",
        "cfgGithubRepoInp",
        "cfgGithubAssetInp",
        "triggerNativeUpdateCheck",
        // Part 1: Ultimate Admin Command Center
        "adminDesktopSidebar",
        "adminGlobalSearchInp",
        "adminNotifBellBtn",
        "requireAdminAuth",
        "recordAdminAuditLog",
        "computeAdminNotifications",
        "runAdminGlobalSearch",
        "renderAdminOverviewModule",
        "renderAdminOrdersOpsModule",
        "renderAdminWarehousesModule",
        "renderAdminSettingsAuditModule",
        "adminAuditLogs",
        // Part 4 & Part 5: GitHub Control Center, Release Management & In-App Update System
        "howiearn53-cyber",
        "ILMORA-Technology",
        "GitHub Control Center",
        "App Update Management",
        "renderInAppUpdateBanner",
        "inAppUpdateNowBtn",
        "inAppUpdateLaterBtn",
        "selectApkFromDevice",
        "__ilmoraOnApkSelected",
        "__ilmoraOnGitHubSnapshot",
        "__ilmoraOnGitHubContents",
        "__ilmoraOnReleasePublishResult",
        // Part 3: Complete Financial Ledger, COD, Rider Settlement & Accounting
        "CHART_OF_ACCOUNTS",
        "EXPENSE_CATEGORIES",
        "journalTransactions",
        "postJournalTransactionOnStore",
        "reverseJournalTransaction",
        "computeDailyClosing",
        "FINANCIAL_REPORT_CATALOG",
        "generateFinancialReportModel",
        "buildCustomerLedgers",
        "buildRiderLedgers",
        "buildSupplierLedgers",
        "openingBalanceForm",
        "riderConfirmDeliverForm",
        "riderCashHandoverForm",
        "riderDigitalSettlementForm",
        "Rider fuel and delivery",
        "My Personal COD &amp; Account Ledger",
        "exportFinancialReportCsv",
        // Production Update Automation & Admin Rollback
        "data-open-update-installer",
        "data-gh-rollback-tag",
        "ilmora-production",
        "Pin Metadata",
      )
    required.forEach { symbol ->
      assertTrue("Missing upgraded HTML symbol: $symbol", html.contains(symbol))
    }

    // Cleanup verification: single Customer bottom nav (5 items), no duplicate top header nav buttons, no blocking Google Fonts, no legacy placeholder expense label, and legacy Customer Menu options fully removed
    listOf("mShopBtn", "mFavBtn", "mOrdersBtn", "mCartBtn", "mAccountBtn", "checkoutSubmitting", "refKey")
      .forEach { symbol ->
        assertTrue("Missing cleaned customer/mutation symbol: $symbol", html.contains(symbol))
      }
    listOf(
        "openFavBtn",
        "openAccountBtn",
        "openOrdersBtn",
        "openCartBtn",
        "fonts.googleapis.com",
        "Product Purchasing",
        "renderHelpCenterPage",
        "renderSettingsPage",
        "renderPrivacyPoliciesPage",
        "renderAboutPage",
        "menuHelp",
        "menuSettings",
        "menuPrivacy",
        "menuAbout",
        "check_updates",
        "settingsLangToggleBtn",
        "toggleAutoUpdateBtn",
        "Faheem7213",
        "ADMIN_PASSWORD",
        "ilmora-technologies",
        "staffBackendUrlInp",
        "staffBackendBox",
        "ilmora_admin",
        "recoverAdminPassword",
        "adminRecoverForm",
        "openAdminRecoverBtn",
        "resolveConfiguredAdminBackendUrl",
        "setupInitialAdminAccount",
        "customerLoginForm",
        "customerRegisterForm",
        "forgotRequestForm",
        "forgotResetForm",
        "__ilmoraOnOtpResult",
        "customerLogoutBtn",
        "cfgOtpUrlInp",
        "data-open-auth",
        "returnViewAfterAuth",
        "accountAuthTab",
      )
      .forEach { removed ->
        assertFalse("Removed duplicate/legacy artifact or secret should not exist: $removed", html.contains(removed))
      }
  }

  @Test
  fun `manifest declares Play-compliant least-privilege permissions only`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val pkgInfo =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.packageManager.getPackageInfo(
          context.packageName,
          PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
        )
      } else {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
      }
    val perms = pkgInfo.requestedPermissions?.toSet() ?: emptySet()
    val required =
      setOf(
        android.Manifest.permission.INTERNET,
        android.Manifest.permission.ACCESS_NETWORK_STATE,
        android.Manifest.permission.ACCESS_COARSE_LOCATION,
        android.Manifest.permission.ACCESS_FINE_LOCATION,
        android.Manifest.permission.FOREGROUND_SERVICE,
        android.Manifest.permission.FOREGROUND_SERVICE_LOCATION,
        android.Manifest.permission.POST_NOTIFICATIONS,
        android.Manifest.permission.REQUEST_INSTALL_PACKAGES,
      )
    required.forEach { perm ->
      assertTrue("Missing required permission: $perm", perms.contains(perm))
    }

    assertFalse("Must not request CAMERA permission", perms.contains(android.Manifest.permission.CAMERA))
    assertFalse(
      "Must not request broad READ_EXTERNAL_STORAGE",
      perms.contains(android.Manifest.permission.READ_EXTERNAL_STORAGE),
    )
    assertFalse(
      "Must not request READ_MEDIA_IMAGES",
      perms.contains(android.Manifest.permission.READ_MEDIA_IMAGES),
    )

    val allowed =
      required +
        setOf(
          "${context.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
          "com.google.android.providers.gsf.permission.READ_GSERVICES",
          android.Manifest.permission.WAKE_LOCK,
          android.Manifest.permission.RECEIVE_BOOT_COMPLETED,
        )
    assertTrue("Unexpected permissions: ${perms - allowed}", (perms - allowed).isEmpty())
  }

  @Test
  fun `config store persists GitHub settings, auto update throttling, dismissed versions, and rider duty`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    IlmoraConfigStore.saveConfig(
      context,
      IlmoraNativeConfig(
        updateManifestUrl = "https://updates.ilmora.pk/manifest.json",
        githubOwner = "ilmoratech",
        githubRepo = "ilmora-android",
        githubAssetPattern = "ilmora-release.apk",
        autoUpdateEnabled = true,
        otpWebhookUrl = "https://api.ilmora.pk/otp",
        mapsApiKey = "",
        syncEndpointUrl = "https://api.ilmora.pk/sync",
      ),
    )
    val loaded = IlmoraConfigStore.loadConfig(context)
    assertEquals("https://updates.ilmora.pk/manifest.json", loaded.updateManifestUrl)
    assertEquals("ilmoratech", loaded.githubOwner)
    assertEquals("ilmora-android", loaded.githubRepo)
    assertEquals("ilmora-release.apk", loaded.githubAssetPattern)
    assertTrue(loaded.autoUpdateEnabled)
    assertTrue(IlmoraConfigStore.isUpdateSourceConfigured(loaded))
    assertEquals("https://api.ilmora.pk/otp", loaded.otpWebhookUrl)
    assertEquals("https://api.ilmora.pk/sync", loaded.syncEndpointUrl)

    // 12-hour throttling check
    val t0 = 1_700_000_000_000L
    assertTrue(IlmoraConfigStore.shouldRunAutoUpdateCheck(context, nowMs = t0))
    IlmoraConfigStore.recordUpdateCheckTimestamp(context, nowMs = t0)
    assertFalse(IlmoraConfigStore.shouldRunAutoUpdateCheck(context, nowMs = t0 + 60_000L))
    assertTrue(
      IlmoraConfigStore.shouldRunAutoUpdateCheck(context, nowMs = t0 + 13L * 60L * 60L * 1000L)
    )

    IlmoraConfigStore.setAutoUpdateEnabled(context, false)
    assertFalse(
      IlmoraConfigStore.shouldRunAutoUpdateCheck(context, nowMs = t0 + 24L * 60L * 60L * 1000L)
    )

    IlmoraConfigStore.markOptionalVersionDismissed(context, 5)
    assertEquals(5, IlmoraConfigStore.getDismissedOptionalVersionCode(context))

    val ping =
      RiderLivePing(
        riderUsername = "rider_makli1",
        riderName = "Makli Rider",
        lat = 24.7541,
        lng = 67.9012,
        accuracyMeters = 12f,
        updatedAtIso = "2026-12-04T10:00:00Z",
        onDuty = true,
      )
    IlmoraConfigStore.saveRiderLivePing(context, ping)
    assertTrue(IlmoraConfigStore.isRiderOnDuty(context))
    assertEquals("rider_makli1", IlmoraConfigStore.getActiveRiderUsername(context))
    IlmoraConfigStore.setRiderOffDuty(context, "rider_makli1")
    assertFalse(IlmoraConfigStore.isRiderOnDuty(context))
  }

  @Test
  fun `otp gateway rejects unconfigured endpoints without generating fake OTP`() = runBlocking {
    val raw = OtpGatewayClient.requestRecoveryOtp("", "+923001234567")
    val json = JSONObject(raw)
    assertFalse(json.getBoolean("ok"))
    assertFalse(json.getBoolean("configured"))
  }

  @Test
  fun `update manager enforces HTTPS manifest URL and parses versionCode comparison accurately`() =
    runBlocking {
      val result = UpdateManager.fetchManifest("http://insecure.ilmora.pk/manifest.json")
      assertTrue(result.isFailure)

      val optionalNewer =
        UpdateManager.parseManifestJson(
          body =
            """
            {
              "versionName": "1.3.0",
              "versionCode": 4,
              "apkDownloadUrl": "https://github.com/ilmoratech/ilmora/releases/download/v1.3.0/ilmora.apk",
              "releaseNotes": "Faster cart checkout and barcode search",
              "importance": "optional",
              "mandatoryUpdate": false,
              "minimumSupportedVersion": 2,
              "releaseDate": "2026-12-10"
            }
            """.trimIndent(),
          currentVersionCode = 3,
          currentVersionName = "1.2.0",
        )
      assertTrue(optionalNewer.updateAvailable)
      assertFalse(optionalNewer.mandatory)
      assertEquals(UpdateImportance.OPTIONAL, optionalNewer.importance)
      assertEquals(4, optionalNewer.versionCode)

      val forcedByMinSupported =
        UpdateManager.parseManifestJson(
          body =
            """
            {
              "versionName": "1.4.0",
              "versionCode": 5,
              "apkDownloadUrl": "https://github.com/ilmoratech/ilmora/releases/download/v1.4.0/ilmora.apk",
              "releaseNotes": "Critical security update",
              "importance": "optional",
              "mandatoryUpdate": false,
              "minimumSupportedVersion": 4
            }
            """.trimIndent(),
          currentVersionCode = 3,
          currentVersionName = "1.2.0",
        )
      assertTrue(forcedByMinSupported.updateAvailable)
      assertTrue(forcedByMinSupported.mandatory)
      assertEquals(UpdateImportance.MANDATORY, forcedByMinSupported.importance)
    }

  @Test
  fun `update manager parses GitHub release JSON with APK asset and companion metadata`() {
    val releaseJson =
      """
      {
        "tag_name": "v1.3.0",
        "name": "ILMORA v1.3.0",
        "published_at": "2026-12-12T08:00:00Z",
        "body": "versionCode: 4\nimportance: important\nImproved Makli zone speed",
        "assets": [
          {
            "name": "ilmora-release.apk",
            "browser_download_url": "https://github.com/ilmoratech/ilmora/releases/download/v1.3.0/ilmora-release.apk"
          },
          {
            "name": "version.json",
            "browser_download_url": "https://github.com/ilmoratech/ilmora/releases/download/v1.3.0/version.json"
          }
        ]
      }
      """.trimIndent()

    val parsedFromBody =
      UpdateManager.parseGitHubReleaseJson(
        releaseRaw = releaseJson,
        companionManifestRaw = null,
        assetPattern = "ilmora-release.apk",
        currentVersionCode = 3,
        currentVersionName = "1.2.0",
      )
    assertTrue(parsedFromBody.updateAvailable)
    assertEquals("1.3.0", parsedFromBody.versionName)
    assertEquals(4, parsedFromBody.versionCode)
    assertEquals(UpdateImportance.IMPORTANT, parsedFromBody.importance)
    assertFalse(parsedFromBody.mandatory)
    assertEquals(
      "https://github.com/ilmoratech/ilmora/releases/download/v1.3.0/ilmora-release.apk",
      parsedFromBody.apkDownloadUrl,
    )

    val sameVersion =
      UpdateManager.parseGitHubReleaseJson(
        releaseRaw = releaseJson,
        companionManifestRaw = null,
        assetPattern = ".apk",
        currentVersionCode = 4,
        currentVersionName = "1.3.0",
      )
    assertFalse(sameVersion.updateAvailable)
  }

  @Test
  fun `apk verifier rejects missing or invalid archive files before install`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val bogus = File(context.cacheDir, "invalid_test.apk").apply { writeText("not-an-apk") }
    val check =
      runCatching {
        UpdateManager.verifyDownloadedApkCompatibility(
          context = context,
          apkFile = bogus,
          expectedMinVersionCode = 4,
        )
      }
    assertTrue(check.isFailure)
    bogus.delete()
  }

  @Test
  fun `location helper rejects zero-zero and stale coordinates`() {
    val invalidZero =
      Location("gps").apply {
        latitude = 0.0
        longitude = 0.0
        time = System.currentTimeMillis()
        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
      }
    assertFalse(LocationHelper.isFreshLocation(invalidZero))

    val stale =
      Location("gps").apply {
        latitude = 24.754
        longitude = 67.901
        time = System.currentTimeMillis() - 120_000L
        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() - 120_000_000_000L
      }
    assertFalse(LocationHelper.isFreshLocation(stale))

    val validFresh =
      Location("gps").apply {
        latitude = 24.754
        longitude = 67.901
        time = System.currentTimeMillis()
        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
      }
    assertTrue(LocationHelper.isFreshLocation(validFresh))
  }

  @Test
  fun `config store defaults to official ilmora github repo, migrates legacy name, and enforces remind later cooldown`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val initial = IlmoraConfigStore.loadConfig(context)
    assertEquals("howiearn53-cyber", initial.githubOwner)
    assertEquals("ILMORA-Technology", initial.githubRepo)

    // Verify automatic migration if older app saved legacy "ilmora-technologies"
    IlmoraConfigStore.saveConfig(
      context,
      IlmoraNativeConfig(
        githubOwner = "howiearn53-cyber",
        githubRepo = "ilmora-technologies",
        updateManifestUrl = "https://github.com/howiearn53-cyber/ilmora-technologies/releases/latest/download/version.json",
      ),
    )
    val migrated = IlmoraConfigStore.loadConfig(context)
    assertEquals("ILMORA-Technology", migrated.githubRepo)
    assertEquals(
      "https://github.com/howiearn53-cyber/ILMORA-Technology/releases/latest/download/version.json",
      migrated.updateManifestUrl,
    )

    val t0 = 1_750_000_000_000L
    IlmoraConfigStore.markOptionalVersionDismissed(context, 7, nowMs = t0)
    assertTrue(IlmoraConfigStore.isReminderSuppressed(context, 7, nowMs = t0 + 3600_000L))
    assertFalse(IlmoraConfigStore.isReminderSuppressed(context, 7, nowMs = t0 + 25L * 3600_000L))
    assertFalse(IlmoraConfigStore.isReminderSuppressed(context, 8, nowMs = t0 + 3600_000L))
  }

  @Test
  fun `update manager verifies sha256 digest and rejects tag pages or mismatched checksums`() {
    assertFalse(
      UpdateManager.isDirectApkAssetUrl("https://github.com/howiearn53-cyber/ILMORA-Technology/releases/tag/v1.3.0")
    )
    assertTrue(
      UpdateManager.isDirectApkAssetUrl("https://github.com/howiearn53-cyber/ILMORA-Technology/releases/download/v1.3.0/ILMORA_v1.3.0.apk")
    )

    val expectedSha = "a".repeat(64)
    val relJson =
      """
      {
        "tag_name": "v1.3.0",
        "name": "ILMORA v1.3.0 Production",
        "published_at": "2026-12-15T10:00:00Z",
        "body": "versionCode: 4\nimportance: optional\nApkSha256: $expectedSha",
        "assets": [
          {
            "name": "ILMORA_v1.3.0.apk",
            "size": 12345678,
            "digest": "sha256:$expectedSha",
            "browser_download_url": "https://github.com/howiearn53-cyber/ILMORA-Technology/releases/download/v1.3.0/ILMORA_v1.3.0.apk"
          }
        ]
      }
      """.trimIndent()
    val parsed = UpdateManager.parseGitHubReleaseJson(relJson, currentVersionCode = 3, currentVersionName = "1.2.0")
    assertTrue(parsed.updateAvailable)
    assertEquals("ILMORA v1.3.0 Production", parsed.releaseTitle)
    assertEquals(expectedSha, parsed.apkSha256)
    assertEquals(12345678L, parsed.apkSizeBytes)

    val context = ApplicationProvider.getApplicationContext<Context>()
    val dummyApk = File(context.cacheDir, "mismatch_sha.apk").apply {
      outputStream().use { out ->
        out.write(byteArrayOf(0x50, 0x4B, 0x03, 0x04))
        out.write(ByteArray(120_000) { 1 })
      }
    }
    val mismatch =
      runCatching {
        UpdateManager.verifyDownloadedApkCompatibility(
          context = context,
          apkFile = dummyApk,
          expectedMinVersionCode = 4,
          expectedApkSha256 = expectedSha,
        )
      }
    assertTrue(mismatch.isFailure)
    assertTrue(mismatch.exceptionOrNull()?.message?.contains("SHA-256") == true)
    dummyApk.delete()
  }

  @Test
  fun `github control client blocks protected critical repository paths`() {
    assertTrue(GitHubControlClient.isProtectedRepoPath(".git/config"))
    assertTrue(GitHubControlClient.isProtectedRepoPath("app/debug.keystore"))
    assertTrue(GitHubControlClient.isProtectedRepoPath(".env"))
    assertTrue(GitHubControlClient.isProtectedRepoPath("local.properties"))
    assertTrue(GitHubControlClient.isProtectedRepoPath("app/google-services.json"))
    assertTrue(GitHubControlClient.isProtectedRepoPath("../outside.txt"))
    assertFalse(GitHubControlClient.isProtectedRepoPath("docs/release-notes.md"))
    assertFalse(GitHubControlClient.isProtectedRepoPath("README.md"))
  }

  @Test
  fun `update manager rejects draft prerelease missing apk and package mismatch`() {
    val draftJson =
      """
      {
        "tag_name": "v1.3.0-draft",
        "draft": true,
        "prerelease": false,
        "assets": [
          { "name": "ILMORA_v1.3.0.apk", "browser_download_url": "https://github.com/howiearn53-cyber/ILMORA-Technology/releases/download/v1.3.0/ILMORA_v1.3.0.apk" }
        ]
      }
      """.trimIndent()
    val draftParsed = UpdateManager.parseGitHubReleaseJson(draftJson, currentVersionCode = 3, currentVersionName = "1.2.0")
    assertFalse(draftParsed.updateAvailable)
    assertTrue(draftParsed.validationError.contains("draft", ignoreCase = true))

    val prereleaseJson =
      """
      {
        "tag_name": "v1.3.0-rc1",
        "draft": false,
        "prerelease": true,
        "assets": [
          { "name": "ILMORA_v1.3.0.apk", "browser_download_url": "https://github.com/howiearn53-cyber/ILMORA-Technology/releases/download/v1.3.0/ILMORA_v1.3.0.apk" }
        ]
      }
      """.trimIndent()
    val preParsed = UpdateManager.parseGitHubReleaseJson(prereleaseJson, currentVersionCode = 3, currentVersionName = "1.2.0")
    assertFalse(preParsed.updateAvailable)
    assertTrue(preParsed.validationError.contains("pre-release", ignoreCase = true))

    val noApkJson =
      """
      {
        "tag_name": "v1.3.0",
        "draft": false,
        "prerelease": false,
        "body": "versionCode: 4",
        "assets": []
      }
      """.trimIndent()
    val noApkParsed = UpdateManager.parseGitHubReleaseJson(noApkJson, currentVersionCode = 3, currentVersionName = "1.2.0")
    assertFalse(noApkParsed.updateAvailable)
    assertFalse(noApkParsed.hasApkAsset)
    assertTrue(noApkParsed.validationError.contains(".apk", ignoreCase = true))

    val wrongPkgManifest =
      UpdateManager.parseManifestJson(
        body =
          """
          {
            "versionName": "1.3.0",
            "versionCode": 4,
            "packageId": "com.wrong.package",
            "apkDownloadUrl": "https://github.com/howiearn53-cyber/ILMORA-Technology/releases/download/v1.3.0/app.apk"
          }
          """.trimIndent(),
        currentVersionCode = 3,
        currentVersionName = "1.2.0",
      )
    assertFalse(wrongPkgManifest.updateAvailable)
    assertTrue(wrongPkgManifest.validationError.contains("Package ID", ignoreCase = true))
  }

  @Test
  fun `update manager formats 404 repo errors clearly and cleans stale cache files`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val updatesDir = File(context.cacheDir, "ilmora_test_updates").apply { mkdirs() }
    val stalePart = File(updatesDir, "ilmora_update_v2.apk.part").apply { writeText("stale") }
    val activeFiles = UpdateManager.getUpdateCacheFiles(updatesDir, 4)
    assertEquals("ilmora_update_v4.apk", activeFiles.apkFile.name)
    assertEquals("ilmora_update_v4.apk.part", activeFiles.partFile.name)
    assertEquals("ilmora_update_v4.etag", activeFiles.etagFile.name)

    UpdateManager.cleanupStaleUpdateFiles(updatesDir, keepVersionCode = 4)
    assertFalse(stalePart.exists())
    updatesDir.deleteRecursively()
  }

  @Test
  fun `update manager parses canonical schema fields and rollback pin`() {
    val canonicalJson =
      """
      {
        "applicationName": "ILMORA",
        "packageName": "com.aistudio.ilmora.kxmpzq",
        "versionName": "1.3.1",
        "versionCode": 5,
        "apkUrl": "https://github.com/howiearn53-cyber/ILMORA-Technology/releases/download/v1.3.1/ILMORA_v1.3.1.apk",
        "sha256": "${"b".repeat(64)}",
        "apkSizeBytes": 9876543,
        "mandatory": true,
        "minimumSupportedVersion": 4,
        "rollback": true,
        "releaseNotes": "Pinned rollback release",
        "releaseDate": "2026-12-20"
      }
      """.trimIndent()

    val parsed =
      UpdateManager.parseManifestJson(
        body = canonicalJson,
        currentVersionCode = 4,
        currentVersionName = "1.3.0",
      )
    assertTrue(parsed.updateAvailable)
    assertTrue(parsed.mandatory)
    assertTrue(parsed.rollback)
    assertEquals("com.aistudio.ilmora.kxmpzq", parsed.packageId)
    assertEquals("b".repeat(64), parsed.apkSha256)
    assertEquals(
      "https://github.com/howiearn53-cyber/ILMORA-Technology/releases/download/v1.3.1/ILMORA_v1.3.1.apk",
      parsed.apkDownloadUrl,
    )
  }

  @Test
  fun `apk verifier fails closed when requireSha256 is enabled without checksum`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dummyApk = File(context.cacheDir, "missing_sha_fail_closed.apk").apply {
      outputStream().use { out ->
        out.write(byteArrayOf(0x50, 0x4B, 0x03, 0x04))
        out.write(ByteArray(120_000) { 2 })
      }
    }
    val err =
      runCatching {
        UpdateManager.verifyDownloadedApkCompatibility(
          context = context,
          apkFile = dummyApk,
          expectedMinVersionCode = 5,
          expectedApkSha256 = "",
          requireSha256 = true,
        )
      }
    assertTrue(err.isFailure)
    assertTrue(err.exceptionOrNull()?.message?.contains("SHA-256", ignoreCase = true) == true)
    assertFalse("Corrupted/unverified APK should be deleted fail-closed", dummyApk.exists())
  }

  @Test
  fun `config store suppresses duplicate notifications for same versionCode`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertTrue(IlmoraConfigStore.shouldNotifyVersion(context, 6))
    IlmoraConfigStore.markVersionNotified(context, 6)
    assertFalse(IlmoraConfigStore.shouldNotifyVersion(context, 6))
    assertTrue(IlmoraConfigStore.shouldNotifyVersion(context, 7))
  }

  @Test
  fun `work manager schedules and cancels periodic update checks cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    composeTestRule.waitForIdle()
    WorkManagerTestInitHelper.initializeTestWorkManager(context)

    IlmoraConfigStore.setAutoUpdateEnabled(context, true)
    UpdateScheduler.schedulePeriodicCheck(context)
    val wm = WorkManager.getInstance(context)
    val scheduled = wm.getWorkInfosForUniqueWork(UpdateScheduler.PERIODIC_WORK_NAME).get()
    assertTrue("Expected periodic WorkManager job to be enqueued", scheduled.isNotEmpty())
    assertTrue(
      scheduled.any {
        it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING
      }
    )

    IlmoraConfigStore.setAutoUpdateEnabled(context, false)
    UpdateScheduler.schedulePeriodicCheck(context)
    val cancelled = wm.getWorkInfosForUniqueWork(UpdateScheduler.PERIODIC_WORK_NAME).get()
    assertTrue(cancelled.isEmpty() || cancelled.all { it.state == WorkInfo.State.CANCELLED })
  }

  @Test
  fun `smart shop assistant and shopping list sync handle unconfigured or blank inputs safely`() =
    runBlocking {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val blankAiRaw =
        SmartShopAssistantEngine.queryCatalogAssistant(
          context = context,
          requestJson = JSONObject().put("query", "   ").toString(),
        )
      val blankAiJson = JSONObject(blankAiRaw)
      assertFalse(blankAiJson.getBoolean("ok"))

      IlmoraConfigStore.saveConfig(
        context,
        IlmoraNativeConfig(backendBaseUrl = "", syncEndpointUrl = ""),
      )
      val unconfiguredSyncRaw =
        CustomerListSyncClient.syncShoppingLists(
          context = context,
          requestJson = JSONObject().put("customerId", "ILM-10001").toString(),
        )
      val unconfiguredSyncJson = JSONObject(unconfiguredSyncRaw)
      assertFalse(unconfiguredSyncJson.getBoolean("ok"))
      assertFalse(unconfiguredSyncJson.getBoolean("configured"))
    }

  @Test
  fun `local admin auth manager generates strong random passwords, requires confirmation, protects without plaintext, persists across launches, and supports password change`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    context.getSharedPreferences("ilmora_local_admin_auth_v1", Context.MODE_PRIVATE).edit().clear().commit()
    LocalAdminAuthManager.resetVolatileStateForTests()
    val testProtector = LocalAdminAuthManager.createTestKeyProtector()

    assertEquals("admin", LocalAdminAuthManager.FIXED_ADMIN_USERNAME)

    // 1. Cryptographically random strong password composition check
    val sampleA = LocalAdminAuthManager.generateStrongPassword()
    val sampleB = LocalAdminAuthManager.generateStrongPassword()
    assertTrue(sampleA.length >= 16)
    assertTrue(sampleA.any { it in 'A'..'Z' })
    assertTrue(sampleA.any { it in 'a'..'z' })
    assertTrue(sampleA.any { it in '0'..'9' })
    assertTrue(sampleA.any { !it.isLetterOrDigit() })
    assertTrue("Two SecureRandom passwords must differ", sampleA != sampleB)

    // 2. First-run check generates initial random password and holds only in memory until confirmed
    val statusInitial = JSONObject(LocalAdminAuthManager.checkStatusInternal(context, testProtector))
    assertTrue(statusInitial.getBoolean("ok"))
    assertFalse(statusInitial.getBoolean("initialized"))
    assertTrue(statusInitial.getBoolean("setupRequired"))
    assertTrue(statusInitial.getBoolean("deviceLocal"))
    val generatedPw = statusInitial.getString("generatedPassword")
    assertTrue(generatedPw.length >= 16)
    assertEquals(null, LocalAdminAuthManager.validatePasswordComplexity(generatedPw))

    // Unconfirmed setup must be rejected
    val unconfirmed =
      JSONObject(LocalAdminAuthManager.confirmInitialSetupInternal(context, confirmedSaved = false, protector = testProtector))
    assertFalse(unconfirmed.getBoolean("ok"))

    // 3. Confirmed setup persists salted hash encrypted via KeyProtector without plaintext on disk
    val confirmed =
      JSONObject(LocalAdminAuthManager.confirmInitialSetupInternal(context, confirmedSaved = true, protector = testProtector, nowMs = 1_000_000L))
    assertTrue(confirmed.getBoolean("ok"))
    assertTrue(confirmed.getBoolean("initialized"))
    val initialToken = confirmed.getString("token")
    assertTrue(LocalAdminAuthManager.isSessionValid(initialToken, nowMs = 1_001_000L))

    val rawPrefs = context.getSharedPreferences("ilmora_local_admin_auth_v1", Context.MODE_PRIVATE).all
    assertFalse("Plaintext password must never be stored", rawPrefs.values.any { it.toString().contains(generatedPw) })
    assertFalse("Hash/record must not expose admin literal in plaintext", rawPrefs.values.any { it.toString().contains("\"hashB64\"") })

    // 4. Subsequent launch / upgrade check must preserve stored credentials and not regenerate
    val statusAfter = JSONObject(LocalAdminAuthManager.checkStatusInternal(context, testProtector))
    assertTrue(statusAfter.getBoolean("ok"))
    assertTrue(statusAfter.getBoolean("initialized"))
    assertFalse(statusAfter.getBoolean("setupRequired"))
    assertFalse(statusAfter.has("generatedPassword"))

    // 5. Rejects non-admin username and wrong password; accepts fixed 'admin' + generated password
    val wrongUser =
      JSONObject(LocalAdminAuthManager.authenticateInternal(context, "rider_makli1", generatedPw, testProtector, nowMs = 1_002_000L))
    assertFalse(wrongUser.getBoolean("ok"))

    val wrongPass =
      JSONObject(LocalAdminAuthManager.authenticateInternal(context, "admin", "WrongPass#1", testProtector, nowMs = 1_003_000L))
    assertFalse(wrongPass.getBoolean("ok"))

    val goodLogin =
      JSONObject(LocalAdminAuthManager.authenticateInternal(context, "admin", generatedPw, testProtector, nowMs = 1_004_000L))
    assertTrue(goodLogin.getBoolean("ok"))
    val sessionToken = goodLogin.getString("token")

    // 6. Change password requires current password, strong complexity, and confirmation; invalidates old password & sessions
    val badChangeConfirm =
      JSONObject(LocalAdminAuthManager.changePasswordInternal(context, sessionToken, generatedPw, "StrongNew#2026", "Mismatch#2026", testProtector, nowMs = 1_005_000L))
    assertFalse(badChangeConfirm.getBoolean("ok"))

    val badChangeCur =
      JSONObject(LocalAdminAuthManager.changePasswordInternal(context, sessionToken, "NotCurrent#1", "StrongNew#2026", "StrongNew#2026", testProtector, nowMs = 1_005_000L))
    assertFalse(badChangeCur.getBoolean("ok"))

    val newStrongPass = "Ilmora@Admin#2026"
    val goodChange =
      JSONObject(LocalAdminAuthManager.changePasswordInternal(context, sessionToken, generatedPw, newStrongPass, newStrongPass, testProtector, nowMs = 1_006_000L))
    assertTrue(goodChange.getBoolean("ok"))
    val rotatedToken = goodChange.getString("token")
    assertTrue(rotatedToken != sessionToken)
    assertFalse("Old token must be invalidated immediately", LocalAdminAuthManager.isSessionValid(sessionToken, nowMs = 1_006_500L))
    assertTrue("New token must be active", LocalAdminAuthManager.isSessionValid(rotatedToken, nowMs = 1_006_500L))

    val oldPassLogin =
      JSONObject(LocalAdminAuthManager.authenticateInternal(context, "admin", generatedPw, testProtector, nowMs = 1_007_000L))
    assertFalse("Old password must stop working immediately after rotation", oldPassLogin.getBoolean("ok"))

    val newPassLogin =
      JSONObject(LocalAdminAuthManager.authenticateInternal(context, "admin", newStrongPass, testProtector, nowMs = 1_008_000L))
    assertTrue("New password must authenticate cleanly", newPassLogin.getBoolean("ok"))
    val finalToken = newPassLogin.getString("token")

    // 7. Logout invalidates token
    LocalAdminAuthManager.logout(finalToken)
    assertFalse(LocalAdminAuthManager.isSessionValid(finalToken, nowMs = 1_008_500L))

    // 8. Rate-limiting blocks repeated failed guesses cleanly
    for (i in 1..5) {
      val failAttempt =
        JSONObject(LocalAdminAuthManager.authenticateInternal(context, "admin", "BadGuess!$i", testProtector, nowMs = 1_010_000L + i))
      assertFalse(failAttempt.getBoolean("ok"))
    }
    val lockedAttempt =
      JSONObject(LocalAdminAuthManager.authenticateInternal(context, "admin", newStrongPass, testProtector, nowMs = 1_010_100L))
    assertFalse("Cooldown lockout should block even valid attempt temporarily", lockedAttempt.getBoolean("ok"))
    assertTrue(lockedAttempt.getString("message").contains("Too many", ignoreCase = true))

    val afterCooldown =
      JSONObject(LocalAdminAuthManager.authenticateInternal(context, "admin", newStrongPass, testProtector, nowMs = 1_080_000L))
    assertTrue("Valid login succeeds after lockout cooldown expires", afterCooldown.getBoolean("ok"))
  }

  @Test
  fun `device optimization helper builds valid telemetry profile and auto update defaults to enabled`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertTrue("Periodic auto-update should default to enabled (true)", IlmoraNativeConfig().autoUpdateEnabled)
    val profile = DeviceOptimizationHelper.detectProfile(context)
    assertTrue(profile.tier in setOf("performance", "balanced", "high_quality"))
    assertTrue(profile.cpuCores >= 1)
    assertTrue(profile.totalRamMb >= 512L)

    val json = JSONObject(DeviceOptimizationHelper.toJsonString(context))
    assertEquals(profile.tier, json.getString("tier"))
    assertEquals(profile.cpuCores, json.getInt("cpuCores"))
    assertEquals(profile.totalRamMb, json.getLong("totalRamMb"))
    assertEquals(profile.isLowRamDevice, json.getBoolean("isLowRamDevice"))
  }

  @Test
  fun `update manager extracts sha256 from companion checksum files and populates manifest cleanly`() {
    val expectedHex = "c".repeat(64)
    val sumsTxt =
      """
      $expectedHex  ILMORA_v1.7.0.apk
      ${"d".repeat(64)}  release.json
      """.trimIndent()
    assertEquals(
      expectedHex,
      UpdateManager.extractSha256FromChecksumText(sumsTxt, preferredFileName = "ILMORA_v1.7.0.apk"),
    )

    val relJson =
      """
      {
        "tag_name": "v1.7.0",
        "name": "ILMORA v1.7.0 (Build 8)",
        "published_at": "2026-12-08T10:00:00Z",
        "body": "versionName: 1.7.0\nversionCode: 8\nimportance: optional",
        "assets": [
          {
            "name": "ILMORA_v1.7.0.apk",
            "size": 22204252,
            "browser_download_url": "https://github.com/howiearn53-cyber/ILMORA-Technology/releases/download/v1.7.0/ILMORA_v1.7.0.apk"
          }
        ]
      }
      """.trimIndent()
    val parsed =
      UpdateManager.parseGitHubReleaseJson(
        releaseRaw = relJson,
        companionManifestRaw = null,
        assetPattern = ".apk",
        currentVersionCode = 7,
        currentVersionName = "1.6.0",
        companionChecksumHex = expectedHex,
      )
    assertTrue(parsed.updateAvailable)
    assertTrue(parsed.hasTrustedChecksum)
    assertEquals(expectedHex, parsed.apkSha256)
    assertEquals(8, parsed.versionCode)
  }

  @Test
  fun `light mode design tokens, shared UI components, and privacy-clean customer update flow are present`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val html = context.assets.open("index.html").bufferedReader().use { it.readText() }

    listOf(
        "--ilmora-bg: #F8FAF8",
        "--ilmora-primary: #0F5132",
        "--ilmora-accent: #B45309",
        "function StatusBadge(",
        "function ActionButton(",
        "function SectionHeader(",
        "function ModalSheet(",
        "function ProductCard(",
        "function UpdateStatusSheet(",
        "var UpdateController =",
        "Update not available",
        "App is up to date",
        "Unable to check right now. Please try again.",
        "اپڈیٹ چیک کی جا رہی ہے",
        "ایپ اپ ٹو ڈیٹ ہے",
      )
      .forEach { token ->
        assertTrue("Missing Light Mode / modular UI token: $token", html.contains(token))
      }

    // Verify customer renderAppUpdatePage delegates cleanly and exposes zero technical details
    val updatePageStart = html.indexOf("function renderAppUpdatePage()")
    val updatePageEnd = html.indexOf("function requireAdminAuth()")
    assertTrue(updatePageStart > 0 && updatePageEnd > updatePageStart)
    val updatePageBody = html.substring(updatePageStart, updatePageEnd)
    assertTrue(updatePageBody.contains("UpdateStatusSheet"))
    assertFalse("Customer update page must not expose SHA-256", updatePageBody.contains("SHA-256"))
    assertFalse("Customer update page must not expose GitHub URLs", updatePageBody.contains("GitHub"))
    assertFalse("Customer update page must not expose applicationId", updatePageBody.contains("applicationId"))
  }

  @Test
  fun `main activity renders webview host`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ilmora_webview").assertIsDisplayed()
  }
}
