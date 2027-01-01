package com.re.music.play.lyric

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.lsposed.hiddenapibypass.HiddenApiBypass
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper
import kotlin.coroutines.resume

/**
 * 超级岛歌词的 Root / Shizuku 前置检测与焦点通知白名单绕过执行器。
 *
 * 为什么普通权限发超级岛歌词只会出现在通知栏：
 * 澎湃 OS 对焦点通知（`miui.focus.param`）有应用白名单限制，非白名单应用的通知会经
 * `com.xiaomi.xmsf`（小米推送框架）做白名单校验并被系统降级为普通通知卡片。
 * 参考 Megurine（ShizukuXmsfNetworkHelper / LabSettingsScreen）与 Halcyon 已验证的实现：
 * 在发出焦点通知前**临时阻断 `com.xiaomi.xmsf` 这一个系统包的联网**，发完通知约 100ms 后立即恢复，
 * 使白名单云校验在窗口内无法完成，让焦点通知以超级岛形态进入 SystemUI。
 *
 * 安全性边界：
 * - 只针对 `com.xiaomi.xmsf` 的 UID，绝不触碰音乐播放器/系统其它应用网络，**不会打断在线播放**；
 * - 断网窗口仅 [XMSF_BYPASS_WINDOW_MS]（100ms，与 Megurine / Halcyon 标准模式一致），发完立即恢复；
 * - 恢复放在 `finally` + `NonCancellable` 中执行，协程取消/切歌/暂停也保证恢复网络；
 * - 若阻断失败，直接放弃本次发送并返回 `false`，绝不退化为通知栏普通歌词卡片冒充超级岛。
 */
object SuperIslandPrivilegeHelper {
    private const val XMSF_PACKAGE = "com.xiaomi.xmsf"
    private const val OEM_DENY_CHAIN = 9
    private const val RULE_DEFAULT = 0
    private const val RULE_DENY = 2

    /** 与 Megurine `XMSF_DURATION_MS`、Halcyon `XMSF_STANDARD_DURATION_MS` 一致的标准阻断窗口。 */
    private const val XMSF_BYPASS_WINDOW_MS = 100L

    private val SU_CANDIDATES = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/su/bin/su",
        "/debug_ramdisk/su",
        "/data/adb/magisk/su",
        "/data/adb/ksu/bin/su",
    )

    private val publishMutex = Mutex()
    private val nextRequestCode = AtomicInteger(4100)
    private val hiddenApiExempted = java.util.concurrent.atomic.AtomicBoolean(false)

    @Volatile
    var lastSnapshot: SuperIslandGateSnapshot? = null
        private set

    // 非交互运行期快速门禁缓存（tick 每 250ms 跑一次，避免高频重复反射/binder 调用）
    private const val RUNTIME_GATE_CACHE_MS = 1_000L

    @Volatile
    private var runtimeGateCacheAtMs: Long = 0L

    @Volatile
    private var runtimeGateCacheValue: Boolean = false

    private fun ensureHiddenApiExemptions() {
        // Android 9（API 28）才引入非 SDK 接口（隐藏 API）限制，更低版本无需豁免
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        if (!hiddenApiExempted.compareAndSet(false, true)) return
        try {
            HiddenApiBypass.addHiddenApiExemptions(
                "Landroid/os/ServiceManager",
                "Landroid/net/IConnectivityManager",
                "Landroid/os/INetworkManagementService",
            )
        } catch (_: Throwable) {
        }
    }

    fun isXiaomiRom(): Boolean {
        val props = listOf("ro.mi.os.version.name", "ro.miui.ui.version.name", "ro.mi.os.version.code")
        for (key in props) {
            if (readSystemProperty(key).isNotBlank()) return true
        }
        val manufacturer = android.os.Build.MANUFACTURER.lowercase(Locale.ROOT)
        val brand = android.os.Build.BRAND.lowercase(Locale.ROOT)
        return manufacturer.contains("xiaomi") || brand == "xiaomi" || brand == "redmi"
    }

    @SuppressLint("PrivateApi")
    private fun readSystemProperty(key: String): String {
        return runCatching {
            ensureHiddenApiExemptions()
            val clazz = Class.forName("android.os.SystemProperties")
            val method = clazz.getMethod("get", String::class.java)
            (method.invoke(null, key) as? String).orEmpty()
        }.getOrDefault("")
    }

    fun notificationsEnabled(context: Context): Boolean {
        val nm = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return runCatching { nm.areNotificationsEnabled() }.getOrDefault(false)
    }

    fun isShizukuBinderAlive(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun isShizukuReady(): Boolean {
        if (!isShizukuBinderAlive()) return false
        return runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }
            .getOrDefault(false)
    }

    private fun findSuExecutable(): String? {
        for (candidate in SU_CANDIDATES) {
            val file = File(candidate)
            if (file.isFile && file.canExecute()) return candidate
        }
        // 部分 root 方案通过挂载命名空间把 su 放进默认 PATH，文件不在常见目录但可直接 exec
        return if (runCatching { File("/system/bin/sh").canExecute() }.getOrDefault(false)) "su" else null
    }

    /** 判断设备上是否存在 su 入口（纯文件检查，不执行命令、绝不触发 root 授权弹窗）。 */
    fun hasSuEntry(): Boolean = findSuExecutable() != null

    /**
     * 交互式探测 Root 可用性（会执行 `su -c id -u`，若 root 管理器未授权可能弹出 Magisk/KernelSU 授权框）。
     * 必须在 IO 调度器调用，带超时强杀保护。
     */
    suspend fun probeRootInteractive(timeoutMs: Long = 12_000L): Boolean {
        val suPath = findSuExecutable() ?: return false
        val result = runShell(listOf(suPath, "-c", "id -u"), timeoutMs)
        val trimmed = result.stdout.trim()
        return result.exitCode == 0 && trimmed.lines().any { it.trim() == "0" }
    }

    /** 非交互探测：只确认存在 su 入口（用于运行期快速门禁，真实阻断失败时本次不发送，由下层兜底拦截）。 */
    private fun probeRootPassive(): Boolean = hasSuEntry()

    /**
     * 采集完整快照。
     * @param probeRoot true 时执行 `su` 探测（可弹系统授权框）；false 时只看是否存在 su 入口。
     */
    suspend fun collectSnapshot(context: Context, probeRoot: Boolean): SuperIslandGateSnapshot {
        val appContext = context.applicationContext
        val shizukuAlive = isShizukuBinderAlive()
        val shizukuGranted = shizukuAlive && runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        val rootOk = if (probeRoot) probeRootInteractive() else probeRootPassive()
        val snapshot = SuperIslandGateSnapshot(
            isXiaomiRom = isXiaomiRom(),
            notificationsEnabled = notificationsEnabled(appContext),
            shizukuBinderAlive = shizukuAlive,
            shizukuPermissionGranted = shizukuGranted,
            rootAvailable = rootOk,
        )
        lastSnapshot = snapshot
        return snapshot
    }

    /**
     * 设置页开启开关的交互式门禁检测（Megurine 式：未授权 Shizuku 时主动弹一次 Shizuku 授权框，Root 可用也放行）。
     */
    suspend fun evaluateInteractive(context: Context): SuperIslandGateDecision {
        val base = collectSnapshot(context, probeRoot = false)
        if (!base.isXiaomiRom || !base.notificationsEnabled) {
            return SuperIslandGate.evaluate(base)
        }
        if (base.shizukuBinderAlive && !base.shizukuPermissionGranted) {
            val granted = requestShizukuPermission()
            if (granted) {
                val afterShizuku = collectSnapshot(context, probeRoot = false)
                return SuperIslandGate.evaluate(afterShizuku)
            }
        }
        // Shizuku 仍不可用或未授权：若设备有 su 入口，向用户请求一次 Root 授权探测
        val needRootProbe = !isShizukuReady() && hasSuEntry()
        val finalSnapshot = collectSnapshot(context, probeRoot = needRootProbe)
        return SuperIslandGate.evaluate(finalSnapshot)
    }

    /** 非交互门禁（设置页进入时自纠历史残留状态 / 运行期 tick 门控），绝不弹任何授权框。 */
    fun evaluateNonInteractive(context: Context): SuperIslandGateDecision {
        val snapshot = SuperIslandGateSnapshot(
            isXiaomiRom = isXiaomiRom(),
            notificationsEnabled = notificationsEnabled(context),
            shizukuBinderAlive = isShizukuBinderAlive(),
            shizukuPermissionGranted = isShizukuReady(),
            rootAvailable = probeRootPassive(),
        )
        lastSnapshot = snapshot
        return SuperIslandGate.evaluate(snapshot)
    }

    /** 运行期快速判定是否允许投递超级岛通知（带 1s 缓存）。 */
    fun isRuntimeReady(context: Context): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - runtimeGateCacheAtMs < RUNTIME_GATE_CACHE_MS) return runtimeGateCacheValue
        val ready = evaluateNonInteractive(context).allowed
        runtimeGateCacheAtMs = now
        runtimeGateCacheValue = ready
        return ready
    }

    /** 向 Shizuku 管理器请求授权，挂起直到用户在系统弹窗中允许/拒绝（照 Halcyon ShizukuPermissionHelper）。 */
    suspend fun requestShizukuPermission(): Boolean = withContext(Dispatchers.Main.immediate) {
            if (!isShizukuBinderAlive()) return@withContext false
            if (runCatching { Shizuku.checkSelfPermission() }
                    .getOrDefault(PackageManager.PERMISSION_DENIED) == PackageManager.PERMISSION_GRANTED
            ) {
                return@withContext true
            }
            suspendCancellableCoroutine { continuation ->
                val requestCode = nextRequestCode.incrementAndGet()
                lateinit var listener: Shizuku.OnRequestPermissionResultListener
                listener = Shizuku.OnRequestPermissionResultListener { returnedCode, result ->
                    if (returnedCode != requestCode || !continuation.isActive) return@OnRequestPermissionResultListener
                    Shizuku.removeRequestPermissionResultListener(listener)
                    continuation.resume(result == PackageManager.PERMISSION_GRANTED)
                }
                Shizuku.addRequestPermissionResultListener(listener)
                continuation.invokeOnCancellation {
                    Shizuku.removeRequestPermissionResultListener(listener)
                }
                runCatching { Shizuku.requestPermission(requestCode) }.onFailure {
                    Shizuku.removeRequestPermissionResultListener(listener)
                    if (continuation.isActive) continuation.resume(false)
                }
            }
        }

    /**
     * 在 XMSF 短暂断网保护下投递超级岛焦点通知（串行互斥，保证上一个阻断恢复后才发起下一次）。
     *
     * @return `true` 表示阻断成功并已提交给超级岛服务；`false` 表示前置条件不满足或防火墙阻断失败，未发送。
     */
    suspend fun publishWithBypass(context: Context, notification: Notification): Boolean {
        val appContext = context.applicationContext
        if (!notificationsEnabled(appContext) || !isXiaomiRom()) return false
        return publishMutex.withLock {
            val uid = runCatching {
                appContext.packageManager.getPackageUid(XMSF_PACKAGE, 0)
            }.getOrNull() ?: return@withLock false

            val shizukuReady = isShizukuReady()
            if (shizukuReady) {
                val blocked = withContext(Dispatchers.IO) { setXmsfFirewallViaShizuku(uid, enabled = false) }
                if (!blocked) return@withLock false
                return@withLock try {
                    SuperIslandLyricService.publish(appContext, notification)
                    try {
                        delay(XMSF_BYPASS_WINDOW_MS)
                    } catch (_: CancellationException) {
                        // 被取消也立即在 finally 恢复网络
                    }
                    true
                } finally {
                    withContext(NonCancellable + Dispatchers.IO) {
                        setXmsfFirewallViaShizuku(uid, enabled = true)
                    }
                }
            }

            // Root 兜底：仅在 su 存在时尝试（每次经 su 已授权会话秒执行，不重复弹窗）
            if (!hasSuEntry()) return@withLock false
            val blockedByRoot = withContext(Dispatchers.IO) {
                runShell(listOf(findSuExecutable() ?: "su", "-c", rootBlockScript(uid)), 5_000L).exitCode == 0
            }
            if (!blockedByRoot) return@withLock false
            return@withLock try {
                SuperIslandLyricService.publish(appContext, notification)
                try {
                    delay(XMSF_BYPASS_WINDOW_MS)
                } catch (_: CancellationException) {
                    // 被取消也立即在 finally 恢复网络
                }
                true
            } finally {
                withContext(NonCancellable + Dispatchers.IO) {
                    runShell(listOf(findSuExecutable() ?: "su", "-c", rootRestoreScript(uid)), 5_000L)
                }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Shizuku 防火墙 Binder 调用（照 Halcyon 多后端与 Megurine BinderWrapper 路径，无需 AIDL 编译插件）
    // -----------------------------------------------------------------------
    private data class FirewallBackend(val serviceName: String, val stubClass: String)

    private val shizukuBackends = listOf(
        FirewallBackend("connectivity", "android.net.IConnectivityManager\$Stub"),
        FirewallBackend("network_management", "android.os.INetworkManagementService\$Stub"),
    )

    @Volatile
    private var cachedConnectivityBinder: IBinder? = null

    @Volatile
    private var cachedNetMgmtBinder: IBinder? = null

    @SuppressLint("PrivateApi")
    private fun getSystemBinder(name: String): IBinder? {
        val cached = if (name == "connectivity") cachedConnectivityBinder else cachedNetMgmtBinder
        if (cached != null && cached.pingBinder()) return cached
        val binder = runCatching { SystemServiceHelper.getSystemService(name) }.getOrNull()
            ?: runCatching {
                ensureHiddenApiExemptions()
                val sm = Class.forName("android.os.ServiceManager")
                sm.getMethod("getService", String::class.java).invoke(null, name) as? IBinder
            }.getOrNull()
        if (binder != null) {
            if (name == "connectivity") cachedConnectivityBinder = binder else cachedNetMgmtBinder = binder
        }
        return binder
    }

    private fun setXmsfFirewallViaShizuku(uid: Int, enabled: Boolean): Boolean {
        if (!isShizukuReady()) return false
        ensureHiddenApiExemptions()
        for (backend in shizukuBackends) {
            try {
                val rawBinder = getSystemBinder(backend.serviceName) ?: continue
                val stubClass = Class.forName(backend.stubClass)
                val asInterface = stubClass.getMethod("asInterface", IBinder::class.java)
                val iface = asInterface.invoke(null, ShizukuBinderWrapper(rawBinder)) ?: continue
                applyFirewallOnService(iface, uid, enabled)
                return true
            } catch (t: Throwable) {
                // 换下一个后端继续尝试（Android 不同版本 IConnectivityManager / INetworkManagementService 方法签名有差异）
            }
        }
        return false
    }

    private fun applyFirewallOnService(service: Any, uid: Int, enabled: Boolean) {
        if (!enabled) {
            // 启用 OEM deny 链（chain 9）；已启用或方法不存在时忽略，继续设置具体 UID 规则
            try {
                callMethod(service, listOf("setFirewallChainEnabled"), OEM_DENY_CHAIN, true)
            } catch (_: Throwable) {
            }
        }
        val rule = if (enabled) RULE_DEFAULT else RULE_DENY
        val legacyRule = if (enabled) 1 else RULE_DENY
        val attempts = mutableListOf<() -> Unit>(
            { callMethod(service, listOf("setUidFirewallRule", "setFirewallUidRule"), OEM_DENY_CHAIN, uid, rule) },
            { callMethod(service, listOf("setUidFirewallRules", "setFirewallUidRules"), OEM_DENY_CHAIN, intArrayOf(uid), intArrayOf(rule)) },
            { callMethod(service, listOf("setUidFirewallRule", "setFirewallUidRule"), uid, rule) },
            { callMethod(service, listOf("setUidFirewallRule", "setFirewallUidRule"), uid, legacyRule) },
        )
        var lastError: Throwable? = null
        for (attempt in attempts) {
            try {
                attempt()
                return
            } catch (t: Throwable) {
                lastError = t
            }
        }
        throw (lastError ?: IllegalStateException("no compatible firewall method"))
    }

    private fun callMethod(target: Any, names: List<String>, vararg args: Any) {
        val methods = names.flatMap { name ->
            target.javaClass.methods.filter { it.name == name && it.parameterCount == args.size }
        }
        if (methods.isEmpty()) throw NoSuchMethodException(names.joinToString())
        var lastError: Throwable? = null
        for (method in methods) {
            try {
                invokeAdapted(target, method, args)
                return
            } catch (t: Throwable) {
                lastError = unwrap(t)
            }
        }
        throw (lastError ?: NoSuchMethodException(names.joinToString()))
    }

    private fun unwrap(t: Throwable): Throwable {
        return if (t is InvocationTargetException) (t.targetException ?: t) else t
    }

    private fun invokeAdapted(target: Any, method: Method, args: Array<out Any>) {
        val adapted = arrayOfNulls<Any>(args.size)
        for (i in args.indices) {
            val expected = method.parameterTypes[i]
            val value = args[i]
            adapted[i] = when {
                expected == Int::class.javaPrimitiveType -> when (value) {
                    is Int -> value
                    is Boolean -> if (value) 1 else 0
                    is Number -> value.toInt()
                    else -> throw IllegalArgumentException("bad int arg")
                }
                expected == Boolean::class.javaPrimitiveType -> when (value) {
                    is Boolean -> value
                    is Number -> value.toInt() != 0
                    else -> throw IllegalArgumentException("bad boolean arg")
                }
                expected == IntArray::class.java && value is IntArray -> value
                expected.isInstance(value) -> value
                else -> throw IllegalArgumentException("arg type mismatch: ${expected.name}")
            }
        }
        method.isAccessible = true
        method.invoke(target, *adapted)
    }

    // -----------------------------------------------------------------------
    // Root shell（iptables UID 规则）辅助
    // -----------------------------------------------------------------------
    private data class ShellResult(val exitCode: Int, val stdout: String)

    private fun runShell(command: List<String>, timeoutMs: Long): ShellResult {
        var process: Process? = null
        return try {
            val pb = ProcessBuilder(command).redirectErrorStream(true)
            val p = pb.start()
            process = p
            val outRef = arrayOf("")
            val reader = Thread({
                outRef[0] = runCatching {
                    p.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                }.getOrDefault("")
            }, "remusic-su-reader").apply {
                isDaemon = true
                start()
            }
            val executor = Executors.newSingleThreadExecutor { r ->
                Thread(r, "remusic-su-wait").apply { isDaemon = true }
            }
            try {
                val exitCode = executor.submit(CallableInt { p.waitFor() }).get(timeoutMs, TimeUnit.MILLISECONDS)
                reader.join(500L)
                ShellResult(exitCode, outRef[0])
            } catch (_: TimeoutException) {
                destroyProcessSafely(p)
                ShellResult(-1, "")
            } finally {
                executor.shutdownNow()
            }
        } catch (_: Throwable) {
            destroyProcessSafely(process)
            ShellResult(-1, "")
        }
    }

    private fun interface CallableInt : java.util.concurrent.Callable<Int>

    private fun destroyProcessSafely(p: Process?) {
        if (p == null) return
        try { p.destroy() } catch (_: Throwable) {}
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try { p.destroyForcibly() } catch (_: Throwable) {}
        }
    }

    private fun rootBlockScript(uid: Int): String {
        return "(iptables -I OUTPUT 1 -m owner --uid-owner $uid -j DROP 2>/dev/null || " +
            "iptables-legacy -I OUTPUT 1 -m owner --uid-owner $uid -j DROP 2>/dev/null) && " +
            "(ip6tables -I OUTPUT 1 -m owner --uid-owner $uid -j DROP 2>/dev/null || " +
            "ip6tables-legacy -I OUTPUT 1 -m owner --uid-owner $uid -j DROP 2>/dev/null || true)"
    }

    /** 循环删除所有匹配规则并显式 exit 0，保证清理幂等、零残留。 */
    private fun rootRestoreScript(uid: Int): String {
        fun delLoop(bin: String): String =
            "while $bin -D OUTPUT -m owner --uid-owner $uid -j DROP 2>/dev/null; do :; done"
        return listOf(
            delLoop("iptables"),
            delLoop("iptables-legacy"),
            delLoop("ip6tables"),
            delLoop("ip6tables-legacy"),
            "exit 0",
        ).joinToString("; ")
    }
}
