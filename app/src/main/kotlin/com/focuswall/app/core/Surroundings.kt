package com.focuswall.app.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import com.focuswall.engine.GeoPoint
import com.focuswall.engine.MINUTE
import com.focuswall.engine.WifiState
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Wi-Fi name and location. Each is observed only while an enabled schedule needs it. Nothing is stored. */
@Singleton
class Surroundings @Inject constructor(@ApplicationContext private val context: Context) {
    @Volatile var wifi: WifiState = WifiState.Unknown
        private set
    @Volatile var location: GeoPoint? = null
        private set

    private var wifiCallback: ConnectivityManager.NetworkCallback? = null
    private var locationListener: LocationListener? = null

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun isCharging(): Boolean {
        val status = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        return (status?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    }

    @Synchronized
    fun observe(needWifi: Boolean, needLocation: Boolean) {
        val wifiAllowed = needWifi && granted(Manifest.permission.ACCESS_FINE_LOCATION)
        if (wifiAllowed && wifiCallback == null) startWifi() else if (!wifiAllowed && wifiCallback != null) stopWifi()
        val locationAllowed = needLocation && granted(Manifest.permission.ACCESS_FINE_LOCATION)
        if (locationAllowed && locationListener == null) startLocation()
        if (!locationAllowed && locationListener != null) stopLocation()
    }

    private fun startWifi() {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val callback = if (Build.VERSION.SDK_INT >= 31) {
            object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    wifi = state((caps.transportInfo as? WifiInfo)?.ssid)
                }
                override fun onLost(network: Network) { wifi = WifiState.Disconnected }
            }
        } else {
            object : ConnectivityManager.NetworkCallback() {
                @Suppress("DEPRECATION")
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    wifi = state(context.applicationContext.getSystemService(WifiManager::class.java).connectionInfo?.ssid)
                }
                override fun onLost(network: Network) { wifi = WifiState.Disconnected }
            }
        }
        wifi = WifiState.Disconnected
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        runCatching { manager.registerNetworkCallback(request, callback) }.onSuccess { wifiCallback = callback }
            .onFailure { wifi = WifiState.Unknown }
    }

    private fun stopWifi() {
        wifiCallback?.let { runCatching { context.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } }
        wifiCallback = null
        wifi = WifiState.Unknown
    }

    private fun state(ssid: String?): WifiState {
        val name = ssid?.removeSurrounding("\"")
        return if (name.isNullOrEmpty() || name == "<unknown ssid>") WifiState.Unknown else WifiState.Connected(name)
    }

    @SuppressLint("MissingPermission")
    private fun startLocation() {
        val manager = context.getSystemService(LocationManager::class.java)
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                this@Surroundings.location = GeoPoint(location.latitude, location.longitude)
            }
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
            @Deprecated("Required before Android 11")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }
        locationListener = listener
        for ((provider, interval) in providers(manager)) {
            runCatching {
                manager.requestLocationUpdates(provider, interval, 30f, listener, Looper.getMainLooper())
                manager.getLastKnownLocation(provider)?.let(listener::onLocationChanged)
            }
        }
    }

    private fun providers(manager: LocationManager): List<Pair<String, Long>> {
        val all = manager.allProviders
        return when {
            Build.VERSION.SDK_INT >= 31 && LocationManager.FUSED_PROVIDER in all -> listOf(LocationManager.FUSED_PROVIDER to MINUTE)
            LocationManager.NETWORK_PROVIDER in all ->
                listOf(LocationManager.NETWORK_PROVIDER to MINUTE, LocationManager.PASSIVE_PROVIDER to MINUTE)
            else -> listOf(LocationManager.GPS_PROVIDER to 5 * MINUTE)
        }
    }

    private fun stopLocation() {
        locationListener?.let { context.getSystemService(LocationManager::class.java).removeUpdates(it) }
        locationListener = null
        location = null
    }

    /** One fresh position for the "use my current location" button. */
    @SuppressLint("MissingPermission")
    fun requestCurrent(onResult: (GeoPoint?) -> Unit) {
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION)) return onResult(null)
        val manager = context.getSystemService(LocationManager::class.java)
        val provider = providers(manager).map { it.first }.plus(LocationManager.GPS_PROVIDER)
            .firstOrNull { it != LocationManager.PASSIVE_PROVIDER && manager.isProviderEnabled(it) } ?: return onResult(null)
        val last = manager.getLastKnownLocation(provider)
        fun deliver(l: Location?) = onResult((l ?: last)?.let { GeoPoint(it.latitude, it.longitude) })
        if (Build.VERSION.SDK_INT >= 30) {
            manager.getCurrentLocation(provider, null, context.mainExecutor) { deliver(it) }
        } else {
            @Suppress("DEPRECATION")
            manager.requestSingleUpdate(provider, object : LocationListener {
                override fun onLocationChanged(location: Location) = deliver(location)
                override fun onProviderEnabled(provider: String) = Unit
                override fun onProviderDisabled(provider: String) = Unit
                @Deprecated("Required before Android 11")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
            }, Looper.getMainLooper())
        }
    }

    fun currentSsid(): String? = (wifi as? WifiState.Connected)?.ssid
}
