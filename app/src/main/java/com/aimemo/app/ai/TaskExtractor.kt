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
               {"title":"简短任务标题（10字以内）","deadline":"YYYY-MM-DD 或空字符串","priority":1,"note":"关键补充信息，如地点、人名、具体要求"}
            4. priority：0=紧急重要（有明确期限或用户语气强调）、1=普通、2=不急。从语境推断，无法判断用 1。
            5. 从语境推断截止日期（如"周五前"、"明天下午"），换算成绝对日期；推断不出就用空字符串，不要编造。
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

    /** 图片提取（截图、拍照），free 模型 glm-4v-flash */
    fun extractFromImage(base64Image: String, mimeType: String): List<ParsedTask> {
        val dataUrl = "data:$mimeType;base64,$base64Image"
        val content = client.chat(
            "glm-4v-flash",
            listOf(
                ZhipuClient.ChatMessage(
                    "user",
                    listOf(
                        ZhipuClient.ContentPart(
                            type = "text",
                            text = "请先识别这张图片中的文字和关键信息，然后按系统设定提取其中的待办事项。"
                        ),
                        ZhipuClient.ContentPart(type = "image_url", imageUrl = ZhipuClient.ImageUrl(dataUrl)),
                    )
                ),
            )
        )
        return parse(content)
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
