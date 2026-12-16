# 上下文测试

ContextAssemblerTest 验证消息、工具、图片与主动提醒的请求视图。ContextTokenEstimatorTest 和 ModelContextPolicyTest 验证用量估算与历史卸载。

ContextAssemblerTest.kt 验证主动提醒关闭工具，定时任务仍能使用工具。

PlaceContextTest.kt 验证置顶快照随请求变更、增量修改和高德坐标顺序。

ContactContextTest.kt 验证置顶资料的可见范围、联系方式和地点关联的增量更新。
