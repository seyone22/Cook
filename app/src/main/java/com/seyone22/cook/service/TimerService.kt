package com.seyone22.cook.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.*
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.seyone22.cook.MainActivity
import com.seyone22.cook.R
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class ActiveTimer(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val totalDurationSeconds: Long,
    val remainingSeconds: Long,
    val isRunning: Boolean = true,
    val isRinging: Boolean = false
)

class TimerService : Service() {
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var tickJob: Job? = null
    private var ringtone: Ringtone? = null

    companion object {
        private val _activeTimers = MutableStateFlow<List<ActiveTimer>>(emptyList())
        val activeTimers: StateFlow<List<ActiveTimer>> = _activeTimers.asStateFlow()

        const val CHANNEL_ID = "cook_timers"
        const val ACTION_ADD = "ADD_TIMER"
        const val ACTION_PAUSE = "PAUSE_TIMER"
        const val ACTION_RESUME = "RESUME_TIMER"
        const val ACTION_DELETE = "DELETE_TIMER"
        const val ACTION_DISMISS_ALARM = "DISMISS_ALARM"
        const val ACTION_STOP_ALL = "STOP_ALL_TIMERS"

        const val EXTRA_ID = "TIMER_ID"
        const val EXTRA_LABEL = "TIMER_LABEL"
        const val EXTRA_DURATION_S = "DURATION_SECONDS"
        private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.app.extra.REQUEST_PROMOTED_ONGOING"

        fun addTimer(context: Context, durationSeconds: Long, label: String = "Timer") {
            val intent = Intent(context, TimerService::class.java).apply {
                action = ACTION_ADD
                putExtra(EXTRA_DURATION_S, durationSeconds)
                putExtra(EXTRA_LABEL, label)
            }
            context.startForegroundService(intent)
        }

        fun pauseTimer(context: Context, id: String) {
            val intent = Intent(context, TimerService::class.java).apply {
                action = ACTION_PAUSE
                putExtra(EXTRA_ID, id)
            }
            context.startService(intent)
        }

        fun resumeTimer(context: Context, id: String) {
            val intent = Intent(context, TimerService::class.java).apply {
                action = ACTION_RESUME
                putExtra(EXTRA_ID, id)
            }
            context.startService(intent)
        }

        fun deleteTimer(context: Context, id: String) {
            val intent = Intent(context, TimerService::class.java).apply {
                action = ACTION_DELETE
                putExtra(EXTRA_ID, id)
            }
            context.startService(intent)
        }

        fun dismissAlarm(context: Context) {
            val intent = Intent(context, TimerService::class.java).apply {
                action = ACTION_DISMISS_ALARM
            }
            context.startService(intent)
        }

        fun stopAll(context: Context) {
            val intent = Intent(context, TimerService::class.java).apply {
                action = ACTION_STOP_ALL
            }
            context.startService(intent)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_ADD -> {
                val duration = intent.getLongExtra(EXTRA_DURATION_S, 0L)
                val label = intent.getStringExtra(EXTRA_LABEL) ?: "Timer"
                addNewTimer(duration, label)
            }
            ACTION_PAUSE -> {
                val id = intent.getStringExtra(EXTRA_ID)
                if (id != null) pauseTimerState(id)
            }
            ACTION_RESUME -> {
                val id = intent.getStringExtra(EXTRA_ID)
                if (id != null) resumeTimerState(id)
            }
            ACTION_DELETE -> {
                val id = intent.getStringExtra(EXTRA_ID)
                if (id != null) deleteTimerState(id)
            }
            ACTION_DISMISS_ALARM -> {
                dismissAllAlarms()
            }
            ACTION_STOP_ALL -> {
                stopAllTimers()
            }
        }
        return START_NOT_STICKY
    }

    private fun addNewTimer(durationSeconds: Long, label: String) {
        if (durationSeconds <= 0L) return
        createNotificationChannel()

        val newTimer = ActiveTimer(
            label = label,
            totalDurationSeconds = durationSeconds,
            remainingSeconds = durationSeconds
        )

        _activeTimers.value = _activeTimers.value + newTimer
        startTickLoop()
        updateNotificationAndAlarm()
    }

    private fun pauseTimerState(id: String) {
        _activeTimers.value = _activeTimers.value.map {
            if (it.id == id) it.copy(isRunning = false) else it
        }
        updateNotificationAndAlarm()
    }

    private fun resumeTimerState(id: String) {
        _activeTimers.value = _activeTimers.value.map {
            if (it.id == id) it.copy(isRunning = true) else it
        }
        updateNotificationAndAlarm()
    }

    private fun deleteTimerState(id: String) {
        _activeTimers.value = _activeTimers.value.filter { it.id != id }
        updateNotificationAndAlarm()
        checkStopService()
    }

    private fun dismissAllAlarms() {
        _activeTimers.value = _activeTimers.value.map {
            if (it.isRinging) it.copy(isRinging = false) else it
        }
        updateNotificationAndAlarm()
    }

    private fun stopAllTimers() {
        _activeTimers.value = emptyList()
        updateNotificationAndAlarm()
        stopSelf()
    }

    private fun startTickLoop() {
        if (tickJob != null) return
        tickJob = serviceScope.launch {
            while (isActive) {
                delay(1000)
                tick()
            }
        }
    }

    private fun stopTickLoop() {
        tickJob?.cancel()
        tickJob = null
    }

    private fun tick() {
        var stateChanged = false
        _activeTimers.value = _activeTimers.value.map { timer ->
            if (timer.isRunning && timer.remainingSeconds > 0) {
                stateChanged = true
                val nextSeconds = timer.remainingSeconds - 1
                if (nextSeconds == 0L) {
                    timer.copy(remainingSeconds = 0, isRinging = true)
                } else {
                    timer.copy(remainingSeconds = nextSeconds)
                }
            } else {
                timer
            }
        }

        updateNotificationAndAlarm()
        checkStopService()
    }

    private fun checkStopService() {
        if (_activeTimers.value.isEmpty()) {
            stopTickLoop()
            stopRingtone()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun updateNotificationAndAlarm() {
        val list = _activeTimers.value
        if (list.isEmpty()) return

        // 1. Manage ringtone alarm
        val anyRinging = list.any { it.isRinging }
        if (anyRinging) {
            startRingtone()
        } else {
            stopRingtone()
        }

        // 2. Manage foreground notification
        val notification = buildNotification(list)
        startForeground(999, notification)
    }

    private fun startRingtone() {
        if (ringtone == null) {
            val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ringtone = RingtoneManager.getRingtone(applicationContext, alarmUri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ringtone?.isLooping = true
            }
        }
        if (ringtone?.isPlaying == false) {
            ringtone?.play()
        }
    }

    private fun stopRingtone() {
        ringtone?.stop()
        ringtone = null
    }

    private fun buildNotification(timers: List<ActiveTimer>): Notification {
        val target = timers.filter { !it.isRinging && it.isRunning }
            .minByOrNull { it.remainingSeconds }
            ?: timers.firstOrNull() ?: return NotificationCompat.Builder(this, CHANNEL_ID).build()

        return if (Build.VERSION.SDK_INT >= 36) { // Android 16+ Promoted Live Update
            buildLiveUpdateNotification(timers, target)
        } else {
            buildLegacyNotification(timers, target)
        }
    }

    @RequiresApi(36)
    private fun buildLiveUpdateNotification(timers: List<ActiveTimer>, target: ActiveTimer): Notification {
        val themeColor = ContextCompat.getColor(this, R.color.purple_500)
        
        val progressStyle = Notification.ProgressStyle()
            .setProgressTrackerIcon(Icon.createWithResource(this, android.R.drawable.ic_menu_compass))
            .setProgressSegments(listOf(Notification.ProgressStyle.Segment(1).setColor(themeColor)))
            
        val initial = if (target.totalDurationSeconds <= 0L) 1L else target.totalDurationSeconds
        val elapsed = (target.totalDurationSeconds - target.remainingSeconds).coerceIn(0L, initial)
        val progressPercent = ((elapsed.toDouble() / initial.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        
        val point = Notification.ProgressStyle.Point(progressPercent).setColor(themeColor)
        progressStyle.setProgressPoints(listOf(point)).setProgress(progressPercent)

        val pendingIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
            PendingIntent.FLAG_IMMUTABLE
        )

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Cooking Timers (${timers.size})")
            .setContentText(buildOverviewText(timers))
            .setStyle(progressStyle)
            .setOngoing(true)
            .setColor(themeColor)
            .setContentIntent(pendingIntent)
            .setColorized(false)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .addExtras(Bundle().apply {
                putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
            })

        val chipText = if (target.isRinging) {
            "${target.label}: Done!"
        } else {
            "${target.label}: ${formatTime(target.remainingSeconds)}"
        }
        builder.setShortCriticalText(chipText)

        val stopAllIntent = PendingIntent.getService(
            this, 1, Intent(this, TimerService::class.java).apply { action = ACTION_STOP_ALL },
            PendingIntent.FLAG_IMMUTABLE
        )
        builder.addAction(Notification.Action.Builder(null, "Stop All", stopAllIntent).build())

        if (timers.any { it.isRinging }) {
            val dismissIntent = PendingIntent.getService(
                this, 2, Intent(this, TimerService::class.java).apply { action = ACTION_DISMISS_ALARM },
                PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(Notification.Action.Builder(null, "Dismiss Alarms", dismissIntent).build())
        }

        return builder.build()
    }

    private fun buildLegacyNotification(timers: List<ActiveTimer>, target: ActiveTimer): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
            PendingIntent.FLAG_IMMUTABLE
        )

        val inboxStyle = NotificationCompat.InboxStyle()
        timers.forEach {
            val timeStr = if (it.isRinging) "Done!" else formatTime(it.remainingSeconds)
            inboxStyle.addLine("${it.label}: $timeStr")
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Cooking Timers (${timers.size})")
            .setContentText(buildOverviewText(timers))
            .setStyle(inboxStyle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pendingIntent)

        val stopAllIntent = PendingIntent.getService(
            this, 1, Intent(this, TimerService::class.java).apply { action = ACTION_STOP_ALL },
            PendingIntent.FLAG_IMMUTABLE
        )
        builder.addAction(0, "Stop All", stopAllIntent)

        if (timers.any { it.isRinging }) {
            val dismissIntent = PendingIntent.getService(
                this, 2, Intent(this, TimerService::class.java).apply { action = ACTION_DISMISS_ALARM },
                PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Dismiss Alarms", dismissIntent)
        }

        return builder.build()
    }

    private fun buildOverviewText(timers: List<ActiveTimer>): String {
        return timers.joinToString(" | ") {
            val timeStr = if (it.isRinging) "Done!" else formatTime(it.remainingSeconds)
            "${it.label}: $timeStr"
        }
    }

    private fun formatTime(secondsLeft: Long): String {
        val h = secondsLeft / 3600
        val m = (secondsLeft % 3600) / 60
        val s = secondsLeft % 60
        return if (h > 0) {
            String.format("%02d:%02d:%02d", h, m, s)
        } else {
            String.format("%02d:%02d", m, s)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Timers", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        stopTickLoop()
        stopRingtone()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}