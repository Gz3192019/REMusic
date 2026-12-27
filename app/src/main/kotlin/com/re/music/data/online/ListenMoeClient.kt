package com.re.music.data.online

import com.re.music.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object ListenMoeClient {
    suspend fun recentSongs(channel: ListenMoeModel.Channel): List<ListenMoeModel.SongInfo> = withContext(Dispatchers.IO) {
        val body = ListenMoeModel.queryBody(channel.kpopFlag).toByteArray(Charsets.UTF_8)
        val resp = Http.execute(
            ListenMoeModel.GRAPHQL_URL,
            method = "POST",
            tier = Http.Tier.API,
            contentType = "application/json",
            body = body,
        )
        if (resp.code !in 200..299) throw IllegalStateException("LISTEN.moe HTTP ${resp.code}")
        ListenMoeModel.parseRecent(resp.text)
    }
}
