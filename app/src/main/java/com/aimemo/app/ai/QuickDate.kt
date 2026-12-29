package com.aimemo.app.ai

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * 轻量本地日期/时间解析，用于快速通道免 AI 提取。
 * 支持：今天/明天/后天、周X/星期X、上午/中午/下午/晚上 + X点[半/X分]（阿拉伯或中文数字）、HH:MM。
 * 无日期词但有具体时刻时默认今天（已过则顺延到明天）。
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
    private val CN_NUM = Regex("[一二两三四五六七八九十]{1,3}")
    private val TIME_REGEX = Regex(
        "(上午|早上|早晨|中午|下午|傍晚|晚上|夜里)?\\s*" +
            "(\\d{1,2}|[一二两三四五六七八九十]{1,3})\\s*[点时:：]\\s*" +
            "(半|\\d{1,2}|[一二两三四五六七八九十]{1,3})?\\s*分?"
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
            text.contains("今天") || text.contains("今日") || text.contains("今晚") -> today
            text.contains("明天") || text.contains("明日") || text.contains("明早") -> today.plusDays(1)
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

        // 时间解析（带时段前缀的 12 小时制 + 中文/阿拉伯数字）
        var time: LocalTime? = null
        TIME_REGEX.find(text)?.let { m ->
            val period = m.groupValues[1]
            val hourStr = m.groupValues[2]
            val h = hourStr.toIntOrNull() ?: cnToInt(hourStr)
            if (h != null && h in 0..23) {
                val minStr = m.groupValues[3]
                val minute = when {
                    minStr.isEmpty() -> 0
                    minStr.contains("半") -> 30
                    else -> minStr.toIntOrNull() ?: cnToInt(minStr) ?: 0
                }
                var hh = h
                when (period) {
                    "中午" -> if (h in 1..2) hh = h + 12
                    "下午", "傍晚" -> if (h <= 11) hh = h + 12
                    "晚上", "夜里" -> if (h <= 11) hh = h + 12
                }
                time = LocalTime.of(hh.coerceAtMost(23), minute.coerceAtMost(59))
            }
        }

        if (date == null && time != null) {
            // 没写日期但写了时刻：默认今天，时刻已过则顺延明天
            date = if (now.toLocalTime() >= time) today.plusDays(1) else today
        }
        if (date == null) return null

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
