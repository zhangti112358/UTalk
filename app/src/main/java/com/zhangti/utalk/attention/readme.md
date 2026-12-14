# 主动提醒

- Attention.kt 定义观察值、一次性规则和触发内容。提前提醒比较接驾 ETA，跳到已到达时以最新事实为准。
- AttentionService.kt 保存规则、合并同时命中的条件并提供待处理提醒。业务状态变化后重新判断。
- AttentionTools.kt 暴露 attention_create、attention_list、attention_update、attention_cancel。定时提醒按 ID 管理，滴滴同类规则覆盖。
- RideReminderService.kt 为用户订阅的接驾条件维持轮询，后台命中后复用 delivery 的通知和播报。

前台链路为 DidiApp → AttentionService → AgentScheduler → AgentLoop。Debug 历史里查“主动提醒”。常用信息可写“每次打车默认在司机到达前 3 分钟提醒我出门”。

定时提醒从 [trigger](trigger/readme.md) 进入 [delivery](delivery/readme.md)。文字由对话页领取，语音独立于麦克风。创建时由模型选择 action。notify 到点直接读 content，agent 到点把自包含的任务交给主 Agent，再交付最终回答。
