# 时间触发

- TimeReminder.kt 解析秒数或 ISO 日期时间。改期保留 ID，替换版本号。
- TimeTriggers.kt 保存待触发和待交付文字，注册 AlarmManager。TimeReceiver 在重启、更新和获得精确闹钟权限后恢复调度，忽略已取消或旧版本的广播。

无精确权限时系统可能推迟。排查时对照 logcat 的 UTalkAttention scheduled、fired 和 lateMs。

旧记录默认 notify，到点从 pending 进入 inbox。agent 先进入 running，执行完才把结果写入 inbox，避免把任务指令当成答案播报。
