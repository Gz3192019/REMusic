package com.re.music.play.web

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import org.json.JSONArray
import org.json.JSONObject

/** 局域网网页遥控纯 JVM 协议与内嵌单页（无外部依赖，便于单测）。 */
object WebRemoteModel {

    const val DEFAULT_PORT = 18880

    val allowedCommands = setOf("toggle", "play", "pause", "next", "prev", "seek", "jump")

    fun parseQuery(rawUri: String): Map<String, String> {
        val idx = rawUri.indexOf('?')
        if (idx < 0 || idx + 1 >= rawUri.length) return emptyMap()
        val qs = rawUri.substring(idx + 1).substringBefore('#')
        val out = LinkedHashMap<String, String>()
        for (part in qs.split('&')) {
            if (part.isBlank()) continue
            val eq = part.indexOf('=')
            val k = if (eq >= 0) part.substring(0, eq) else part
            val v = if (eq >= 0) part.substring(eq + 1) else ""
            runCatching {
                out[URLDecoder.decode(k, "UTF-8")] = URLDecoder.decode(v, "UTF-8")
            }
        }
        return out
    }

    fun isAuthorized(expectedToken: String, query: Map<String, String>): Boolean =
        expectedToken.isNotBlank() && query["token"] == expectedToken

    fun parseCommand(query: Map<String, String>): Pair<String, Long> {
        val cmd = query["cmd"].orEmpty().trim().lowercase()
        if (cmd !in allowedCommands) return "" to 0L
        return cmd to (query["value"]?.toLongOrNull() ?: 0L)
    }

    fun stateJson(
        hasTrack: Boolean,
        title: String,
        artist: String,
        isPlaying: Boolean,
        positionMs: Long,
        durationMs: Long,
        queueTitles: List<String>,
        curIndex: Int = -1,
    ): String {
        val q = JSONArray()
        queueTitles.forEach { q.put(it) }
        return JSONObject()
            .put("ok", true)
            .put("hasTrack", hasTrack)
            .put("title", title)
            .put("artist", artist)
            .put("isPlaying", isPlaying)
            .put("positionMs", positionMs.coerceAtLeast(0L))
            .put("durationMs", durationMs.coerceAtLeast(0L))
            .put("queue", q)
            .put("curIndex", curIndex)
            .toString()
    }

    val INDEX_HTML: String = """<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
<title>REmusic 局域网遥控</title>
<style>
body{margin:0;background:#121316;color:#f3f4f6;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",sans-serif;padding:24px 18px}
.card{max-width:520px;margin:0 auto;background:#1d1f24;border-radius:20px;padding:22px}
h2{font-size:18px;margin:0 0 18px;font-weight:600;color:#a78bfa}
.title{font-size:24px;font-weight:700;line-height:1.35}
.artist{font-size:15px;color:#9ca3af;margin-top:6px}
.row{display:flex;gap:12px;margin-top:20px}
button{flex:1;background:#2a2d35;color:#fff;border:none;border-radius:14px;padding:14px 8px;font-size:15px;font-weight:600}
button.primary{background:#7c3aed}
input[type=range]{width:100%;margin-top:22px}
.meta{display:flex;justify-content:space-between;color:#9ca3af;font-size:12px;margin-top:6px}
.q{margin-top:22px}
.qitem{padding:10px 12px;border-bottom:1px solid #2a2d35;color:#d1d5db;font-size:13px;cursor:pointer}
.qitem.cur{color:#a78bfa;font-weight:600}
.err{color:#f87171;font-size:13px;margin-top:10px}
</style>
</head>
<body>
<div class="card">
<h2>REmusic 局域网网页遥控</h2>
<div class="title" id="title">未在播放</div>
<div class="artist" id="artist">连接中…</div>
<input type="range" id="seek" min="0" max="1000" value="0">
<div class="meta"><span id="pos">00:00</span><span id="dur">00:00</span></div>
<div class="row">
<button onclick="cmd('prev')">上一首</button>
<button class="primary" id="playBtn" onclick="cmd('toggle')">播放/暂停</button>
<button onclick="cmd('next')">下一首</button>
</div>
<div class="err" id="err"></div>
<div class="q" id="queue"></div>
</div>
<script>
const token = new URLSearchParams(location.search).get('token') || '';
let dragging = false;
const seek = document.getElementById('seek');
seek.addEventListener('input', () => { dragging = true; });
seek.addEventListener('change', () => {
  const dur = window._dur || 0;
  if (dur > 0) cmd('seek', Math.floor(seek.value / 1000 * dur));
  setTimeout(() => { dragging = false; }, 300);
});
function fmt(ms){const s=Math.floor(ms/1000);return String(Math.floor(s/60)).padStart(2,'0')+':'+String(s%60).padStart(2,'0');}
function cmd(c, v){
  fetch('/api/cmd?token='+encodeURIComponent(token)+'&cmd='+c+'&value='+(v||0), {method:'POST'})
    .then(r=>r.json()).then(()=>{ if(c!=='seek') refresh(); }).catch(e=>{document.getElementById('err').textContent='连接失败: '+e;});
}
function refresh(){
  if(!token){document.getElementById('err').textContent='链接缺少 token 参数，请扫描 App 内二维码访问。';return;}
  fetch('/api/state?token='+encodeURIComponent(token)).then(r=>r.json()).then(d=>{
    document.getElementById('err').textContent='';
    document.getElementById('title').textContent = d.hasTrack ? d.title : '未在播放';
    document.getElementById('artist').textContent = d.artist || '';
    document.getElementById('playBtn').textContent = d.isPlaying ? '暂停' : '播放';
    window._dur = d.durationMs || 0;
    document.getElementById('pos').textContent = fmt(d.positionMs||0);
    document.getElementById('dur').textContent = fmt(d.durationMs||0);
    if(!dragging && d.durationMs>0) seek.value = Math.floor(d.positionMs/d.durationMs*1000);
    const q = document.getElementById('queue'); q.innerHTML='';
    (d.queue||[]).forEach((t,i)=>{
      const div=document.createElement('div'); div.className='qitem'+(d.curIndex===i?' cur':'');
      div.textContent=(i+1)+'. '+t; div.onclick=()=>cmd('jump', i); q.appendChild(div);
    });
  }).catch(e=>{document.getElementById('err').textContent='网络错误: '+e;});
}
refresh(); setInterval(refresh, 1500);
</script>
</body>
</html>"""
}
