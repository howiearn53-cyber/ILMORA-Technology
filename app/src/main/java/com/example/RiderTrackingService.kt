package com.example

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object RiderTrackingBus {
  private val _latestPing = MutableStateFlow<RiderLivePing?>(null)
  val latestPing: StateFlow<RiderLivePing?> = _latestPing.asStateFlow()

  fun publish(ping: RiderLivePing?) {
    _latestPing.value = ping
  }
}

class RiderTrackingService : Service() {
  private var fusedClient: FusedLocationProviderClient? = null
  private var fusedCallback: LocationCallback? = null
  private var fallbackManager: LocationManager? = null
  private var fallbackListener: LocationListener? = null
  private var activeRiderUsername: String = ""
  private var activeRiderName: String = ""

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val action = intent?.action ?: ACTION_START
    if (action == ACTION_STOP) {
      stopTrackingAndSelf()
      return START_NOT_STICKY
    }

    activeRiderUsername = intent?.getStringExtra(EXTRA_RIDER_USERNAME).orEmpty()
    activeRiderName = intent?.getStringExtra(EXTRA_RIDER_NAME).orEmpty().ifBlank { activeRiderUsername }
    if (activeRiderUsername.isBlank()) {
      stopSelf()
      return START_NOT_STICKY
    }

    if (!LocationHelper.hasLocationPermission(this) || !LocationHelper.isLocationEnabled(this)) {
      IlmoraConfigStore.setRiderOffDuty(this, activeRiderUsername)
      stopSelf()
      return START_NOT_STICKY
    }

    ensureNotificationChannel()
    startForeground(NOTIFICATION_ID, buildNotification())
    startLocationUpdates()
    return START_STICKY
  }

  private fun ensureNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          getString(R.string.rider_tracking_channel_name),
          NotificationManager.IMPORTANCE_LOW,
        )
      nm.createNotificationChannel(channel)
    }
  }

  private fun buildNotification(): Notification {
    val openIntent =
      Intent(this, MainActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
      }
    val pendingIntent =
      PendingIntent.getActivity(
        this,
        101,
        openIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(getString(R.string.rider_tracking_notif_title))
      .setContentText(getString(R.string.rider_tracking_notif_body))
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setContentIntent(pendingIntent)
      .build()
  }

  @SuppressLint("MissingPermission")
  private fun startLocationUpdates() {
    stopLocationUpdates()
    val client = LocationServices.getFusedLocationProviderClient(this)
    fusedClient = client

    val cb =
      object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
          val loc = result.lastLocation ?: return
          handleLocation(loc)
        }
      }
    fusedCallback = cb

    val req =
      LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 15_000L)
        .setMinUpdateIntervalMillis(8_000L)
        .setMinUpdateDistanceMeters(5f)
        .build()

    try {
      client.requestLocationUpdates(req, cb, Looper.getMainLooper()).addOnFailureListener {
        startFallbackManagerUpdates()
      }
    } catch (_: Exception) {
      startFallbackManagerUpdates()
    }
  }

  @SuppressLint("MissingPermission")
  private fun startFallbackManagerUpdates() {
    val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
    fallbackManager = lm
    val listener = LocationListener { loc -> handleLocation(loc) }
    fallbackListener = listener
    val provider =
      when {
        lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
        lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
        else -> null
      } ?: return
    runCatching {
      lm.requestLocationUpdates(provider, 15_000L, 5f, listener, Looper.getMainLooper())
    }.onFailure { err ->
      android.util.Log.w("RiderTrackingService", "Fallback location provider unavailable: ${err.message}")
    }
  }

  private fun handleLocation(location: Location) {
    if (!LocationHelper.isFreshLocation(location)) return
    val ping =
      RiderLivePing(
        riderUsername = activeRiderUsername,
        riderName = activeRiderName,
        lat = location.latitude,
        lng = location.longitude,
        accuracyMeters = location.accuracy,
        updatedAtIso = LocationHelper.formatIsoNow(),
        onDuty = true,
      )
    IlmoraConfigStore.saveRiderLivePing(this, ping)
    RiderTrackingBus.publish(ping)
  }

  private fun stopLocationUpdates() {
    val cb = fusedCallback
    if (cb != null) {
      fusedClient?.removeLocationUpdates(cb)
      fusedCallback = null
    }
    val fl = fallbackListener
    if (fl != null) {
      fallbackManager?.removeUpdates(fl)
      fallbackListener = null
    }
  }

  private fun stopTrackingAndSelf() {
    stopLocationUpdates()
    if (activeRiderUsername.isNotBlank()) {
      IlmoraConfigStore.setRiderOffDuty(this, activeRiderUsername)
    }
    activeTrackedRider = null
    RiderTrackingBus.publish(null)
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  override fun onDestroy() {
    stopLocationUpdates()
    activeTrackedRider = null
    super.onDestroy()
  }

  companion object {
    private const val CHANNEL_ID = "ilmora_rider_tracking"
    private const val NOTIFICATION_ID = 4201
    const val ACTION_START = "com.example.action.START_RIDER_TRACKING"
    const val ACTION_STOP = "com.example.action.STOP_RIDER_TRACKING"
    const val EXTRA_RIDER_USERNAME = "extra_rider_username"
    const val EXTRA_RIDER_NAME = "extra_rider_name"

    @Volatile
    private var activeTrackedRider: String? = null

    fun start(context: Context, riderUsername: String, riderName: String) {
      val normalized = riderUsername.trim()
      if (normalized.isBlank()) return
      if (activeTrackedRider == normalized && IlmoraConfigStore.isRiderOnDuty(context)) {
        return
      }
      activeTrackedRider = normalized
      val intent =
        Intent(context, RiderTrackingService::class.java).apply {
          action = ACTION_START
          putExtra(EXTRA_RIDER_USERNAME, normalized)
          putExtra(EXTRA_RIDER_NAME, riderName)
        }
      ContextCompat.startForegroundService(context, intent)
    }

    fun stop(context: Context, riderUsername: String) {
      activeTrackedRider = null
      IlmoraConfigStore.setRiderOffDuty(context, riderUsername)
      val intent =
        Intent(context, RiderTrackingService::class.java).apply {
          action = ACTION_STOP
          putExtra(EXTRA_RIDER_USERNAME, riderUsername)
        }
      runCatching { context.startService(intent) }
        .onFailure { err ->
          android.util.Log.d("RiderTrackingService", "Service stop skipped/not running: ${err.message}")
        }
    }
  }
}
