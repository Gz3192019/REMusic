package com.re.music.play.web

import android.app.Service
import android.os.Handler
import android.os.Looper
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ThreadFactory
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * 局域网网页遥控（第 10 口）：JDK ServerSocket 实现，零新增依赖。
 *
 * - 只暴露三个固定路由（`/` 静态页面、`/api/state`、`/api/cmd`），不映射任何磁盘文件，防目录穿越。
 * - `/api` 接口必须带正确 token；所有 Player 操作统一 `Handler(MainLooper)` 切回主线程执行。
 * - 连接池限制并发 16 线程，避免局域网内异常并发连接耗尽资源。
 */
class WebRemoteServer(
    private val service: Service,
    private val token: String,
    private val onCommand: (cmd: String, value: Long) -> Unit,
    private val stateProvider: () -> String,
) {
    private val running = AtomicBoolean(false)
    @Volatile private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val pool = ThreadPoolExecutor(
        2, 16, 30L, TimeUnit.SECONDS, LinkedBlockingQueue(64),
        ThreadFactory { r -> Thread(r, "RemusicWebRemoteWorker").apply { isDaemon = true } },
    )
    private val mainHandler = Handler(Looper.getMainLooper())

    val boundPort: Int get() = serverSocket?.localPort ?: 0
    val isRunning: Boolean get() = running.get()

    fun start(preferredPort: Int = WebRemoteModel.DEFAULT_PORT): Boolean {
        if (running.get()) return true
        var socket: ServerSocket? = null
        for (port in preferredPort until (preferredPort + 20)) {
            val candidate = runCatching {
                ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(port))
                }
            }.getOrNull()
            if (candidate != null) {
                socket = candidate
                break
            }
        }
        if (socket == null) return false
        serverSocket = socket
        running.set(true)
        acceptThread = Thread {
            while (running.get()) {
                try {
                    val client = socket.accept()
                    pool.execute { runCatching { handle(client) } }
                } catch (_: Exception) {
                    if (!running.get()) break
                }
            }
        }.apply { isDaemon = true; name = "RemusicWebRemoteAccept"; start() }
        return true
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        pool.shutdownNow()
    }

    private fun handle(socket: Socket) {
        socket.soTimeout = 5_000
        socket.use { s ->
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) return
            val pathPart = parts[1].substringBefore('#')
            val path = pathPart.substringBefore('?')

            var contentLength = 0
            var line: String? = reader.readLine()
            while (line != null && line.isNotEmpty()) {
                val lower = line.lowercase()
                if (lower.startsWith("content-length:")) {
                    contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
                }
                line = reader.readLine()
            }
            if (contentLength in 1..65_536) {
                val buf = CharArray(contentLength)
                var off = 0
                while (off < contentLength) {
                    val r = reader.read(buf, off, contentLength - off)
                    if (r < 0) break
                    off += r
                }
            }

            when {
                path == "/" || path == "/index.html" -> respond(s.getOutputStream(), 200, "text/html;charset=utf-8", WebRemoteModel.INDEX_HTML)
                path == "/api/state" -> {
                    val q = WebRemoteModel.parseQuery(pathPart)
                    if (!WebRemoteModel.isAuthorized(token, q)) {
                        respond(s.getOutputStream(), 403, "application/json;charset=utf-8", "{\"ok\":false,\"error\":\"unauthorized\"}")
                    } else {
                        val latch = CountDownLatch(1)
                        val holder = arrayOf("{\"ok\":false,\"error\":\"timeout\"}")
                        mainHandler.post {
                            try { holder[0] = stateProvider() } catch (_: Exception) {} finally { latch.countDown() }
                        }
                        latch.await(1500, TimeUnit.MILLISECONDS)
                        respond(s.getOutputStream(), 200, "application/json;charset=utf-8", holder[0])
                    }
                }
                path == "/api/cmd" -> {
                    val q = WebRemoteModel.parseQuery(pathPart)
                    if (!WebRemoteModel.isAuthorized(token, q)) {
                        respond(s.getOutputStream(), 403, "application/json;charset=utf-8", "{\"ok\":false,\"error\":\"unauthorized\"}")
                    } else {
                        val (cmd, value) = WebRemoteModel.parseCommand(q)
                        if (cmd.isNotEmpty()) {
                            mainHandler.post { runCatching { onCommand(cmd, value) } }
                            respond(s.getOutputStream(), 200, "application/json;charset=utf-8", "{\"ok\":true}")
                        } else {
                            respond(s.getOutputStream(), 400, "application/json;charset=utf-8", "{\"ok\":false,\"error\":\"bad_command\"}")
                        }
                    }
                }
                else -> respond(s.getOutputStream(), 404, "application/json;charset=utf-8", "{\"ok\":false}")
            }
        }
    }

    private fun respond(out: OutputStream, code: Int, mime: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val statusText = when (code) {
            200 -> "OK"; 400 -> "Bad Request"; 403 -> "Forbidden"; 404 -> "Not Found"; else -> "OK"
        }
        val header = buildString {
            append("HTTP/1.1 ").append(code).append(' ').append(statusText).append("\r\n")
            append("Content-Type: ").append(mime).append("\r\n")
            append("Content-Length: ").append(bytes.size).append("\r\n")
            append("Connection: close\r\n")
            append("Access-Control-Allow-Origin: *\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)
        out.write(header)
        out.write(bytes)
        out.flush()
    }

    companion object {
        /** 获取本机局域网 IPv4 列表（用于扩展页展示可访问 URL）。 */
        fun localIpv4Addresses(): List<String> {
            return runCatching {
                val result = ArrayList<String>()
                val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
                while (interfaces.hasMoreElements()) {
                    val ni = interfaces.nextElement()
                    if (!ni.isUp || ni.isLoopback) continue
                    val addrs = ni.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && addr.isSiteLocalAddress) {
                            addr.hostAddress?.let { result.add(it) }
                        }
                    }
                }
                result.distinct()
            }.getOrDefault(emptyList())
        }
    }
}
