package com.zhangti.utalk.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.*
import android.os.*
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withTimeoutOrNull

fun interface LocationPermissionGate {
    suspend fun ensureGranted(): Boolean
}

class AndroidCurrentLocationSource(
    private val context: Context,
    private val permissionGate: LocationPermissionGate,
    private val timeoutMillis: Long = 5_000,
) : CurrentLocationSource {
    override suspend fun read() = best(timeoutMillis)
    override suspend fun readForTrip() = best(10_000)

    private suspend fun best(timeout: Long): DeviceLocation {
        check(permissionGate.ensureGranted()) { "未授予手机定位权限" }
        var candidate: DeviceLocation? = null
        withTimeoutOrNull(timeout) {
            listen().first {
                candidate = it
                it.accuracyMeters <= 10 && System.currentTimeMillis() - it.timestampMillis <= 3000
            }
        }
        return candidate ?: error("定位超时，请检查 GPS 或网络定位后重试")
    }

    /** 单次工具和前台地图共用。取消收集时同步解除所有来源的监听。 */
    fun updates(): Flow<DeviceLocation> = flow {
        check(permissionGate.ensureGranted()) { "未授予手机定位权限" }
        emitAll(listen())
    }

    private fun listen(): Flow<DeviceLocation> = callbackFlow {
        val manager = context.getSystemService(LocationManager::class.java)
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val providers = buildList {
            if (fine) add(LocationManager.GPS_PROVIDER)
            if (Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                val age = (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000
                if (age !in 0..10_000L || !location.hasAccuracy() || location.accuracy <= 0) return
                trySend(DeviceLocation(location.latitude, location.longitude, location.accuracy,
                    location.provider ?: "unknown", location.time,
                    location.bearing.takeIf {
                        location.hasBearing() && location.hasBearingAccuracy() &&
                            location.bearingAccuracyDegrees in 0f..25f && location.speed >= 2f
                    }))
            }
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
            @Deprecated("Android Q")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        }
        var active = false
        try {
            for (provider in providers) {
                try {
                    if (!manager.isProviderEnabled(provider)) continue
                    if (Build.VERSION.SDK_INT >= 31) {
                        val request = LocationRequest.Builder(1000)
                            .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build()
                        manager.requestLocationUpdates(provider, request, context.mainExecutor, listener)
                    } else manager.requestLocationUpdates(provider, 1000L, 0f, listener, Looper.getMainLooper())
                    active = true
                } catch (_: IllegalArgumentException) {
                    // 部分系统声明了融合定位，但不允许直接订阅。
                } catch (_: SecurityException) {
                    // 继续尝试其余已授权来源。
                }
            }
            check(active) { "请检查手机定位权限和定位开关" }
            awaitClose()
        } finally {
            manager.removeUpdates(listener)
        }
    }.runningFold(null as DeviceLocation?) { previous, fix -> preferredFix(previous, fix) }
        .filterNotNull().distinctUntilChanged()
}
