package com.aimemo.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModelProvider
import com.aimemo.app.ui.AimemoApp
import com.aimemo.app.ui.TaskViewModel

class MainActivity : ComponentActivity() {

    private var viewModel: TaskViewModel? = null

    private val voiceLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val text = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!text.isNullOrBlank()) viewModel?.processText(text, "语音")
        }

    private val imagePicker =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) viewModel?.processImage(uri, "图片")
        }

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val vm = ViewModelProvider(this)[TaskViewModel::class.java]
        viewModel = vm
        setContent {
            AimemoApp(
                vm = vm,
                onVoice = { startVoice() },
                onPickImage = { imagePicker.launch("image/*") },
                onRequestNotif = {
                    notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                },
            )
        }
        handleIntent(intent)
        // 打开 App 时强制刷新桌面小组件，避免显示旧内容
        com.aimemo.app.widget.TaskWidgetProvider.updateAll(this)
        // 重排所有未完成任务的提醒闹钟 + 申请通知权限（Android 13+）
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        com.aimemo.app.reminder.ReminderScheduler.scheduleAll(this)
        // 精确闹钟权限未授予时给出可见提示
        val am = getSystemService(Context.ALARM_SERVICE) as? android.app.AlarmManager
        if (Build.VERSION.SDK_INT >= 31 && am?.canScheduleExactAlarms() == false) {
            viewModel?.setNotice("提醒可能延迟：请在系统设置 → 应用管理 → AI备忘助手 → 闹钟和提醒 中允许精确提醒")
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun startVoice() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "说出来，我帮你记下来")
        }
        try {
            voiceLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            viewModel?.setError("手机上没有可用的语音识别服务，可以直接打字输入")
        }
    }

    /** 处理微信等 App 分享过来的文字 / 图片 */
    private fun handleIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val type = intent.type ?: return
        if (type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.let {
                viewModel?.processText(it, "转发")
            }
        } else if (type.startsWith("image/")) {
            val uri = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            uri?.let { viewModel?.processImage(it, "分享") }
        }
    }
}
