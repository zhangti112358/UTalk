package com.zhangti.utalk.attention.delivery

import android.app.Service
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.ServiceCompat
import com.zhangti.utalk.agent.runtime.ScheduledTaskRunner
import com.zhangti.utalk.attention.trigger.TimeTriggers
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import com.zhangti.utalk.attention.trigger.TimeTriggers.Companion.TAG
import com.zhangti.utalk.speech.playback.StreamingSpeechPlayer
import com.zhangti.utalk.speech.playback.StreamingTtsPlayer
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 精确闹钟唤醒后维持短时媒体播放，多个同时到达的提醒按顺序朗读。 */
class ReminderSpeechService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val serial = Mutex()
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        fun enqueue(context: Context, id: String) {
            try {
                context.startForegroundService(Intent(context, ReminderSpeechService::class.java).putExtra("task", id))
            } catch (error: RuntimeException) {
                val text = "系统未允许启动后台任务，请在对话中重试。"
                if (TimeTriggers.get(context).complete(id, text)) ReminderDelivery.post(context, id, text)
                Log.w(TAG, "agent service unavailable: ${error.javaClass.simpleName}")
            }
        }
    }

    private fun foreground(text: String, executing: Boolean) {
        val type = if (executing) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            else ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        ServiceCompat.startForeground(this, 402, ReminderDelivery.notification(this, text, true, executing), type)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val taskId = intent?.getStringExtra("task")
        val text = intent?.getStringExtra("text").orEmpty()
        val id = taskId ?: intent?.getStringExtra("id")
        foreground(if (taskId != null) "正在准备工具" else text, taskId != null)
        scope.launch {
            serial.withLock {
                val wake = getSystemService(PowerManager::class.java)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "UTalk:Reminder")
                try {
                    wake.acquire(250_000)
                    val output = if (taskId == null) text else execute(taskId) ?: return@withLock
                    withTimeout(120_000) {
                        waitForIdle()
                        if (ReminderDelivery.audible(this@ReminderSpeechService)) {
                            foreground(output, false)
                            if (ReminderDelivery.voiceOutput?.invoke(output) != true) speak(output, id)
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "delivery failed id=$id ${e.javaClass.simpleName}")
                } finally {
                    if (wake.isHeld) wake.release()
                    stopSelf(startId)
                }
            }
        }
        return if (taskId == null) START_NOT_STICKY else START_REDELIVER_INTENT
    }

    private suspend fun waitForIdle() {
        while (ReminderDelivery.busy?.invoke() == true) delay(200)
    }

    private suspend fun execute(id: String): String? {
        val timers = TimeTriggers.get(this)
        val task = timers.running(id) ?: return null
        val result = try {
            withTimeoutOrNull(120_000) {
                waitForIdle()
                ScheduledTaskRunner.run(this@ReminderSpeechService, task)
            } ?: "定时任务执行超时，请稍后重试。"
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "task error id=$id ${error.javaClass.simpleName}")
            "定时任务执行失败，请在对话中重试。"
        }
        if (!timers.complete(id, result)) return null
        ReminderDelivery.post(this, id, result)
        return result
    }

    private suspend fun speak(text: String, id: String?) {
        val done = CompletableDeferred<Unit>()
        val player = StreamingTtsPlayer(object : StreamingSpeechPlayer.Listener {
            override fun onPlaybackStarted() { Log.i(TAG, "audio started id=$id") }
            override fun onPlaybackCompleted() { done.complete(Unit) }
            override fun onPlaybackError(throwable: Throwable) { done.completeExceptionally(throwable) }
        })
        try {
            player.start()
            player.appendText(text)
            player.finish()
            done.await()
            Log.i(TAG, "audio completed id=$id")
        } finally {
            player.close()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
