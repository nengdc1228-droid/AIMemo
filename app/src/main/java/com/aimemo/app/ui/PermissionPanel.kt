package com.aimemo.app.ui

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

private val OkGreen = Color(0xFF0E8A5F)
private val BadRed = Color(0xFFD94848)

/**
 * 权限检查面板：实时显示每项权限状态，点击跳转对应系统设置。
 * 从系统设置页返回时自动刷新（监听 ON_RESUME）。
 */
@Composable
fun PermissionPanel(onRequestNotif: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) tick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifGranted = remember(tick) {
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    }
    val exactGranted = remember(tick) {
        if (Build.VERSION.SDK_INT < 31) true
        else (context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager)?.canScheduleExactAlarms() ?: true
    }
    val fsiGranted = remember(tick) {
        if (Build.VERSION.SDK_INT < 34) true
        else (context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.canUseFullScreenIntent() ?: true
    }
    val overlayGranted = remember(tick) { Settings.canDrawOverlays(context) }
    // 悬浮窗权限行在非小米 ROM 上同样有意义：多数国产 ROM 允许后台启动活动
    val isMiui = android.os.Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)
    val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
    val alarmCount = remember(tick) { prefs.getInt("count", 0) }
    val nextTrigger = remember(tick) { prefs.getLong("next", 0L) }

    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            "权限检查（闹铃能不能响全靠它们）",
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        PermissionRow(
            label = "通知权限",
            desc = "没有它提醒弹不出来",
            granted = notifGranted,
            buttonText = if (Build.VERSION.SDK_INT >= 33 && !notifGranted) "申请" else "去设置",
        ) {
            if (Build.VERSION.SDK_INT >= 33 && !notifGranted) onRequestNotif()
            else openAppNotificationSettings(context)
        }
        PermissionRow(
            label = "闹钟和提醒（精确闹钟）",
            desc = "没有它闹钟时间不准、可能延迟",
            granted = exactGranted,
            buttonText = "去设置",
        ) {
            if (Build.VERSION.SDK_INT >= 31) {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }.onFailure { openAppDetails(context) }
            }
        }
        if (Build.VERSION.SDK_INT >= 34) {
            PermissionRow(
                label = "全屏闹钟",
                desc = "锁屏时也能弹出全屏响铃页面",
                granted = fsiGranted,
                buttonText = "去设置",
            ) {
                runCatching {
                    context.startActivity(
                        Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT", Uri.parse("package:${context.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }.onFailure { openAppDetails(context) }
            }
        }
        PermissionRow(
            label = if (isMiui) "悬浮窗权限（小米手机必开）" else "悬浮窗权限（后台弹闹钟的兜底方案）",
            desc = if (isMiui) "MIUI 拦截全屏闹铃的兜底方案，开后闹铃页面可从后台直接弹出"
                   else "开启后闹钟页面可从后台直接弹出，比全屏意图更可靠",
            granted = overlayGranted,
            buttonText = "去设置",
        ) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }.onFailure { openAppDetails(context) }
        }
        PermissionRow(
            label = "后台弹出界面 + 锁屏显示（国产 ROM 必开）",
            desc = "退出App/锁屏后还能弹闹钟页面。小米：应用信息→权限管理→\"后台弹出界面\"\"锁屏显示\"始终允许；荣耀/华为：应用信息→电池→启动管理→关闭自动管理→手动允许\"后台活动/关联启动/锁屏显示\"；OPPO/vivo 同小米类似",
            granted = null,
            buttonText = "应用信息",
        ) { openAppDetails(context) }

        PermissionRow(
            label = "自启动 + 省电无限制",
            desc = "小米/华为等会杀后台掐掉闹钟：应用信息 → 自启动开启、省电策略选无限制",
            granted = null,
            buttonText = "应用信息",
        ) { openAppDetails(context) }

        // 闹钟排定状态：调度是否成功，一眼可见
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Text("闹钟排定状态", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                when {
                    alarmCount == 0 -> "当前没有已排定的闹钟。发一条带具体时间的任务（如\"10分钟后提醒我\"）后，这里应显示 1 个"
                    nextTrigger == 0L -> "已排 $alarmCount 个闹钟"
                    else -> "已排 $alarmCount 个闹钟，下次响铃：" +
                        java.time.Instant.ofEpochMilli(nextTrigger)
                            .atZone(java.time.ZoneId.systemDefault())
                            .format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm"))
                },
                fontSize = 12.sp,
                color = if (alarmCount > 0) OkGreen else Color(0xFFB3541E),
            )
        }
    }
}

@Composable
private fun PermissionRow(
    label: String,
    desc: String,
    granted: Boolean?,
    buttonText: String,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    ) {
        Text(
            when (granted) { true -> "✓"; false -> "✗"; null -> "…" },
            color = when (granted) { true -> OkGreen; false -> BadRed; null -> Color(0xFFE8913A) },
            fontSize = 16.sp,
        )
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(desc, fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
        }
        TextButton(onClick = onClick) { Text(buttonText, fontSize = 13.sp) }
    }
}

private fun openAppNotificationSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.onFailure { openAppDetails(context) }
}

private fun openAppDetails(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}
