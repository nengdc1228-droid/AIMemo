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

data class ExtractionResult(
    val tasks: List<ParsedTask>,
    val reason: String? = null,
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
            用户会发来一段随手记的话、一条聊天记录、一条通知，请从中提取出用户需要去行动的待办事项。

            规则：
            1. 需要用户行动的事项都算待办：要做的事、要回复的人、要买的东西、要赴的约、要交的材料。注意：收到的通知/公告里，收信人被要求做的动作也是待办（如"收到回复"→回复确认；"课程调至下周日10:30"→按时上课）。纯广告、闲聊、感想忽略。
            2. 一件事拆成一条。每个待办必须交代清楚：做什么（title/note）、什么时候完成（deadline，尽量精确到时分）。
            3. 严格输出 JSON 对象（不要输出数组，不要额外解释），格式：
               {"todos":[{"title":"简短任务标题（10字以内）","deadline":"YYYY-MM-DD HH:mm 或 YYYY-MM-DD 或 空","priority":1,"note":"关键补充信息，如地点、人名、具体要求"}],"reason":""}
               reason 字段：todos 非空时留空；todos 为空时必填，用一两句话说明为什么没有提取到待办、缺少什么信息、用户补充什么就能提取。
            4. priority：0=紧急重要（有明确期限或用户语气强调）、1=普通、2=不急。从语境推断，无法判断用 1。
            5. 凡能推断出具体时刻（如 10:30、下午3点、晚上8点），deadline 必须精确到时分，格式 "YYYY-MM-DD HH:mm"（系统会用它安排闹钟提醒）；只有日期没有时刻才用 "YYYY-MM-DD"。
            6. 从语境推断日期时间（如"周五前"、"明天下午"、"下周日10:30-12:30"取开始时间），结合今天日期换算成绝对日期；推断不出就用空字符串，不要编造。
        """.trimIndent()
    }

    /** 文字提取（语音转写、粘贴文本、系统分享的文字） */
    fun extractFromText(input: String): ExtractionResult {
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

    private fun parse(raw: String): ExtractionResult {
        val s = raw.trim()
        // 优先解析对象 {"todos": [...], "reason": "..."}
        val objStart = s.indexOf('{')
        val objEnd = s.lastIndexOf('}')
        if (objStart in 0 until objEnd) {
            try {
                val dto = gson.fromJson(s.substring(objStart, objEnd + 1), ExtractionDto::class.java)
                val tasks = (dto.todos ?: emptyArray()).filter { it.title.isNotBlank() }
                return ExtractionResult(tasks, dto.reason?.trim()?.takeIf { it.isNotEmpty() })
            } catch (_: Exception) { }
        }
        // 兼容模型直接输出数组的情况
        val start = s.indexOf('[')
        val end = s.lastIndexOf(']')
        if (start in 0 until end) {
            return try {
                val tasks = gson.fromJson(s.substring(start, end + 1), Array<ParsedTask>::class.java)
                    .filter { it.title.isNotBlank() }
                ExtractionResult(tasks)
            } catch (_: Exception) {
                ExtractionResult(emptyList())
            }
        }
        return ExtractionResult(emptyList(), "AI 返回的内容无法解析，请再发一次试试")
    }

    private class ExtractionDto(
        val todos: Array<ParsedTask>? = null,
        val reason: String? = null,
    )
}
