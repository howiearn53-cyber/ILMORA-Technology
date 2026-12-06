package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

sealed class LocationFixResult {
  data class Success(
    val lat: Double,
    val lng: Double,
    val accuracyMeters: Float,
    val capturedAtIso: String,
  ) : LocationFixResult() {
    fun toJson(): String =
      JSONObject()
        .apply {
          put("ok", true)
          put("lat", lat)
          put("lng", lng)
          put("accuracyMeters", accuracyMeters.toDouble())
          put("capturedAt", capturedAtIso)
        }
        .toString()
  }

  data object LocationDisabled : LocationFixResult() {
    fun toJson(): String =
      JSONObject()
        .apply {
          put("ok", false)
          put("errorCode", "LOCATION_DISABLED")
          put("message", "Please Enable Your Location to Continue.")
        }
        .toString()
  }

  data object PermissionDenied : LocationFixResult() {
    fun toJson(): String =
      JSONObject()
        .apply {
          put("ok", false)
          put("errorCode", "PERMISSION_DENIED")
          put(
            "message",
            "Location permission is required to capture your real GPS delivery coordinates.",
          )
        }
        .toString()
  }

  data class Error(val message: String, val code: String = "UNAVAILABLE") : LocationFixResult() {
    fun toJson(): String =
      JSONObject()
        .apply {
          put("ok", false)
          put("errorCode", code)
          put("message", message)
        }
        .toString()
  }
}

object LocationHelper {
  private const val MAX_STALE_AGE_MS = 60_000L

  fun isLocationEnabled(context: Context): Boolean {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
    return LocationManagerCompat.isLocationEnabled(lm)
  }

  fun hasLocationPermission(context: Context): Boolean {
    val fine =
      ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    val coarse =
      ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    return fine || coarse
  }

  fun openLocationSettings(context: Context) {
    val intent =
      Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    runCatching { context.startActivity(intent) }
  }

  fun formatIsoNow(timeMs: Long = System.currentTimeMillis()): String {
    val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
    sdf.timeZone = TimeZone.getTimeZone("UTC")
    return sdf.format(Date(timeMs))
  }

  fun isFreshLocation(location: Location): Boolean {
    val ageMs =
      if (location.elapsedRealtimeNanos > 0L) {
        (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000L
      } else {
        System.currentTimeMillis() - location.time
      }
    val validCoords =
      location.latitude != 0.0 || location.longitude != 0.0
    return validCoords && ageMs <= MAX_STALE_AGE_MS
  }

  @SuppressLint("MissingPermission")
  fun requestFreshLocation(context: Context, onResult: (LocationFixResult) -> Unit) {
    if (!isLocationEnabled(context)) {
      onResult(LocationFixResult.LocationDisabled)
      return
    }
    if (!hasLocationPermission(context)) {
      onResult(LocationFixResult.PermissionDenied)
      return
    }

    val cts = CancellationTokenSource()
    val mainHandler = Handler(Looper.getMainLooper())
    var completed = false

    fun finishOnce(result: LocationFixResult) {
      mainHandler.post {
        if (!completed) {
          completed = true
          cts.cancel()
          onResult(result)
        }
      }
    }

    val timeoutRunnable = Runnable {
      finishOnce(
        LocationFixResult.Error(
          message = "GPS signal timed out. Please ensure GPS is active outdoors and retry.",
          code = "TIMEOUT",
        )
      )
    }
    mainHandler.postDelayed(timeoutRunnable, 16_000L)

    try {
      val fusedClient = LocationServices.getFusedLocationProviderClient(context)
      val request =
        CurrentLocationRequest.Builder()
          .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
          .setMaxUpdateAgeMillis(MAX_STALE_AGE_MS)
          .setDurationMillis(13_000L)
          .build()

      fusedClient
        .getCurrentLocation(request, cts.token)
        .addOnSuccessListener { location ->
          if (location != null && isFreshLocation(location)) {
            mainHandler.removeCallbacks(timeoutRunnable)
            finishOnce(
              LocationFixResult.Success(
                lat = location.latitude,
                lng = location.longitude,
                accuracyMeters = location.accuracy,
                capturedAtIso = formatIsoNow(),
              )
            )
          } else {
            fallbackToLocationManager(context, mainHandler, timeoutRunnable, ::finishOnce)
          }
        }
        .addOnFailureListener {
          fallbackToLocationManager(context, mainHandler, timeoutRunnable, ::finishOnce)
        }
    } catch (_: Exception) {
      fallbackToLocationManager(context, mainHandler, timeoutRunnable, ::finishOnce)
    }
  }

  @SuppressLint("MissingPermission")
  private fun fallbackToLocationManager(
    context: Context,
    mainHandler: Handler,
    timeoutRunnable: Runnable,
    finishOnce: (LocationFixResult) -> Unit,
  ) {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    if (lm == null || !LocationManagerCompat.isLocationEnabled(lm)) {
      mainHandler.removeCallbacks(timeoutRunnable)
      finishOnce(LocationFixResult.LocationDisabled)
      return
    }

    val provider =
      when {
        lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
        lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
        else -> null
      }

    if (provider == null) {
      mainHandler.removeCallbacks(timeoutRunnable)
      finishOnce(LocationFixResult.LocationDisabled)
      return
    }

    val signal = CancellationSignal()
    try {
      LocationManagerCompat.getCurrentLocation(
        lm,
        provider,
        signal,
        ContextCompat.getMainExecutor(context),
      ) { loc ->
        mainHandler.removeCallbacks(timeoutRunnable)
        if (loc != null && isFreshLocation(loc)) {
          finishOnce(
            LocationFixResult.Success(
              lat = loc.latitude,
              lng = loc.longitude,
              accuracyMeters = loc.accuracy,
              capturedAtIso = formatIsoNow(),
            )
          )
        } else {
          finishOnce(
            LocationFixResult.Error(
              message = "Unable to obtain fresh GPS location. Please enable high-accuracy GPS and try again.",
              code = "UNAVAILABLE",
            )
          )
        }
      }
    } catch (e: Exception) {
      mainHandler.removeCallbacks(timeoutRunnable)
      finishOnce(
        LocationFixResult.Error(
          message = e.localizedMessage ?: "Unable to read GPS location.",
          code = "UNAVAILABLE",
        )
      )
    }
  }
}
