# 本地设备工具

- `TakePhotoTool.kt`：将前台相机拍摄封装为工具，返回拍摄信息和原图引用，不单独分析图像。

- `CurrentLocationTool.kt`：定义一次性手机定位工具及可替换的数据源，向 Agent 返回经纬度、精度和时间。
- 定位来源和转换见 [location](../../../location/readme.md)。工具返回可直接给高德使用的坐标，打车或导航传 trip=true。
- `CurrentTimeTool.kt`：读取手机当前本地时间，一次返回年月日、星期和时分秒。

LocalTool.kt 将本地操作包装为带参数校验的文本工具，供联系人和地点共用。
