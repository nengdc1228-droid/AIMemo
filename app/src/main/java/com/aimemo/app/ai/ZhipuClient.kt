package com.aimemo.app.ai

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * 智谱开放平台聊天接口客户端。
 * 免费模型：glm-4.5-flash（文字）、glm-4v-flash（图片理解）。
 */
class ZhipuClient(private val apiKey: String) {

    private val gson = Gson()
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    /** content 为 String（纯文字）或 List<ContentPart>（图文混合） */
    data class ChatMessage(val role: String, val content: Any)

    data class ContentPart(
        val type: String,
        val text: String? = null,
        @SerializedName("image_url") val imageUrl: ImageUrl? = null,
    )

    data class ImageUrl(val url: String)

    private data class ChatRequest(
        val model: String,
        val messages: List<ChatMessage>,
        val temperature: Double = 0.2,
    )

    private data class ResponseMessage(val content: String? = null)
    private data class Choice(val message: ResponseMessage? = null)
    private data class ChatResponse(val choices: List<Choice>? = null)

    fun chat(model: String, messages: List<ChatMessage>): String {
        val body = gson.toJson(ChatRequest(model, messages))
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url("https://open.bigmodel.cn/api/paas/v4/chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .post(body)
            .build()
        client.newCall(request).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("智谱 API 返回 ${resp.code}：${text.take(300)}")
            }
            val parsed = gson.fromJson(text, ChatResponse::class.java)
            return parsed.choices?.firstOrNull()?.message?.content.orEmpty()
        }
    }
}
