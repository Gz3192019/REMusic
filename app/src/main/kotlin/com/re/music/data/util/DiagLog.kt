package com.re.music.data.util

import android.content.Context
import android.os.Build
import android.os.Process
import com.re.music.quietly
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 诊断日志：给「出问题了但说不清」的场景留一条取证通道。
 *
 * 为什么要有它：播放报错（`Unexpected runtime error`）这类问题，Toast 上只有一句
 * ExoPlayer 的兜底文案，看不出是哪一层出的错——AudioTrack 被抢占？解码器不支持？
 * 直链 403？光靠截图没法判断。而普通用户不会去开 USB 调试读 logcat。
 *
 * 所以做法是：
 * 1. [event] 在 App 内记关键事件（环形缓冲，最多 [MAX_EVENTS] 条），
 *    由播放器、系统音效、DSP 在关键节点主动写；
 * 2. [capture] 把「设备与版本快照 + 事件流水 + 本进程 logcat」拼成一份文本；
 * 3. 关于页连点版本号 7 次触发抓取，落 `Download/REmusic/`，用户能自己发出来。
 *
 * 只读自己进程的 logcat（`--pid` 过滤），不碰别的应用，也不需要额外权限。
 */
object DiagLog {

    /** 环形缓冲上限：够覆盖一次「打开 App → 播放 → 报错」的全过程。 */
    private const val MAX_EVENTS = 500

    /** logcat 只留最近的这么多行，避免文件大到发不出去。 */
    private const val MAX_LOGCAT_LINES = 1500

    private val events = ArrayDeque<String>()
    private val timeFmt = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)

    /**
     * 记一条关键事件。
     *
     * 同时打到 logcat（tag `REmusicDiag`），这样崩溃日志与诊断日志两边能对上时间线。
     * 这里刻意吞掉所有异常：记日志本身绝不能把主流程搞挂。
     */
    fun event(tag: String, message: String) {
        quietly {
            // SimpleDateFormat 不是线程安全的，而这里会被音频线程和主线程同时调用，
            // 格式化必须和入队放在同一把锁里。
            synchronized(events) {
                val line = "${timeFmt.format(Date())} [$tag] $message"
                if (events.size >= MAX_EVENTS) events.removeFirst()
                events.addLast(line)
            }
            android.util.Log.i("REmusicDiag", "[$tag] $message")
        }
    }

    /** 当前事件流水快照（调试面板/预览用）。 */
    fun snapshot(): List<String> = synchronized(events) { events.toList() }

    /**
     * 生成完整诊断报告。
     *
     * 分三段：环境快照（版本/机型/系统）、App 内事件流水、本进程 logcat。
     * 任何一段取不到都只留一句说明，不让整份报告失败。
     */
    fun capture(context: Context): String {
        val sb = StringBuilder()
        sb.appendLine("==== Remusic 诊断日志 ====")
        sb.appendLine("time = ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
        sb.appendLine("version = ${versionName(context)} (${versionCode(context)})")
        sb.appendLine("package = ${context.packageName}")
        sb.appendLine("device = ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
        sb.appendLine("android = ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        sb.appendLine("abi = ${Build.SUPPORTED_ABIS.joinToString(", ")}")
        sb.appendLine("fingerprint = ${Build.FINGERPRINT}")
        sb.appendLine("pid = ${Process.myPid()}")
        sb.appendLine()

        sb.appendLine("==== 关键事件 ====")
        val list = synchronized(events) { events.toList() }
        if (list.isEmpty()) {
            sb.appendLine("（本次运行还没有记录到事件）")
        } else {
            list.forEach { sb.appendLine(it) }
        }
        sb.appendLine()

        sb.appendLine("==== logcat（本进程，最近 $MAX_LOGCAT_LINES 行） ====")
        sb.appendLine(dumpLogcat(Process.myPid(), MAX_LOGCAT_LINES))
        return sb.toString()
    }

    /**
     * 抓本进程 logcat。
     *
     * `logcat -d` 是「dump 后退出」，不会常驻；`--pid` 从 API 24 起支持，
     * 本项目 minSdk 正好 24。个别 ROM 会限制应用读日志，此时返回一句说明而不是抛异常。
     */
    private fun dumpLogcat(pid: Int, maxLines: Int): String = runCatching {
        val process = ProcessBuilder("logcat", "-d", "-v", "threadtime", "--pid=$pid")
            .redirectErrorStream(true)
            .start()
        val text = process.inputStream.bufferedReader().use { it.readText() }
        process.waitFor()
        if (text.isBlank()) {
            "（没有读到 logcat：部分系统限制应用读取日志）"
        } else {
            text.lineSequence().toList().takeLast(maxLines).joinToString("\n")
        }
    }.getOrElse { "（logcat 读取失败：${it.message}）" }

    private fun versionName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull().orEmpty().ifBlank { "?" }

    @Suppress("DEPRECATION")
    private fun versionCode(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionCode.toString()
    }.getOrNull().orEmpty().ifBlank { "?" }
}
