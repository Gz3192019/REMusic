package com.re.music.data.ai

import org.json.JSONArray
import org.json.JSONObject

/** OpenAI 兼容 `/chat/completions` 协议纯 JVM 组装与解析。 */
object AiExplainModel {

    const val DEFAULT_BASE_URL = "https://api.deepseek.com/v1"
    const val DEFAULT_MODEL = "deepseek-chat"

    fun completionUrl(baseUrl: String): String {
        val clean = baseUrl.trim().trimEnd('/')
        return if (clean.endsWith("/chat/completions")) clean else "$clean/chat/completions"
    }

    fun buildBody(model: String, title: String, artist: String, album: String, lyrics: String): String {
        val lyricPart = if (lyrics.isBlank()) "（暂无歌词文本）" else lyrics.take(1_200)
        val userPrompt = buildString {
            append("歌曲：《").append(title).append("》\n")
            append("歌手：").append(artist).append("\n")
            if (album.isNotBlank()) append("专辑：").append(album).append("\n")
            append("部分歌词：\n").append(lyricPart)
        }
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content",
                "你是一位专业、简洁的音乐编辑。请基于给出的歌曲名、歌手和歌词片段，用中文写一段不超过260字的歌曲解读，分三部分：" +
                    "①曲风与编曲气质 ②歌词意象与情绪表达 ③适合什么时候听。不要编造未经核实的创作背景数据，不要客套开场白。"))
            .put(JSONObject().put("role", "user").put("content", userPrompt))
        return JSONObject()
            .put("model", model)
            .put("messages", messages)
            .put("temperature", 0.7)
            .toString()
    }

    /** 解析 OpenAI 兼容响应；若平台返回 error 字段则抛出带消息异常。 */
    fun parseReply(raw: String): String {
        val root = JSONObject(raw)
        val err = root.optJSONObject("error")
        if (err != null) {
            val msg = err.optString("message").ifBlank { "接口返回错误" }
            throw IllegalStateException(msg.take(200))
        }
        val choices = root.optJSONArray("choices") ?: throw IllegalStateException("响应缺少 choices 字段")
        if (choices.length() == 0) throw IllegalStateException("接口未返回候选回复")
        val content = choices.optJSONObject(0)?.optJSONObject("message")?.optString("content").orEmpty().trim()
        if (content.isEmpty()) throw IllegalStateException("回复内容为空")
        return content
    }
}
