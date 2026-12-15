# map_show

前台常驻工具，action 决定操作。

- here 重新定位。places 标注 1 至 10 个地点，按参数顺序编号。
- drive、walk 用两个地点规划路线，返回距离和时间。高德 SDK 需要 Android Key 和首次授权。
- focus 传从 1 开始的 number。fit 全览，zoom_in、zoom_out 缩放，east、west、north、south 平移。

地点型操作的 places 是对象数组，每项包括 name 和高德坐标 location（经度,纬度）。地点查询本身不改变界面，只有显式展示时才会打开地图。
