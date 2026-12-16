# 高德地图

- TripMap.kt 用 TextureMapView 画标记、精度圈和折线，支持自动取景、手动缩放与镜头控制。小图点开，大图可交互。
- RoutePlanner.kt 使用已授权的 Android SDK 查询驾车或步行路线。只把距离和时间交给模型，查询失败不画直线代替。

amap_android 绑定包名和签名，区别于 MCP 的 amap。首次启用先展示合包隐私说明。Release 不内置 Key。

- ViewportController.kt 控制接驾视野。手机位移不足 5 米沿用上一显示点，关键点进入边缘 15% 时重新取景。跨度持续 10 秒缩到原来的 55% 以下才放大，两次自动取景至少间隔 5 秒。
- VehicleIcon.kt 绘制车辆。方向可信时俯视车头指向行驶方向，其他时候使用正面车标。
- TripMap.kt 的 FIT 用于独立地图，SMART_FIT 用于接驾和行程全览。FOLLOW 以指定标记为中心，手动拖动进入 MANUAL，点看全图或全程恢复。

PlaceSearch.kt 使用高德 SDK 搜索候选地点，与路线共用授权检查。TripMap.kt 的 pickCenter 回调在用户确认后读取地图中心。
