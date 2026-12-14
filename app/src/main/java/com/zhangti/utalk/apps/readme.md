# 内部应用

AgentApp.kt 约定工具包装、可订阅状态和当前模型摘要。首个实现见 didi，入口是 agent/bootstrap/TravelToolEnvironment.kt。
新业务独立实现状态和 UI，把可提醒的事实交给 attention。
