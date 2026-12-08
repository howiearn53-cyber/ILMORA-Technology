package com.example

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.IOException
import java.util.concurrent.TimeUnit

class UpdateCheckWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    val cfg = IlmoraConfigStore.loadConfig(applicationContext)
    if (!cfg.autoUpdateEnabled || !IlmoraConfigStore.isUpdateSourceConfigured(cfg)) {
      return Result.success()
    }
    if (!ConnectivityObserver(applicationContext).isCurrentlyOnline()) {
      return Result.retry()
    }
    if (!IlmoraConfigStore.shouldRunAutoUpdateCheck(applicationContext)) {
      return Result.success()
    }

    val checkResult = UpdateManager.checkForUpdates(applicationContext, cfg)
    return checkResult.fold(
      onSuccess = { manifest ->
        if (manifest.updateAvailable) {
          val suppressed =
            IlmoraConfigStore.isReminderSuppressed(applicationContext, manifest.versionCode)
          if (manifest.mandatory || !suppressed) {
            UpdateNotificationHelper.showUpdateAvailableNotification(applicationContext, manifest)
          }
        }
        Result.success()
      },
      onFailure = { err ->
        if (err is IOException && runAttemptCount < 3) Result.retry() else Result.success()
      },
    )
  }
}

object UpdateScheduler {
  const val PERIODIC_WORK_NAME = "ilmora_periodic_update_check"

  fun cancelPeriodicCheck(context: Context) {
    val wm = runCatching { WorkManager.getInstance(context.applicationContext) }.getOrNull() ?: return
    wm.cancelUniqueWork(PERIODIC_WORK_NAME)
  }

  fun schedulePeriodicCheck(context: Context) {
    val cfg = IlmoraConfigStore.loadConfig(context)
    val wm = runCatching { WorkManager.getInstance(context.applicationContext) }.getOrNull() ?: return
    if (!cfg.autoUpdateEnabled) {
      wm.cancelUniqueWork(PERIODIC_WORK_NAME)
      return
    }
    val constraints =
      Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true)
        .build()

    val request =
      PeriodicWorkRequestBuilder<UpdateCheckWorker>(12, TimeUnit.HOURS)
        .setConstraints(constraints)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
        .build()

    wm.enqueueUniquePeriodicWork(
      PERIODIC_WORK_NAME,
      ExistingPeriodicWorkPolicy.KEEP,
      request,
    )
  }
}
