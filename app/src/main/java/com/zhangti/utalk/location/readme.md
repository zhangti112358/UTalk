# 手机定位

- DeviceLocation.kt 保存原始位置和来源。preferredFix 比较精度与时间，避免总是拿最先返回的网络定位。
- AndroidCurrentLocationSource.kt 并行订阅 GPS、网络和 Android 12+ 的系统融合定位。普通查询最多等 5 秒，出行等 10 秒，近期精度 ≤10 米可提前返回。地图取消订阅就停止定位。
- Coordinates.kt 统一地图坐标。手机原始坐标按 WGS84 处理，国内近似转换为 GCJ-02。订单和高德返回的坐标直接使用，历史元数据保留原始值。

AndroidCurrentLocationSource.kt 仅在速度至少 2 米/秒且方向精度在 25 度内时附带行驶方向。
