package com.aimemo.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aimemo.app.ai.ParsedTask
import com.aimemo.app.data.Task
import android.graphics.BitmapFactory
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BrandColor = Color(0xFF0E8A5F)
private val BrandContainer = Color(0xFFD8F1E6)

private fun priorityLabel(p: Int): String =
    listOf("紧急", "普通", "不急")[p.coerceIn(0, 2)]

private fun taskSubtitle(t: Task): String = buildString {
    if (t.deadline.isNotBlank()) append("截止 ${t.deadline}")
    if (t.note.isNotBlank()) {
        if (isNotEmpty()) append(" · ")
        append(t.note)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AimemoApp(vm: TaskViewModel, onVoice: () -> Unit, onPickImage: () -> Unit, onRequestNotif: () -> Unit) {
    val pending by vm.pending.collectAsState()
    val completed by vm.completed.collectAsState()
    val extracting by vm.extracting.collectAsState()
    val extracted by vm.extracted.collectAsState()
    val error by vm.error.collectAsState()
    val notice by vm.notice.collectAsState()

    var input by rememberSaveable { mutableStateOf("") }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var detailTask by remember { mutableStateOf<Task?>(null) }

    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = BrandColor,
            onPrimary = Color.White,
            primaryContainer = BrandContainer,
            onPrimaryContainer = Color(0xFF06392A),
        )
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("AI备忘助手", fontWeight = FontWeight.SemiBold) },
                    actions = {
                        IconButton(onClick = { showSettings = true }) {
                            Icon(Icons.Filled.Settings, contentDescription = "设置")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
                )
            },
            bottomBar = {
                Surface(shadowElevation = 8.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("记一件事，或粘贴消息…") },
                            maxLines = 3,
                        )
                        IconButton(onClick = onVoice) {
                            Icon(Icons.Filled.Mic, contentDescription = "语音输入", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = onPickImage) {
                            Icon(Icons.Filled.Image, contentDescription = "选截图", tint = MaterialTheme.colorScheme.primary)
                        }
                        FilledIconButton(
                            onClick = {
                                vm.processText(input, "文字")
                                input = ""
                            },
                            enabled = input.isNotBlank(),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.primary),
                        ) {
                            Icon(Icons.Filled.Send, contentDescription = "提炼待办", tint = Color.White)
                        }
                    }
                }
            },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize()) {
                if (extracting) {
                    Column {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(
                            "AI 正在提炼待办，一般需要几秒钟…",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                }
                notice?.let { msg ->
                    ErrorBanner(
                        msg,
                        container = MaterialTheme.colorScheme.primaryContainer,
                        content = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) { vm.clearNotice() }
                }
                error?.let { msg ->
                    ErrorBanner(msg) { vm.clearError() }
                }
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    item {
                        Text(
                            "未完成 · ${pending.size}",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                        )
                    }
                    if (pending.isEmpty()) {
                        item {
                            Text(
                                "还没有待办。试试：\n· 上面输入框直接打字\n· 点麦克风语音说一句\n· 在微信里把消息或截图\"分享\"到 AI备忘助手",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.padding(vertical = 24.dp),
                            )
                        }
                    }
                    items(pending, key = { it.id }) { task ->
                        TaskRow(task, done = false, vm = vm, onOpen = { detailTask = task })
                    }
                    if (completed.isNotEmpty()) {
                        item {
                            Text(
                                "已完成",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.outline,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                            )
                        }
                        items(completed, key = { "d-${it.id}" }) { task ->
                            TaskRow(task, done = true, vm = vm, onOpen = { detailTask = task })
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }

        extracted?.let { list -> ConfirmDialog(vm, list) }
        if (showSettings) SettingsDialog(vm, onRequestNotif) { showSettings = false }
        detailTask?.let { TaskDetailDialog(it, vm, onDismiss = { detailTask = null }) }
    }
}

@Composable
private fun TaskRow(task: Task, done: Boolean, vm: TaskViewModel, onOpen: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
    ) {
        Checkbox(checked = done, onCheckedChange = { vm.setDone(task, it) })
        Column(Modifier.weight(1f)) {
            Text(
                task.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (done) TextDecoration.LineThrough else null,
                color = if (done) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface,
            )
            val sub = taskSubtitle(task)
            if (sub.isNotBlank()) {
                Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.outline, maxLines = 2)
            }
            if (task.comment.isNotBlank()) {
                Surface(
                    color = if (task.commentStar) Color(0xFFFFF3C4) else MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                ) {
                    Text(
                        (if (task.commentStar) "⭐ " else "💬 ") + task.comment,
                        fontSize = 12.sp,
                        fontWeight = if (task.commentStar) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (task.commentStar) Color(0xFF7A5800) else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            if (!done && task.deadline.contains(" ")) {
                Text("⏰ 开始前5分钟提醒", fontSize = 11.sp, color = BrandColor)
            }
            Text(
                "${priorityLabel(task.priority)} · 来自${task.source}",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.outline,
            )
        }
        IconButton(onClick = { vm.delete(task) }) {
            Icon(Icons.Filled.Delete, contentDescription = "删除", tint = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
private fun TaskDetailDialog(task: Task, vm: TaskViewModel, onDismiss: () -> Unit) {
    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
    var comment by remember(task.id) { mutableStateOf(task.comment) }
    var starred by remember(task.id) { mutableStateOf(task.commentStar) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(task.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (task.imagePath.isNotBlank()) {
                    val bitmap = remember(task.imagePath) {
                        BitmapFactory.decodeFile(task.imagePath)
                    }
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "来源图片",
                            modifier = Modifier.fillMaxWidth().height(220.dp),
                            contentScale = ContentScale.Fit,
                        )
                    }
                }
                if (task.note.isNotBlank()) Text("备注：${task.note}", fontSize = 14.sp)
                if (task.deadline.isNotBlank()) {
                    Text("截止：${task.deadline}", fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                    if (task.deadline.contains(" ")) {
                        Text("⏰ 到点弹全屏闹铃，点\"停止提醒\"结束", fontSize = 13.sp, color = BrandColor)
                    }
                }
                Text("来源：${task.source}", fontSize = 13.sp, color = MaterialTheme.colorScheme.outline)
                if (task.createdAt > 0) {
                    Text("记录于：${fmt.format(Date(task.createdAt))}", fontSize = 13.sp, color = MaterialTheme.colorScheme.outline)
                }
                Spacer(Modifier.height(4.dp))
                Text("完成情况评论", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it },
                    placeholder = { Text("对这项任务的完成情况做个记录…") },
                    minLines = 1,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = { starred = !starred }) {
                    Text(if (starred) "⭐ 已高亮（点击取消）" else "☆ 设为高亮")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.setComment(task, comment.trim(), starred)
                onDismiss()
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@Composable
private fun ErrorBanner(
    msg: String,
    container: Color = MaterialTheme.colorScheme.errorContainer,
    content: Color = MaterialTheme.colorScheme.onErrorContainer,
    onDismiss: () -> Unit,
) {
    Surface(
        color = container,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                msg,
                color = content,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp),
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = "关闭", tint = content)
            }
        }
    }
}

@Composable
private fun ConfirmDialog(vm: TaskViewModel, tasks: List<ParsedTask>) {
    val checked = remember(tasks) { mutableStateListOf(*Array(tasks.size) { true }) }
    AlertDialog(
        onDismissRequest = { vm.dismissExtracted() },
        title = { Text("提取到 ${tasks.size} 条待办") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("确认哪些要记录，可取消勾选：", fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                tasks.forEachIndexed { i, t ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = checked.getOrNull(i) ?: true,
                            onCheckedChange = { if (i < checked.size) checked[i] = it },
                        )
                        Column(Modifier.weight(1f)) {
                            Text(t.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val sub = buildString {
                                if (t.deadline.isNotBlank()) append("截止 ${t.deadline}")
                                if (t.note.isNotBlank()) {
                                    if (isNotEmpty()) append(" · ")
                                    append(t.note)
                                }
                            }
                            if (sub.isNotBlank()) Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    vm.confirmSave(tasks.filterIndexed { i, _ -> checked.getOrNull(i) == true })
                }
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = { vm.dismissExtracted() }) { Text("取消") }
        },
    )
}

@Composable
private fun SettingsDialog(vm: TaskViewModel, onRequestNotif: () -> Unit, onDismiss: () -> Unit) {
    var key by rememberSaveable { mutableStateOf(vm.getApiKey()) }
    var ringtoneLabel by rememberSaveable { mutableStateOf(vm.ringtoneLabel()) }
    val ringtonePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val chosen = res.data?.data
        if (chosen != null) {
            vm.saveAlarmUri(chosen.toString())
            ringtoneLabel = vm.ringtoneLabel()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设置") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PermissionPanel(onRequestNotif)
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("闹铃铃声", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(ringtoneLabel, fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                    }
                    TextButton(onClick = {
                        ringtonePicker.launch(
                            android.content.Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER)
                                .putExtra(
                                    android.media.RingtoneManager.EXTRA_RINGTONE_TYPE,
                                    android.media.RingtoneManager.TYPE_ALARM
                                )
                                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TITLE, "选择提醒铃声")
                        )
                    }) { Text("🎵 选择") }
                    TextButton(onClick = {
                        vm.saveAlarmUri("")
                        ringtoneLabel = vm.ringtoneLabel()
                    }) { Text("恢复默认") }
                }
                Spacer(Modifier.height(12.dp))
                Text("智谱 API Key", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text("API Key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                var testResult by remember { mutableStateOf("") }
                TextButton(onClick = {
                    testResult = vm.testAlarm()
                }) { Text("🔔 测试闹铃（前台测试，App 开着时点）") }
                if (testResult.isNotBlank()) {
                    Text(testResult, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "注：此按钮在 App 前台直接弹页面，必响；真正考验是\"发任务→退出App→等响铃\"，那需要\"后台弹出界面\"权限（见上方小米专属项）",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    "免费获取：open.bigmodel.cn 注册后进入\"API Keys\"创建一个即可。文字模型 GLM-4.5-Flash 和识图模型 GLM-4V-Flash 都是免费档，调用不花钱。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.saveApiKey(key); onDismiss() }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
