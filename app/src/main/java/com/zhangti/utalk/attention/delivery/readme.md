# 提醒交付

- ReminderDelivery.kt 在后台投递系统通知，根据铃声、勿扰和媒体音量决定是否播报。
- ReminderSpeechService.kt 串行等待空闲，复用语音模式播放器或独立启动豆包 TTS。锁屏依靠短时前台服务和唤醒锁。

用 adb logcat -s UTalkAttention UTalkAudio 对照触发、通知、音频帧数和播放完成。

定时任务串行执行。前台服务先用 dataSync 运行 Agent，再切到 mediaPlayback 播报。按任务 ID 查 tool、error 和 audio completed，用 drain 核对 played 与 written。
