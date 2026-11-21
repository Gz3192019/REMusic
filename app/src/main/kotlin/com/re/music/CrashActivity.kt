package com.re.music

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * 崩溃兜底：抓未捕获异常 → 落到文件 → 在独立进程（:crash）里弹一屏可读的堆栈。
 *
 * 独立进程很关键：主进程马上就会被系统杀掉，同进程的 Activity 起不来；
 * 换进程后主进程死掉，这一屏还能留在屏幕上，用户截个图就能定位问题。
 */
fun installCrashCatcher(context: Context) {
    val app = context.applicationContext
    val prev = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
        runCatching {
            val sw = StringWriter()
            error.printStackTrace(PrintWriter(sw))
            val text = "thread = ${thread.name}\n\n${sw}"
            writeCrash(app, text)
            val i = Intent(app, CrashActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra(CrashActivity.EXTRA_TRACE, text)
            app.startActivity(i)
            // 给系统一点时间把 :crash 进程拉起来
            Thread.sleep(800)
        }
        // 继续交给系统：logcat 里仍会留一条 FATAL EXCEPTION
        if (prev != null) {
            prev.uncaughtException(thread, error)
        } else {
            android.os.Process.killProcess(android.os.Process.myPid())
        }
    }
}

/** 两处都写一份：私有目录 + 外部私有目录（后者能用文件管理拷出来）。 */
private fun writeCrash(context: Context, text: String) {
    // 前面补一行时间：下次启动弹「上次崩溃」时能看出是哪一轮，不用翻文件
    val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
        .format(java.util.Date())
    val body = "time = $stamp\n$text"
    runCatching { File(context.filesDir, CRASH_FILE_NAME).writeText(body) }
    runCatching {
        context.getExternalFilesDir(null)?.let { File(it, CRASH_FILE_NAME).writeText(body) }
    }
}

/** 崩溃详情页：不依赖 Compose，纯 View，保证再怎么崩也能画出来。 */
class CrashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val trace = intent.getStringExtra(EXTRA_TRACE).orEmpty().ifBlank { "（没有拿到堆栈）" }
        val dp = { v: Int -> TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt() }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#111114"))
            setPadding(dp(16), dp(24), dp(16), dp(16))
        }
        root.addView(TextView(this).apply {
            text = "REmusic 崩了"
            setTextColor(Color.parseColor("#FF7A7A"))
            textSize = 20f
        })
        root.addView(TextView(this).apply {
            text = "下面这段截图发给作者就能定位；也可在 Android/data/com.re.music/files 里找到 crash_last.txt"
            setTextColor(Color.parseColor("#A0A0A8"))
            textSize = 12f
            setPadding(0, dp(6), 0, dp(10))
        })

        val scroller = ScrollView(this)
        scroller.addView(TextView(this).apply {
            text = trace
            setTextColor(Color.parseColor("#DDDDE2"))
            textSize = 11f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(0, 0, 0, dp(12))
        })
        root.addView(scroller, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        root.addView(Button(this).apply {
            text = "复制堆栈"
            setOnClickListener {
                val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cb.setPrimaryClip(ClipData.newPlainText("crash", trace))
                text = "已复制"
            }
        })
        setContentView(root)
    }

    companion object {
        const val EXTRA_TRACE = "trace"
    }
}
