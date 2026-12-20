package com.aimemo.app.ai

import com.google.gson.Gson
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ParsedTask(
    val title: String = "",
    val deadline: String = "",
    val priority: Int = 1,
    val note: String = "",
)

/**
 * 调用智谱模型从文字/图片中提炼待办事项。
 */
class TaskExtractor(private val client: ZhipuClient) {

    private val gson = Gson()

    private fun systemPrompt(): String {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())
        return """
            你是用户的私人待办事项提取助手。今天日期：$today。
            用户会发来一段随手记的话、一条聊天记录或一张图片，请从中提取出用户需要去行动的待办事项。

            规则：
            1. 只提取需要用户行动的事项：要做的事、要回复的人、要买的东西、要赴的约、要交的材料等。闲聊、感想、通知性的广告忽略。
            2. 一件事拆成一条；没有待办事项时输出 []。
            3. 严格输出 JSON 数组，不要输出任何解释文字、markdown 代码块标记以外的内容。每项格式：
               {"title":"简短任务标题（10字以内）","deadline":"YYYY-MM-DD 或 YYYY-MM-DD HH:mm","priority":1,"note":"关键补充信息，如地点、人名、具体要求"}
            4. priority：0=紧急重要（有明确期限或用户语气强调）、1=普通、2=不急。从语境推断，无法判断用 1。
            5. 凡能推断出具体时刻（如 10:30、下午3点、晚上8点），deadline 必须精确到时分，格式 "YYYY-MM-DD HH:mm"（系统会用它安排闹钟提醒）；只有日期没有时刻才用 "YYYY-MM-DD"。
            6. 从语境推断日期时间（如"周五前"、"明天下午"、"下周日10:30-12:30"，取开始时间），结合今天日期换算成绝对日期；推断不出就用空字符串，不要编造。
        """.trimIndent()
    }

    /** 文字提取（语音转写、粘贴文本、系统分享的文字） */
    fun extractFromText(input: String): List<ParsedTask> {
        val content = client.chat(
            "glm-4.5-flash",
            listOf(
                ZhipuClient.ChatMessage("system", systemPrompt()),
                ZhipuClient.ChatMessage("user", input),
            )
        )
        return parse(content)
    }

    /** 第一步：识图模型只负责转录图片文字（glm-4v-flash 擅长认字，不擅长任务提取） */
    fun transcribeImage(base64Image: String, mimeType: String): String {
        val dataUrl = "data:$mimeType;base64,$base64Image"
        return client.chat(
            "glm-4v-flash",
            listOf(
                ZhipuClient.ChatMessage(
                    "user",
                    listOf(
                        ZhipuClient.ContentPart(
                            type = "text",
                            text = "请逐字转录这张图片中的全部文字，完整保留时间、日期、地点、人名、教室、数字等关键信息。只输出转录的文字内容，不要做任何解释或总结。"
                        ),
                        ZhipuClient.ContentPart(type = "image_url", imageUrl = ZhipuClient.ImageUrl(dataUrl)),
                    )
                ),
            )
        ).trim()
    }

    private fun parse(raw: String): List<ParsedTask> {
        val s = raw.trim()
        val start = s.indexOf('[')
        val end = s.lastIndexOf(']')
        if (start < 0 || end <= start) return emptyList()
        return try {
            gson.fromJson(s.substring(start, end + 1), Array<ParsedTask>::class.java)
                .filter { it.title.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
