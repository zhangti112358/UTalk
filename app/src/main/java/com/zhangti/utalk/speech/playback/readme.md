# 语音播放

把模型的流式文字送入豆包 TTS，并独立管理 PCM 播放、停止和播报进度。

## 文件

- `StreamingTtsPlayer.kt`：定义可替换的播放器及工厂接口；默认实现按句聚合模型文本、流式写入 `AudioTrack`，并在打断时估算已听文字前缀。

UTalkAudio 日志的 played 和 written 分别为播放头和写入帧数，用于排查锁屏时是否播完。
短句结束时补齐起播所需的静音帧，played 可略大于原始 written。播放头未走完原始帧时按失败处理。
