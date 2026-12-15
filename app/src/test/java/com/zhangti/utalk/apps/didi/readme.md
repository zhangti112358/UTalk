# 订单回归测试

RideTest.kt 覆盖沙盒文本、结构化订单、司机坐标、接驾阈值及跳过中间状态。运行 ./gradlew :app:testDebugUnitTest --tests '*RideTest'。

RideTest.kt 覆盖起终点、换车清理联系方式及目的地 ETA 与接驾提醒隔离。

RideMapTest.kt 验证上车前后三点与车辆标记的切换，定位缺失时不使用旧司机点。
