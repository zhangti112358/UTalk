package com.zhangti.utalk.location

data class DeviceLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val provider: String,
    val timestampMillis: Long,
    val bearingDegrees: Float? = null,
)

fun interface CurrentLocationSource {
    suspend fun read(): DeviceLocation
    suspend fun readForTrip(): DeviceLocation = read()
}

/** 近期结果每老一秒增加 2 米不确定性，陈旧结果不能一直压住新定位。 */
fun preferredFix(old: DeviceLocation?, next: DeviceLocation): DeviceLocation {
    if (old == null) return next
    val elapsed = next.timestampMillis - old.timestampMillis
    if (elapsed > 10_000) return next
    if (elapsed < -10_000) return old
    return if (next.accuracyMeters <= old.accuracyMeters + elapsed / 500f) next else old
}
