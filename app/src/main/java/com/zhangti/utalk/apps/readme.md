# 内部应用

AgentApp.kt 约定工具包装、可订阅状态和当前模型摘要。首个实现见 didi，入口是 agent/bootstrap/TravelToolEnvironment.kt。
新业务独立实现状态和 UI，把可提醒的事实交给 attention。

[host](host/readme.md) 管理显示状态与工具。业务模块见 [滴滴](didi/readme.md) 和 [独立地图](maps/readme.md)。

[联系人](contacts/readme.md) 展示和编辑个人资料，复用地图收藏。
