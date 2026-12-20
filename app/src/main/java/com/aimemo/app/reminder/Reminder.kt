package com.aimemo.app.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.aimemo.app.MainActivity
import com.aimemo.app.R
import com.aimemo.app.data.Task
import com.aimemo.app.data.TaskDatabase
import kotlinx.coroutines.runBlocking
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 有精确时间（yyyy-MM-dd HH:mm）的待办 → 开始前 5 分钟系统闹钟提醒 */
private const val CHANNEL = "reminders_v2"

object ReminderScheduler {

    private const val LEAD_MINUTES = 5L
    private const val PREF = "reminders"
    private const val KEY_IDS = "scheduled_ids"
    private const val KEY_COUNT = "count"
    private const val KEY_NEXT = "next"

    /** 点系统闹钟通知跳回 App 的展示 Intent */
    private fun showIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context, 0,
            Intent(context, com.aimemo.app.MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun scheduleAll(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)

        // 先取消之前排的所有闹钟（任务可能已完成/删除/改期）
        prefs.getStringSet(KEY_IDS, emptySet())?.forEach { idStr ->
            val id = idStr.toIntOrNull() ?: return@forEach
            // 取消时 taskId 无意义（PendingIntent 匹配只看 requestCode 和 Intent 组件），传 -1 占位
            am.cancel(alarmIntent(context, id, -1L))
        }

        val tasks = runBlocking { TaskDatabase.get(context).taskDao().pendingList() }
        val now = System.currentTimeMillis()
        val scheduled = mutableSetOf<String>()
        var nextTrigger = Long.MAX_VALUE
        tasks.forEach { task ->
            val deadlineMillis = deadlineAt(task) ?: return@forEach
            if (deadlineMillis <= now) return@forEach
            // 开始前5分钟触发；如果已经不足5分钟（如"2分钟后提醒"），改为立即触发
            val triggerAt = maxOf(deadlineMillis - LEAD_MINUTES * 60_000, now + 10_000)
            val pi = alarmIntent(context, task.id.toInt(), task.id)
            // setAlarmClock = 系统时钟同款 API，MIUI 白名单放行，比 setExactAndAllowWhileIdle 可靠得多
            val ok = runCatching {
                am.setAlarmClock(
                    AlarmManager.AlarmClockInfo(triggerAt, showIntent(context)),
                    pi
                )
            }.isSuccess
            if (!ok) {
                val canExact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
                if (canExact) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                } else {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                }
            }
            scheduled.add(task.id.toString())
            if (triggerAt < nextTrigger) nextTrigger = triggerAt
        }
        prefs.edit()
            .putStringSet(KEY_IDS, scheduled)
            .putInt(KEY_COUNT, scheduled.size)
            .putLong(KEY_NEXT, if (scheduled.isEmpty()) 0L else nextTrigger)
            .apply()
    }

    private fun deadlineAt(task: Task): Long? {
        val time = try {
            LocalDateTime.parse(task.deadline.take(16), DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
        } catch (_: Exception) {
            null // 只有日期没有时刻的不设闹钟
        } ?: return null
        return time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    private fun alarmIntent(context: Context, requestCode: Int, taskId: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, AlarmReceiver::class.java).putExtra("task_id", taskId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            // 注册时 putExtra 塞的是 Long，必须用 getLongExtra 读，用 getIntExtra 会因类型不匹配拿到默认值 -1
            val idLong = intent.getLongExtra("task_id", -1L)
            if (idLong < 0) {
                // 可见化诊断：广播到了但没带 id
                postNotification(context, Task(id = -2, title = "⚠️ 调试：广播收到但 task_id=$idLong", deadline = ""))
                return
            }
            val task = runBlocking { TaskDatabase.get(context).taskDao().byId(idLong) }
            if (task == null) {
                postNotification(context, Task(id = -2, title = "⚠️ 调试：任务#$idLong 在数据库中不存在（可能已被完成/删除）", deadline = ""))
                return
            }
            postNotification(context, task)
            // 双保险：有悬浮窗权限时直接弹出全屏闹钟页面（MIUI 上比全屏意图可靠）
            runCatching {
                context.startActivity(
                    Intent(context, AlarmActivity::class.java)
                        .putExtra("task_id", idLong)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        } catch (e: Exception) {
            // 可见化诊断：接收器内部异常直接弹出来，不再静默
            runCatching {
                postNotification(
                    context,
                    Task(id = -2, title = "⚠️ 闹钟接收器异常", deadline = e.toString().take(150))
                )
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            ReminderScheduler.scheduleAll(context)
        }
    }
}

internal fun postNotification(context: Context, task: Task) {
    if (Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
        android.content.pm.PackageManager.PERMISSION_GRANTED
    ) return

    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (Build.VERSION.SDK_INT >= 26) {
        // 渠道显式指定闹钟铃声：即使被降级为横幅通知也会大声响
        val alarmSound = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
        val attrs = android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_ALARM)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "待办闹钟提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(alarmSound, attrs)
                setBypassDnd(true)
                enableVibration(true)
            }
        )
    }
    // 全屏闹钟意图：锁屏/后台也能直接弹出闹钟页面
    val fullScreen = PendingIntent.getActivity(
        context, task.id.toInt(),
        Intent(context, AlarmActivity::class.java).putExtra("task_id", task.id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val open = PendingIntent.getActivity(
        context, task.id.toInt(),
        Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(R.mipmap.ic_launcher)
        .setContentTitle("⏰ ${task.title}")
        .setContentText(if (task.deadline.isNotBlank()) "时间：${task.deadline}" else "")
        .setPriority(NotificationCompat.PRIORITY_MAX)
        .setCategory(NotificationCompat.CATEGORY_ALARM)
        .setFullScreenIntent(fullScreen, true)
        .setContentIntent(open)
        .setAutoCancel(true)
        .build()
    manager.notify(task.id.toInt(), notification)
}
