package com.aimemo.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.aimemo.app.MainActivity
import com.aimemo.app.R
import com.aimemo.app.data.Task
import com.aimemo.app.data.TaskDatabase
import kotlinx.coroutines.runBlocking

/**
 * 桌面小组件：原生 RemoteViews 实现，显示未完成待办清单。
 */
class TaskWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { render(context, appWidgetManager, it) }
    }

    companion object {
        /** 数据变化后由 App 主动调用刷新 */
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, TaskWidgetProvider::class.java))
            ids.forEach { render(context, manager, it) }
        }

        private fun render(context: Context, manager: AppWidgetManager, appWidgetId: Int) {
            val tasks = runBlocking { TaskDatabase.get(context).taskDao().pendingList() }
            val views = RemoteViews(context.packageName, R.layout.widget_layout)

            views.setTextViewText(R.id.widget_count, "${tasks.size} 条未完成")
            if (tasks.isEmpty()) {
                views.setViewVisibility(R.id.task_list, View.GONE)
                views.setViewVisibility(R.id.widget_empty, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.task_list, View.VISIBLE)
                views.setViewVisibility(R.id.widget_empty, View.GONE)
                views.setRemoteAdapter(R.id.task_list, Intent(context, TaskWidgetService::class.java))
            }

            val openIntent = PendingIntent.getActivity(
                context,
                appWidgetId,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_header, openIntent)
            views.setPendingIntentTemplate(R.id.task_list, openIntent)

            manager.updateAppWidget(appWidgetId, views)
        }
    }
}

class TaskWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = TaskFactory(applicationContext)

    private class TaskFactory(private val context: Context) : RemoteViewsFactory {
        private var tasks: List<Task> = emptyList()

        override fun onCreate() {
            tasks = load()
        }

        override fun onDataSetChanged() {
            tasks = load()
        }

        override fun onDestroy() {}

        override fun getCount() = tasks.size

        override fun getViewAt(position: Int): RemoteViews {
            val task = tasks[position]
            return RemoteViews(context.packageName, R.layout.widget_item).apply {
                setTextViewText(R.id.item_dot, "●")
                setTextColor(R.id.item_dot, priorityColor(task.priority))
                setTextViewText(R.id.item_title, task.title)
            }
        }

        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 1
        override fun getItemId(position: Int) = tasks[position].id
        override fun hasStableIds() = true

        private fun load(): List<Task> =
            runBlocking { TaskDatabase.get(context).taskDao().pendingList() }
    }
}

private fun priorityColor(p: Int): Int = when (p.coerceIn(0, 2)) {
    0 -> 0xFFD94848.toInt()
    1 -> 0xFFE8913A.toInt()
    else -> 0xFF8A9AA0.toInt()
}
