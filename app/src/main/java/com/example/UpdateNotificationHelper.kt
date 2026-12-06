package com.example

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

object UpdateNotificationHelper {
  const val CHANNEL_ID = "ilmora_app_updates"
  const val NOTIFICATION_ID = 4301
  const val EXTRA_OPEN_UPDATE_CHECK = "extra_open_update_check"

  fun ensureChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
      val existing = nm.getNotificationChannel(CHANNEL_ID)
      if (existing == null) {
        val channel =
          NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.update_notif_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
          ).apply {
            description = context.getString(R.string.update_notif_channel_desc)
          }
        nm.createNotificationChannel(channel)
      }
    }
  }

  fun canPostNotifications(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    } else {
      NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
  }

  fun showUpdateAvailableNotification(context: Context, manifest: RemoteVersionManifest): Boolean {
    if (!manifest.updateAvailable || manifest.versionCode <= 0) return false
    if (!IlmoraConfigStore.shouldNotifyVersion(context, manifest.versionCode)) return false

    ensureChannel(context)
    if (!canPostNotifications(context)) return false

    val intent =
      Intent(context, MainActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        putExtra(EXTRA_OPEN_UPDATE_CHECK, true)
      }
    val pendingIntent =
      PendingIntent.getActivity(
        context,
        NOTIFICATION_ID,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val title =
      when {
        manifest.mandatory -> "ILMORA Required Update (v${manifest.versionName})"
        manifest.importance == UpdateImportance.IMPORTANT ->
          "ILMORA Update Available (v${manifest.versionName})"
        else -> "ILMORA v${manifest.versionName} Available"
      }
    val bodyText =
      if (manifest.mandatory) {
        "Installed version is no longer supported. Tap to update ILMORA safely."
      } else {
        manifest.releaseNotes.lineSequence().firstOrNull { it.isNotBlank() }?.take(120)
          ?: "A new verified ILMORA release (Build ${manifest.versionCode}) is ready to install."
      }

    val notification =
      NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.mipmap.ic_launcher)
        .setContentTitle(title)
        .setContentText(bodyText)
        .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
        .setPriority(
          if (manifest.mandatory) NotificationCompat.PRIORITY_HIGH
          else NotificationCompat.PRIORITY_DEFAULT
        )
        .setAutoCancel(!manifest.mandatory)
        .setOnlyAlertOnce(true)
        .setContentIntent(pendingIntent)
        .build()

    return runCatching {
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        IlmoraConfigStore.markVersionNotified(context, manifest.versionCode)
        true
      }
      .getOrDefault(false)
  }
}
