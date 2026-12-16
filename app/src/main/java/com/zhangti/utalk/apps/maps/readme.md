# 独立地图

- MapApp.kt 保存会话内最近一次位置、地点、线路与视野。新请求覆盖旧请求，隐藏后可恢复，重启不恢复。
- MapCard.kt 显示编号地点和路线，可切换步行或驾车。地图渲染复用 [map](../../map/readme.md)，和滴滴不共享视野。

查地点本身不会打开卡片。用 map_show 展示已核实的高德坐标，app_display 管理显示状态。

places 负责收藏列表与编辑。MapApp.kt 的 Place 是本次地图标记，持久化地点在 personal/places。
