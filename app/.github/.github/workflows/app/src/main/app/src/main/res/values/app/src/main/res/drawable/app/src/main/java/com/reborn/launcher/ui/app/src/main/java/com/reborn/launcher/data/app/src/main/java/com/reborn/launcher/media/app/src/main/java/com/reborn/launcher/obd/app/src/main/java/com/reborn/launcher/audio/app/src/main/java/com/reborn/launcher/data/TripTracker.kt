package com.reborn.launcher.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class TripState(
    val startedAt: Long = SystemClock.elapsedRealtime(),
    val distanceMeters: Float = 0f,
    val speedKmh: Int? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val outsideTempC: Double? = null
)

object TripTracker {
    private val mutableState = MutableStateFlow(TripState())
    val state = mutableState.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var ticker: Job? = null
    private var previous: Location? = null
    private var lastFixAt = 0L

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) = accept(location)
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    fun resetTrip() {
        previous = null
        mutableState.update {
            it.copy(startedAt = SystemClock.elapsedRealtime(), distanceMeters = 0f, speedKmh = null)
        }
    }

    @SuppressLint("MissingPermission")
    fun start(context: Context) {
        if (ticker?.isActive == true) return
        val app = context.applicationContext
        if (app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val manager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).forEach { provider ->
            runCatching {
                manager.getLastKnownLocation(provider)?.let { last ->
                    mutableState.update { it.copy(latitude = last.latitude, longitude = last.longitude) }
                }
                manager.requestLocationUpdates(provider, 1000L, 0f, listener, Looper.getMainLooper())
            }
        }
        ticker = scope.launch {
            var nextWeatherAt = 0L
            while (true) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastFixAt > 5000) mutableState.update { it.copy(speedKmh = null) }
                val lat = mutableState.value.latitude
                val lon = mutableState.value.longitude
                if (lat != null && lon != null && now >= nextWeatherAt) {
                    val temp = fetchTemperature(lat, lon)
                    mutableState.update { it.copy(outsideTempC = temp) }
                    nextWeatherAt = now + if (temp == null) 60_000 else 900_000
                }
                delay(2000)
            }
        }
    }

    private fun accept(location: Location) {
        val isGps = location.provider == LocationManager.GPS_PROVIDER
        if (!isGps && SystemClock.elapsedRealtime() - lastFixAt < 5000) return
        var added = 0f
        if (isGps) {
            lastFixAt = SystemClock.elapsedRealtime()
            if (location.accuracy <= 30f) {
                val last = previous
                if (last != null && location.speed > 1f) added = last.distanceTo(location)
                previous = location
            }
        }
        mutableState.update {
            it.copy(
                latitude = location.latitude,
                longitude = location.longitude,
                distanceMeters = it.distanceMeters + added,
                speedKmh = if (isGps && location.hasSpeed()) (location.speed * 3.6f).roundToInt() else it.speedKmh
            )
        }
    }

    private suspend fun fetchTemperature(lat: Double, lon: Double): Double? =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = URL(
                    "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m"
                )
                val connection = url.openConnection() as HttpURLConnection
                connection.connectTimeout = 8000
                connection.readTimeout = 8000
                try {
                    val body = connection.inputStream.bufferedReader().use { it.readText() }
                    JSONObject(body).getJSONObject("current").getDouble("temperature_2m")
                } finally {
                    connection.disconnect()
                }
            }.getOrNull()
        }
}
