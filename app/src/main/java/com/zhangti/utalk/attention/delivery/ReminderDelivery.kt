package com.zhangti.utalk.attention.delivery

import android.app.*
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.util.Log
import com.zhangti.utalk.agent.ui.TextAgentActivity
import com.zhangti.utalk.attention.trigger.TimeTriggers

/** 文字进会话与声音独立。后台补系统通知，静音、振动、勿扰时都不请求 TTS。 */
object ReminderDelivery {
    var foreground = false
    var voiceOutput: ((String) -> Boolean)? = null
    var busy: (() -> Boolean)? = null

    fun audible(context: Context): Boolean {
        val audio = context.getSystemService(AudioManager::class.java)
        return audio.ringerMode == AudioManager.RINGER_MODE_NORMAL &&
            audio.getStreamVolume(AudioManager.STREAM_MUSIC) > 0 &&
            context.getSystemService(NotificationManager::class.java).currentInterruptionFilter ==
                NotificationManager.INTERRUPTION_FILTER_ALL
    }

    fun notification(context: Context, text: String, playback: Boolean, executing: Boolean = false): Notification {
        val channel = if (playback) "reminder_speech" else "time_alert"
        val title = if (executing) "正在执行定时任务" else if (playback) "正在播报" else "提醒"
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, title, if (playback) NotificationManager.IMPORTANCE_LOW else NotificationManager.IMPORTANCE_DEFAULT)
                .apply { setSound(null, null) }
        )
        val intent = Intent(context, TextAgentActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(context, channel).setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("UTalk · $title").setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true).setContentIntent(open).build()
    }

    fun post(context: Context, id: String, text: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!foreground && manager.areNotificationsEnabled()) {
            manager.notify(id, 401, notification(context, text, false))
            Log.i(TimeTriggers.TAG, "notification posted id=$id")
        }
    }

    fun deliver(context: Context, id: String, text: String) {
        post(context, id, text)
        if (!audible(context)) {
            Log.i(TimeTriggers.TAG, "speech muted id=$id")
            return
        }
        runCatching {
            context.startForegroundService(Intent(context, ReminderSpeechService::class.java)
                .putExtra("text", text).putExtra("id", id))
        }.onFailure { Log.w(TimeTriggers.TAG, "speech service unavailable: ${it.javaClass.simpleName}") }
    }
}
