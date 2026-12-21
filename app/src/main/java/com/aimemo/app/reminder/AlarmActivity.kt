package com.aimemo.app.reminder

import android.app.Activity
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.aimemo.app.data.TaskDatabase
import kotlinx.coroutines.runBlocking

/**
 * 全屏闹钟：到点弹全屏页面，循环响铃 + 振动，点"停止提醒"才停。
 * 锁屏时也会显示（showWhenLocked + turnScreenOn）。
 */
class AlarmActivity : Activity() {

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val taskId = intent.getLongExtra("task_id", -1)
        val task = if (taskId >= 0) {
            runBlocking { TaskDatabase.get(this@AlarmActivity).taskDao().byId(taskId) }
        } else null

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(0xFF101418.toInt())
            setPadding(48, 48, 48, 48)
        }

        val clockIcon = TextView(this).apply {
            text = "⏰"
            textSize = 56f
            gravity = Gravity.CENTER
        }
        val titleView = TextView(this).apply {
            text = task?.title ?: "待办提醒"
            textSize = 24f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 8)
        }
        val timeView = TextView(this).apply {
            text = if (task?.deadline?.isNotBlank() == true) "时间：${task.deadline}" else "该办事了！"
            textSize = 16f
            setTextColor(0xFF9ADCC0.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 64)
        }
        val stopBtn = Button(this).apply {
            text = "停止提醒"
            textSize = 18f
            setOnClickListener { stopAndFinish() }
        }

        root.addView(clockIcon)
        root.addView(titleView)
        root.addView(timeView)
        root.addView(stopBtn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        setContentView(root)

        startRingtone()
        startVibrate()
    }

    private fun startRingtone() {
        // 音量直接拉到闹钟流最大——"超大声报警"
        val audio = getSystemService(android.media.AudioManager::class.java)
        runCatching {
            audio.setStreamVolume(
                android.media.AudioManager.STREAM_ALARM,
                audio.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM),
                0
            )
        }
        // 用户自选铃声优先，读取失败或未设置时回退系统默认闹钟音
        val savedUri = getSharedPreferences("settings", MODE_PRIVATE)
            .getString("alarm_ringtone_uri", "").orEmpty()
        val uri = if (savedUri.isNotBlank()) {
            android.net.Uri.parse(savedUri)
        } else {
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        }
        fun buildPlayer(u: android.net.Uri): MediaPlayer? = try {
            MediaPlayer().apply {
                setDataSource(this@AlarmActivity, u)
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                isLooping = true
                prepare()
                start()
            }
        } catch (_: Exception) {
            null
        }
        player = buildPlayer(uri)
            ?: buildPlayer(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
    }

    private fun startVibrate() {
        vibrator = if (Build.VERSION.SDK_INT >= 31) {
            (getSystemService(Vibrator::class.java))
        } else {
            @Suppress("DEPRECATION")
            getSystemService(VIBRATOR_SERVICE) as? Vibrator
        }
        val pattern = longArrayOf(0, 600, 400, 600, 400)
        vibrator?.let {
            if (Build.VERSION.SDK_INT >= 26) {
                it.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                it.vibrate(pattern, 0)
            }
        }
    }

    private fun stopAndFinish() {
        player?.let { if (it.isPlaying) it.stop(); it.release() }
        player = null
        vibrator?.cancel()
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        player?.let { if (it.isPlaying) it.stop(); it.release() }
        player = null
        vibrator?.cancel()
    }
}
