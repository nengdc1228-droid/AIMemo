package com.aimemo.app.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aimemo.app.ai.ParsedTask
import com.aimemo.app.ai.QuickDate
import com.aimemo.app.ai.TaskExtractor
import com.aimemo.app.ai.ZhipuClient
import com.aimemo.app.data.Task
import com.aimemo.app.data.TaskDatabase
import com.aimemo.app.reminder.ReminderScheduler
import com.aimemo.app.widget.TaskWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Base64

class TaskViewModel(app: Application) : AndroidViewModel(app) {

    private val dao = TaskDatabase.get(app).taskDao()
    private val prefs = app.getSharedPreferences("settings", Application.MODE_PRIVATE)

    val pending = dao.pending().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val completed = dao.completed().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _extracting = MutableStateFlow(false)
    val extracting: StateFlow<Boolean> = _extracting.asStateFlow()

    private val _extracted = MutableStateFlow<List<ParsedTask>?>(null)
    val extracted: StateFlow<List<ParsedTask>?> = _extracted.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private var lastSource = "文字"
    private var lastImagePath = ""

    fun getApiKey(): String = prefs.getString("zhipu_api_key", "").orEmpty()

    fun saveApiKey(key: String) {
        prefs.edit().putString("zhipu_api_key", key.trim()).apply()
    }

    /** 保存完成情况评论；star=是否高亮 */
    fun setComment(task: Task, comment: String, star: Boolean) {
        viewModelScope.launch {
            dao.setComment(task.id, comment, star)
        }
    }

    /** 自定义闹铃铃声 URI，空串=系统默认 */
    fun saveAlarmUri(uri: String) {
        prefs.edit().putString("alarm_ringtone_uri", uri).apply()
    }

    fun getAlarmUri(): String = prefs.getString("alarm_ringtone_uri", "").orEmpty()

    fun ringtoneLabel(): String {
        val uriStr = getAlarmUri()
        if (uriStr.isBlank()) return "系统默认（闹钟音）"
        return runCatching {
            android.media.RingtoneManager.getRingtone(
                getApplication<Application>(),
                Uri.parse(uriStr)
            )?.getTitle(getApplication()) ?: "自定义铃声"
        }.getOrDefault("自定义铃声")
    }

    fun clearError() { _error.value = null }

    fun clearNotice() { _notice.value = null }

    fun setError(msg: String) { _error.value = msg }

    fun setNotice(msg: String) { _notice.value = msg }

    /** 直接测试闹铃全链路：通知 → 全屏闹钟 → 响铃。返回诊断结果文案 */
    fun testAlarm(): String {
        val app = getApplication<Application>()
        val notifGranted = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(app, android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!notifGranted) {
            return "✗ 卡在第一步：通知权限没开。请先把权限检查第一项变成 ✓ 再测"
        }
        com.aimemo.app.reminder.postNotification(
            app,
            Task(id = 999_999, title = "测试闹铃", deadline = "")
        )
        // 测试按钮在前台，直接启动全屏闹钟页面（必定允许），完整体验响铃+振动
        runCatching {
            app.startActivity(
                android.content.Intent(app, com.aimemo.app.reminder.AlarmActivity::class.java)
                    .putExtra("task_id", -1L)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        val fsiOk = Build.VERSION.SDK_INT < 34 ||
            (app.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager)
                ?.canUseFullScreenIntent() ?: true
        val overlayOk = android.provider.Settings.canDrawOverlays(app)
        return when {
            overlayOk && fsiOk -> "✓ 测试闹铃已发出！应该立即弹出全屏响铃页面；若只有横幅，点横幅也会响"
            !overlayOk -> "△ 通知已发出。小米手机要弹全屏闹铃必须开\"悬浮窗权限\"——去权限检查面板开启后重测"
            else -> "△ 通知已发出（横幅形式）。请开启权限检查里\"全屏闹钟\"后重测"
        }
    }

    fun processText(text: String, source: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        lastSource = source
        // 快速通道：简单短句不走 AI，本地即刻入库（<0.1 秒）
        if (isSimpleMemo(trimmed, source)) {
            viewModelScope.launch {
                dao.insert(
                    Task(
                        title = trimmed,
                        deadline = QuickDate.parse(trimmed) ?: "",
                        source = source,
                    )
                )
                TaskWidgetProvider.updateAll(getApplication())
                ReminderScheduler.scheduleAll(getApplication())
                _notice.value = "✓ 已快速记录"
            }
            return
        }
        runExtraction { extractor -> extractor.extractFromText(trimmed) }
    }

    /** 短句、无换行、无疑问语气 → 视为简单备忘 */
    private fun isSimpleMemo(text: String, source: String): Boolean =
        source in setOf("文字", "语音") &&
            text.length <= 30 &&
            !text.contains("?") && !text.contains("？") &&
            !text.contains("\n")

    fun processImage(uri: Uri, source: String) {
        lastSource = source
        runExtraction { extractor ->
            val base64 = imageToBase64(uri)
            val mime = getApplication<Application>().contentResolver.getType(uri) ?: "image/jpeg"
            // 保存原图副本，任务详情里可回看
            lastImagePath = saveImageCopy(uri)
            // 两步流水线：识图模型先转录文字 → 文字模型再提炼任务
            val transcribed = extractor.transcribeImage(base64, mime)
            if (transcribed.isBlank()) {
                throw IllegalStateException("图片里没有识别到文字")
            }
            extractor.extractFromText(transcribed)
        }
    }

    /** 把用户选的图片复制到应用私有目录，返回保存路径 */
    private fun saveImageCopy(uri: Uri): String = try {
        val dir = java.io.File(getApplication<Application>().filesDir, "images").apply { mkdirs() }
        val file = java.io.File(dir, "${System.currentTimeMillis()}.jpg")
        getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        }
        file.absolutePath
    } catch (_: Exception) {
        ""
    }

    private fun runExtraction(call: (TaskExtractor) -> com.aimemo.app.ai.ExtractionResult) {
        val key = getApiKey()
        if (key.isBlank()) {
            _error.value = "还没有填写智谱 API Key，请点右上角设置"
            return
        }
        _extracting.value = true
        _error.value = null
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { call(TaskExtractor(ZhipuClient(key))) }
                if (result.tasks.isEmpty()) {
                    _error.value = result.reason ?: "没有从这段内容里提取到待办事项"
                } else {
                    _extracted.value = result.tasks
                }
            } catch (e: Exception) {
                _error.value = "提取失败：${e.message}"
            }
            _extracting.value = false
        }
    }

    /** 用户在确认弹窗里筛选后保存 */
    fun confirmSave(tasks: List<ParsedTask>) {
        viewModelScope.launch {
            tasks.forEach { parsed ->
                dao.insert(
                    Task(
                        title = parsed.title,
                        note = parsed.note,
                        deadline = parsed.deadline,
                        priority = parsed.priority,
                        source = lastSource,
                        imagePath = lastImagePath,
                    )
                )
            }
            lastImagePath = ""
            _extracted.value = null
            TaskWidgetProvider.updateAll(getApplication())
            ReminderScheduler.scheduleAll(getApplication())
        }
    }

    fun dismissExtracted() { _extracted.value = null }

    fun setDone(task: Task, done: Boolean) {
        viewModelScope.launch {
            dao.setDone(task.id, done, if (done) System.currentTimeMillis() else null)
            TaskWidgetProvider.updateAll(getApplication())
            ReminderScheduler.scheduleAll(getApplication())
        }
    }

    fun delete(task: Task) {
        viewModelScope.launch {
            dao.delete(task.id)
            TaskWidgetProvider.updateAll(getApplication())
            ReminderScheduler.scheduleAll(getApplication())
        }
    }

    /** 大图压缩到最长边 1600px、JPEG 80%，控制 base64 体积 */
    private fun imageToBase64(uri: Uri): String {
        val resolver = getApplication<Application>().contentResolver
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("无法读取图片")
        var bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IllegalStateException("图片格式无法解析")
        val maxSide = maxOf(bitmap.width, bitmap.height)
        if (maxSide > 1600) {
            val scale = 1600f / maxSide
            bitmap = Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true
            )
        }
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
        return Base64.getEncoder().encodeToString(out.toByteArray())
    }
}
