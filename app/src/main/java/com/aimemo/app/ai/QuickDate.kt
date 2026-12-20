package com.aimemo.app.ai

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * 轻量本地日期/时间解析，用于快速通道免 AI 提取。
 * 支持：今天/明天/后天、周X/星期X、X点[半]、HH:MM。
 */
object QuickDate {

    private val CN_HOUR = mapOf(
        '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4, '五' to 5,
        '六' to 6, '七' to 7, '八' to 8, '九' to 9, '十' to 10,
    )
    private val CN_DAY = mapOf(
        '一' to DayOfWeek.MONDAY, '二' to DayOfWeek.TUESDAY, '三' to DayOfWeek.WEDNESDAY,
        '四' to DayOfWeek.THURSDAY, '五' to DayOfWeek.FRIDAY,
        '六' to DayOfWeek.SATURDAY, '日' to DayOfWeek.SUNDAY, '天' to DayOfWeek.SUNDAY,
    )

    fun parse(text: String, now: LocalDateTime = LocalDateTime.now()): String? {
        val today = now.toLocalDate()
        // 相对时间：X分钟后 / X小时后 / 半小时后 → 立即换算成绝对时刻（闹钟可用）
        relativeMinutes(text)?.let { mins ->
            if (mins > 0) {
                val t = now.plusMinutes(mins.toLong())
                return "${t.toLocalDate().format(DateTimeFormatter.ISO_DATE)} ${t.format(DateTimeFormatter.ofPattern("HH:mm"))}"
            }
        }
        var date: LocalDate? = when {
            text.contains("今天") || text.contains("今晚") -> today
            text.contains("明天") || text.contains("明早") -> today.plusDays(1)
            text.contains("后天") -> today.plusDays(2)
            else -> null
        }
        if (date == null) {
            Regex("[周星期]\\s*([一二三四五六日天])").find(text)?.let { m ->
                val target = CN_DAY[m.groupValues[1].first()] ?: return@let
                val diff = (target.value - today.dayOfWeek.value + 7) % 7
                date = today.plusDays(diff.toLong())
            }
        }
        if (date == null) return null

        var time: LocalTime? = null
        Regex("(\\d{1,2})\\s*[点点:：]\\s*(半|\\d{1,2}分?)?").find(text)?.let { m ->
            val h = m.groupValues[1].toIntOrNull()
            if (h != null && h in 0..23) {
                val rest = m.groupValues[2]
                val minute = when {
                    rest == null -> 0
                    rest.contains("半") -> 30
                    else -> rest.filter { it.isDigit() }.take(2).toIntOrNull() ?: 0
                }
                time = LocalTime.of(h, minute)
            }
        }
        if (time == null) {
            Regex("([一二两三四五六七八九十])\\s*点\\s*(半)?").find(text)?.let { m ->
                val h = CN_HOUR[m.groupValues[1].first()]
                if (h != null) {
                    val minute = if (m.groupValues[2].isNotEmpty()) 30 else 0
                    time = LocalTime.of(h, minute)
                }
            }
        }

        return if (time != null) {
            "${date!!.format(DateTimeFormatter.ISO_DATE)} ${time!!.format(DateTimeFormatter.ofPattern("HH:mm"))}"
        } else {
            date!!.format(DateTimeFormatter.ISO_DATE)
        }
    }

    private fun relativeMinutes(text: String): Int? {
        Regex("半\\s*[个]?\\s*小时").find(text)?.let { return 30 }
        Regex("([0-9]{1,3})\\s*分钟").find(text)?.let { return it.groupValues[1].toIntOrNull() }
        Regex("([0-9]{1,2})\\s*小时").find(text)?.let { return (it.groupValues[1].toIntOrNull() ?: return null) * 60 }
        Regex("([一二两三四五六七八九十]{1,3})\\s*分钟").find(text)?.let { return cnToInt(it.groupValues[1]) }
        Regex("([一二两三四五六七八九十]{1,3})\\s*小时").find(text)?.let {
            return cnToInt(it.groupValues[1])?.times(60)
        }
        return null
    }

    private fun cnToInt(s: String): Int? {
        if (s.isEmpty()) return null
        if (!s.contains('十')) return if (s.length == 1) CN_DIGIT[s[0]] else null
        val parts = s.split('十')
        val tens = if (parts[0].isEmpty()) 1 else (if (parts[0].length == 1) CN_DIGIT[parts[0][0]] else null) ?: return null
        val ones = if (parts.size > 1 && parts[1].isNotEmpty()) (if (parts[1].length == 1) CN_DIGIT[parts[1][0]] else null) ?: return null else 0
        return tens * 10 + ones
    }

    private val CN_DIGIT = mapOf(
        '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4, '五' to 5,
        '六' to 6, '七' to 7, '八' to 8, '九' to 9, '十' to 10,
    )
}
