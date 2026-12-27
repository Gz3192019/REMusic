package com.re.music.data.ai

import androidx.core.content.edit
import android.content.Context
import com.re.music.data.lyrics.LyricLine
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** OpenAI 兼容 AI 歌曲解读客户端（45 秒读超时适配大模型首 token 较慢的场景；带结果缓存）。 */
class AiExplainClient(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("ai_explain_prefs", Context.MODE_PRIVATE)

    var baseUrl: String
        get() = prefs.getString("base_url", AiExplainModel.DEFAULT_BASE_URL) ?: AiExplainModel.DEFAULT_BASE_URL
        set(v) { prefs.edit { putString("base_url", v.trim()) } }

    var apiKey: String
        get() = prefs.getString("api_key", "") ?: ""
        set(v) { prefs.edit { putString("api_key", v.trim()) } }

    var model: String
        get() = prefs.getString("model", AiExplainModel.DEFAULT_MODEL) ?: AiExplainModel.DEFAULT_MODEL
        set(v) { prefs.edit { putString("model", v.trim()) } }

    suspend fun explain(
        trackKey: String,
        title: String,
        artist: String,
        album: String,
        lines: List<LyricLine>,
    ): String = withContext(Dispatchers.IO) {
        val cacheKey = "${model.trim()}|${baseUrl.trim()}|$trackKey"
        cache[cacheKey]?.let { return@withContext it }
        require(apiKey.isNotBlank()) { "请先在「扩展能力」中填写 AI API Key" }

        val lyricSnippet = lines.map { it.text.trim() }.filter { it.isNotBlank() }.joinToString("\n")
        val body = AiExplainModel.buildBody(model.trim().ifBlank { AiExplainModel.DEFAULT_MODEL }, title, artist, album, lyricSnippet)
        val conn = URL(AiExplainModel.completionUrl(baseUrl)).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 12_000
            conn.readTimeout = 45_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use(BufferedReader::readText).orEmpty()
            if (code !in 200..299) {
                val parsedMsg = runCatching { AiExplainModel.parseReply(text) }.exceptionOrNull()?.message
                throw IllegalStateException("AI 接口 HTTP $code：${parsedMsg ?: text.take(120)}")
            }
            val reply = AiExplainModel.parseReply(text)
            if (cache.size >= 64) cache.clear()
            cache[cacheKey] = reply
            reply
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private val cache = ConcurrentHashMap<String, String>()
    }
}
