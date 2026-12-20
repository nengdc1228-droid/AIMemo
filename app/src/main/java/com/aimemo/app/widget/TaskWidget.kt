package com.aimemo.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LazyColumn
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.clickable
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.defaultWeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.aimemo.app.MainActivity
import com.aimemo.app.data.Task
import com.aimemo.app.data.TaskDatabase

class TaskWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TaskWidget()
}

class TaskWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val tasks = TaskDatabase.get(context).taskDao().pendingList()
        provideContent {
            GlanceTheme {
                WidgetContent(tasks)
            }
        }
    }
}

private val WidgetBg = Color(0xFFFFFFFF)
private val WidgetText = Color(0xFF1F2529)
private val WidgetMuted = Color(0xFF6B7378)
private val WidgetBrand = Color(0xFF0E8A5F)

@Composable
private fun WidgetContent(tasks: List<Task>) {
    val context = LocalContext.current
    val openApp = actionStartActivity(Intent(context, MainActivity::class.java))
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(WidgetBg))
            .cornerRadius(14.dp)
            .padding(10.dp)
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth().clickable(openApp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("AI备忘", style = TextStyle(color = ColorProvider(WidgetBrand), fontWeight = FontWeight.Bold, fontSize = 14.sp))
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text("${tasks.size} 条未完成", style = TextStyle(color = ColorProvider(WidgetMuted), fontSize = 12.sp))
        }
        Spacer(modifier = GlanceModifier.height(6.dp))
        if (tasks.isEmpty()) {
            Text(
                "没有待办，点这里记一条",
                modifier = GlanceModifier.clickable(openApp),
                style = TextStyle(color = ColorProvider(WidgetMuted), fontSize = 13.sp),
            )
        } else {
            LazyColumn(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                items(count = tasks.size) { idx ->
                    val task = tasks[idx]
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clickable(openApp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "●",
                            style = TextStyle(color = ColorProvider(priorityColor(task.priority)), fontSize = 11.sp),
                        )
                        Spacer(modifier = GlanceModifier.width(6.dp))
                        Text(
                            task.title,
                            maxLines = 1,
                            style = TextStyle(color = ColorProvider(WidgetText), fontSize = 13.sp),
                        )
                    }
                }
            }
        }
    }
}

private fun priorityColor(p: Int): Color = when (p.coerceIn(0, 2)) {
    0 -> Color(0xFFD94848)
    1 -> Color(0xFFE8913A)
    else -> Color(0xFF8A9AA0)
}
