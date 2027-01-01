package com.re.music.play.lyric

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.IConnectivityManager
import android.os.Build
import android.os.IBinder
import androidx.core.content.edit
import android.os.INetworkManagementService
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.lsposed.hiddenapibypass.HiddenApiBypass
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper
import kotlin.coroutines.resume

/**
 * XMSF 防火墙规则与 Root shell 脚本的纯计算部分（独立顶层对象，方便纯 JVM 单测直接加载，不触碰 Android 类）。
 */
internal object XmsfFirewallRules {
    const val OEM_DENY_CHAIN: Int = 9
    const val RULE_DEFAULT: Int = 0
    const val RULE_DENY: Int = 2

    /** OEM deny 链规则值：阻断 = 2（RULE_DENY），恢复 = 0（RULE_DEFAULT），绝不关闭整条链影响其它包。 */
    fun ruleForBlock(block: Boolean): Int = if (block) RULE_DENY else RULE_DEFAULT

    /** 严格校验 XMSF UID（AOSP 应用 UID 从 10000 起，root/系统共享段也在 1000+，拒绝任何非正整数拼 shell）。 */
    fun requireValidXmsfUid(uid: Int) {
        require(uid in 1000..99999) { "invalid XMSF uid: $uid" }
    }

    fun rootBlockScript(uid: Int): String {
        requireValidXmsfUid(uid)
        return "(iptables -I OUTPUT 1 -m owner --uid-owner $uid -j DROP 2>/dev/null || " +
            "iptables-legacy -I OUTPUT 1 -m owner --uid-owner $uid -j DROP 2>/dev/null) && " +
            "(ip6tables -I OUTPUT 1 -m owner --uid-owner $uid -j DROP 2>/dev/null || " +
            "ip6tables-legacy -I OUTPUT 1 -m owner --uid-owner $uid -j DROP 2>/dev/null || true)"
    }

    /** 循环删除所有匹配规则并显式 exit 0，保证清理幂等、零残留。 */
    fun rootRestoreScript(uid: Int): String {
        requireValidXmsfUid(uid)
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

/**
 * 超级岛歌词的 Root / Shizuku 前置检测与焦点通知白名单绕过执行器（v2.0.0 加固）。
 *
 * 为什么普通权限发超级岛歌词只会出现在通知栏：
 * 澎湃 OS 对焦点通知（`miui.focus.param`）有应用白名单限制，非白名单应用的通知会经
 * `com.xiaomi.xmsf`（小米推送框架）做白名单校验并被系统降级为普通通知卡片。
 *
 * 绕过方式（对齐 Megurine / Halcyon 已验证实现并修正 v1.0.173 缺陷）：
 * - **Shizuku 通道**：通过 `compileOnly` 的隐藏接口签名直接 `invoke-interface` 调
 *   `IConnectivityManager.setUidFirewallRule`（不走反射，Android 16/17 隐藏方法从反射列表抹除后依然可用）；
 *   反射仅作最后兜底且强制精确参数类型匹配，**绝不做 Int/Boolean 互转**（避免 rule=2 被误转 true 导致放行）。
 * - **连续断网窗口（generation + networkMutex）**：密集切词只在窗口起点阻断一次、持续复用断网窗口投递最新歌词，
 *   最后一句稳定 [XMSF_BYPASS_WINDOW_MS] 无更新后才恢复网络；避免每句独立恢复与新句阻断交叠震荡。
 * - **安全边界**：只针对 `com.xiaomi.xmsf` 的 UID，不影响音乐播放网络；阻断失败直接放弃本次发送返回 `false`，
 *   绝不往通知栏落普通歌词卡片冒充超级岛；进程被杀可能残留的防火墙状态用持久标记在下次启动时自动清理恢复。
 * - **Root 前置**：开启开关时必须真实执行 `su -c id -u` 验证授权通过（会弹系统 Root 授权框）；不再仅凭 `su` 文件存在放行。
 */
object SuperIslandPrivilegeHelper {
    private const val XMSF_PACKAGE = "com.xiaomi.xmsf"
    private val OEM_DENY_CHAIN = XmsfFirewallRules.OEM_DENY_CHAIN
    private val RULE_DEFAULT = XmsfFirewallRules.RULE_DEFAULT

    /** 标准断网窗口（Megurine/Halcyon 为 100ms，预留 120ms 覆盖 HyperOS 跨进程事务时延）。 */
    private const val XMSF_BYPASS_WINDOW_MS = 120L

    private val SU_CANDIDATES = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/su/bin/su",
        "/debug_ramdisk/su",
        "/data/adb/magisk/su",
        "/data/adb/ksu/bin/su",
    )

    private const val GUARD_PREFS = "super_island_guard"
    private const val KEY_ROOT_VERIFIED_CACHE = "root_verified_cache"
    private const val KEY_SHIZUKU_BLOCK_ACTIVE = "shizuku_block_active"
    private const val KEY_ROOT_BLOCK_ACTIVE = "root_block_active"

    /** 保护 Shizuku 网络阻断/恢复状态与 Root 防火墙规则的原子互斥锁（内部不可重入，Locked 函数绝不重复 withLock）。 */
    private val networkMutex = Mutex()
    private val dispatchGeneration = AtomicLong(0L)
    private val nextRequestCode = AtomicInteger(4100)
    private val hiddenApiExempted = AtomicBoolean(false)

    @Volatile
    private var xmsfShizukuBlocked = false

    @Volatile
    private var rootGrantVerified = false

    @Volatile
    var lastSnapshot: SuperIslandGateSnapshot? = null
        private set

    // 非交互运行期快速门禁缓存（tick 每 250ms 跑一次，避免高频重复 binder 调用）
    private const val RUNTIME_GATE_CACHE_MS = 1_000L

    @Volatile
    private var runtimeGateCacheAtMs: Long = 0L

    @Volatile
    private var runtimeGateCacheValue: Boolean = false

    private fun guardPrefs(context: Context) =
        context.applicationContext.getSharedPreferences(GUARD_PREFS, Context.MODE_PRIVATE)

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
        val manufacturer = Build.MANUFACTURER.lowercase(Locale.ROOT)
        val brand = Build.BRAND.lowercase(Locale.ROOT)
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
     * 判断 Root 通道是否可用：必须「存在 su 入口」且「本应用已通过真实 Root 授权验证」
     * （本次会话已验证，或此前交互式验证成功的持久缓存且期间未发生阻断失败），绝不只看 su 二进制存在。
     */
    private fun isRootGrantCached(context: Context): Boolean {
        if (!hasSuEntry()) return false
        return rootGrantVerified || runCatching {
            guardPrefs(context).getBoolean(KEY_ROOT_VERIFIED_CACHE, false)
        }.getOrDefault(false)
    }

    private fun recordRootGrantResult(context: Context, granted: Boolean) {
        rootGrantVerified = granted
        try {
            guardPrefs(context).edit { putBoolean(KEY_ROOT_VERIFIED_CACHE, granted) }
        } catch (_: Throwable) {}
    }

    /**
     * 交互式探测 Root 可用性（执行 `su -c id -u`，若 root 管理器未授权会弹 Magisk/KernelSU 授权框）。
     * 必须在 IO 调度器调用，带超时强杀与关闭 stdin 防阻塞保护。
     */
    suspend fun probeRootInteractive(context: Context? = null, timeoutMs: Long = 12_000L): Boolean {
        val suPath = findSuExecutable() ?: return false
        val result = withContext(Dispatchers.IO) {
            runShell(listOf(suPath, "-c", "id -u"), timeoutMs)
        }
        val trimmed = result.stdout.trim()
        val ok = result.exitCode == 0 && trimmed.lines().any { it.trim() == "0" }
        if (context != null) {
            recordRootGrantResult(context, ok)
        } else {
            rootGrantVerified = ok
        }
        return ok
    }

    /**
     * 采集完整快照。
     * @param probeRoot true 时执行 `su` 探测（可弹系统授权框）；false 时只看已验证的 Root 授权缓存。
     */
    suspend fun collectSnapshot(context: Context, probeRoot: Boolean): SuperIslandGateSnapshot {
        val appContext = context.applicationContext
        val shizukuAlive = isShizukuBinderAlive()
        val shizukuGranted = shizukuAlive && runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        val rootOk = if (probeRoot) probeRootInteractive(appContext) else isRootGrantCached(appContext)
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
     * 设置页开启开关的交互式门禁检测：先请求 Shizuku 授权（若服务在跑且未授权），仍不可用则真实探测 Root 授权。
     */
    suspend fun evaluateInteractive(context: Context): SuperIslandGateDecision {
        val base = collectSnapshot(context, probeRoot = false)
        if (!base.isXiaomiRom || !base.notificationsEnabled) {
            return SuperIslandGate.evaluate(base)
        }
        if (base.shizukuBinderAlive && !base.shizukuPermissionGranted) {
            requestShizukuPermission()
        }
        // Shizuku 仍不可用：若设备有 su 入口，向用户请求一次真实 Root 授权探测（绝不只看 su 文件存在）
        val needRootProbe = !isShizukuReady() && hasSuEntry()
        val finalSnapshot = collectSnapshot(context, probeRoot = needRootProbe)
        return SuperIslandGate.evaluate(finalSnapshot)
    }

    /** 非交互门禁（设置页进入时自纠历史残留状态 / 运行期 tick 门控），绝不弹任何授权框、绝不 fork su。 */
    fun evaluateNonInteractive(context: Context): SuperIslandGateDecision {
        val snapshot = SuperIslandGateSnapshot(
            isXiaomiRom = isXiaomiRom(),
            notificationsEnabled = notificationsEnabled(context),
            shizukuBinderAlive = isShizukuBinderAlive(),
            shizukuPermissionGranted = isShizukuReady(),
            rootAvailable = isRootGrantCached(context),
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

    /** 向 Shizuku 管理器请求授权，挂起直到用户在系统弹窗中允许/拒绝。 */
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
            try {
                Shizuku.requestPermission(requestCode)
            } catch (_: Throwable) {
                Shizuku.removeRequestPermissionResultListener(listener)
                if (continuation.isActive) continuation.resume(false)
            }
        }
    }

    // -----------------------------------------------------------------------
    // 连续断网窗口模型（generation + networkMutex）：密集歌词共用断网窗口，窗口稳定后才恢复
    // -----------------------------------------------------------------------

    /**
     * 在 XMSF 短暂断网保护下投递超级岛焦点通知。
     *
     * 同一句窗口内的新歌词通过递增 [dispatchGeneration] 接管断网窗口：旧任务醒来发现代数过期便不再恢复网络，
     * 由最后一句在 [XMSF_BYPASS_WINDOW_MS] 内无更新时负责恢复，避免连续切词时反复断网-恢复震荡。
     *
     * @return `true` 表示已提交给超级岛服务（或本句已被更新歌词接手）；`false` 表示前置条件不满足或防火墙阻断失败，未发送。
     */
    suspend fun publishWithBypass(context: Context, notification: Notification): Boolean {
        val appContext = context.applicationContext
        if (!notificationsEnabled(appContext) || !isXiaomiRom()) return false
        val uid = runCatching {
            appContext.packageManager.getPackageUid(XMSF_PACKAGE, 0)
        }.getOrNull() ?: return false

        val gen = dispatchGeneration.incrementAndGet()
        val preferShizuku = isShizukuReady()

        // 若上一代留下的是另一种通道的阻断（例如运行期 Shizuku 刚启动/关闭），先确保旧通道规则已恢复
        var blockedHere = false
        try {
            networkMutex.lock()
            try {
                if (gen != dispatchGeneration.get()) return true // 已被更新的歌词协程接手，本帧作废
                if (preferShizuku) {
                    if (!xmsfShizukuBlocked) {
                        // 若残留 Root 阻断先清掉
                        if (guardPrefs(appContext).getBoolean(KEY_ROOT_BLOCK_ACTIVE, false)) {
                            restoreRootNetworkLocked(appContext, uid)
                        }
                        val ok = setXmsfFirewallViaShizuku(uid, block = true)
                        if (ok) {
                            xmsfShizukuBlocked = true
                            blockedHere = true
                            try {
                                guardPrefs(appContext).edit { putBoolean(KEY_SHIZUKU_BLOCK_ACTIVE, true) }
                            } catch (_: Throwable) {}
                        }
                    } else {
                        blockedHere = true
                    }
                } else {
                    // Root 兜底：必须已通过真实 Root 授权验证，不凭 su 文件盲试
                    if (!isRootGrantCached(appContext)) return false
                    if (xmsfShizukuBlocked) {
                        restoreShizukuNetworkLocked(appContext, uid)
                    }
                    val needBlock = !guardPrefs(appContext).getBoolean(KEY_ROOT_BLOCK_ACTIVE, false)
                    if (needBlock) {
                        val script = XmsfFirewallRules.rootBlockScript(uid)
                        val su = findSuExecutable() ?: "su"
                        val res = withContext(Dispatchers.IO) {
                            runShell(listOf(su, "-c", script), 5_000L)
                        }
                        if (res.exitCode != 0) {
                            // 权限被撤或执行失败：立刻清除 Root 授权缓存与残留规则，绝不继续发送
                            recordRootGrantResult(appContext, false)
                            withContext(NonCancellable + Dispatchers.IO) {
                                runShell(listOf(su, "-c", XmsfFirewallRules.rootRestoreScript(uid)), 4_000L)
                            }
                            runtimeGateCacheAtMs = 0L
                            return false
                        }
                        try {
                            guardPrefs(appContext).edit { putBoolean(KEY_ROOT_BLOCK_ACTIVE, true) }
                        } catch (_: Throwable) {}
                    }
                    blockedHere = true
                }
                if (!blockedHere) return false
                SuperIslandLyricService.publish(appContext, notification)
            } finally {
                networkMutex.unlock()
            }

            // 窗口保持：期间若有新歌词接手，本协程被取消或醒来后因 gen 过期不再恢复
            try {
                delay(XMSF_BYPASS_WINDOW_MS)
            } catch (_: CancellationException) {
                // 被取消立即走下方 NonCancellable 判断恢复
            }
            networkMutex.lock()
            try {
                if (gen == dispatchGeneration.get()) {
                    restoreAllChannelsLocked(appContext, uid)
                }
            } finally {
                networkMutex.unlock()
            }
            return true
        } finally {
            if (gen == dispatchGeneration.get()) {
                // 协程被取消（暂停/关闭开关/服务停止）且没有新歌词接手：NonCancellable 强制恢复网络
                withContext(NonCancellable + Dispatchers.IO) {
                    networkMutex.lock()
                    try {
                        if (xmsfShizukuBlocked ||
                            guardPrefs(appContext).getBoolean(KEY_ROOT_BLOCK_ACTIVE, false)
                        ) {
                            restoreAllChannelsLocked(appContext, uid)
                        }
                    } finally {
                        networkMutex.unlock()
                    }
                }
            }
        }
    }

    /** 开关关闭、停止播放或服务销毁时立即作废当前窗口并异步恢复网络（幂等，可在任意线程调用）。 */
    fun restoreNetworkOnStop(context: Context) {
        val appContext = context.applicationContext
        dispatchGeneration.incrementAndGet()
        runtimeGateCacheAtMs = 0L
        CoroutineScope(Dispatchers.IO).launch(NonCancellable) {
            networkMutex.lock()
            try {
                val uid = runCatching {
                    appContext.packageManager.getPackageUid(XMSF_PACKAGE, 0)
                }.getOrNull()
                if (uid != null) restoreAllChannelsLocked(appContext, uid)
            } finally {
                networkMutex.unlock()
            }
        }
    }

    /**
     * 启动自愈合：检查上次进程异常退出可能残留的 Shizuku / Root 阻断标记，后台自动恢复 XMSF 网络。
     * 防止 netd 防火墙规则在 App 进程死亡后残留导致小米推送长时间断网。
     */
    suspend fun selfHealLeftoverFirewall(context: Context) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val prefs = guardPrefs(appContext)
        val shizukuLeftover = prefs.getBoolean(KEY_SHIZUKU_BLOCK_ACTIVE, false)
        val rootLeftover = prefs.getBoolean(KEY_ROOT_BLOCK_ACTIVE, false)
        if (!shizukuLeftover && !rootLeftover) return@withContext
        val uid = runCatching {
            appContext.packageManager.getPackageUid(XMSF_PACKAGE, 0)
        }.getOrNull() ?: return@withContext
        networkMutex.lock()
        try {
            restoreAllChannelsLocked(appContext, uid)
        } finally {
            networkMutex.unlock()
        }
    }

    /** 只能在已持有 [networkMutex] 时调用（内部不再获取锁，避免 Mutex 不可重入死锁）。 */
    private suspend fun restoreAllChannelsLocked(appContext: Context, uid: Int) {
        if (xmsfShizukuBlocked || guardPrefs(appContext).getBoolean(KEY_SHIZUKU_BLOCK_ACTIVE, false)) {
            restoreShizukuNetworkLocked(appContext, uid)
        }
        if (guardPrefs(appContext).getBoolean(KEY_ROOT_BLOCK_ACTIVE, false)) {
            restoreRootNetworkLocked(appContext, uid)
        }
    }

    /** 只能在已持有 [networkMutex] 时调用。 */
    private fun restoreShizukuNetworkLocked(appContext: Context, uid: Int) {
        val ok = runCatching { setXmsfFirewallViaShizuku(uid, block = false) }.getOrDefault(false)
        // 无论单次 binder 是否成功，清除阻断状态标记；下次阻断前仍会重设 rule=2
        xmsfShizukuBlocked = false
        try {
            guardPrefs(appContext).edit { putBoolean(KEY_SHIZUKU_BLOCK_ACTIVE, false) }
        } catch (_: Throwable) {}
        if (!ok) {
            com.re.music.data.util.DiagLog.event("lyric", "Shizuku XMSF 网络恢复调用未确认成功，将在下次阻断时重设规则")
        }
    }

    /** 只能在已持有 [networkMutex] 时调用。 */
    private suspend fun restoreRootNetworkLocked(appContext: Context, uid: Int) {
        val script = runCatching { XmsfFirewallRules.rootRestoreScript(uid) }.getOrNull()
        val su = findSuExecutable()
        if (script != null && su != null) {
            withContext(NonCancellable + Dispatchers.IO) {
                runShell(listOf(su, "-c", script), 5_000L)
            }
        }
        try {
            guardPrefs(appContext).edit { putBoolean(KEY_ROOT_BLOCK_ACTIVE, false) }
        } catch (_: Throwable) {}
    }

    // -----------------------------------------------------------------------
    // Shizuku 防火墙 Binder 调用：compile-only 强类型接口直调（invoke-interface）优先，精确反射兜底
    // -----------------------------------------------------------------------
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

    private fun setXmsfFirewallViaShizuku(uid: Int, block: Boolean): Boolean {
        if (!isShizukuReady()) return false
        ensureHiddenApiExemptions()
        val rule = XmsfFirewallRules.ruleForBlock(block)

        // 1) connectivity：compile-only IConnectivityManager 强类型直调（运行时执行系统真实类字节码，无反射）
        val connBinder = getSystemBinder("connectivity")
        if (connBinder != null) {
            try {
                val cm: IConnectivityManager? = IConnectivityManager.Stub.asInterface(ShizukuBinderWrapper(connBinder))
                if (cm != null) {
                    if (block) { try { cm.setFirewallChainEnabled(OEM_DENY_CHAIN, true) } catch (_: Throwable) {} }
                    cm.setUidFirewallRule(OEM_DENY_CHAIN, uid, rule)
                    return true
                }
            } catch (_: Throwable) {
                // 接口方法在个别 ROM 不存在或签名不同时继续尝试 legacy 服务与精确签名反射
            }
        }

        // 2) network_management：compile-only INetworkManagementService 强类型直调
        val mgmtBinder = getSystemBinder("network_management")
        if (mgmtBinder != null) {
            try {
                val nm: INetworkManagementService? =
                    INetworkManagementService.Stub.asInterface(ShizukuBinderWrapper(mgmtBinder))
                if (nm != null) {
                    if (block) { try { nm.setFirewallChainEnabled(OEM_DENY_CHAIN, true) } catch (_: Throwable) {} }
                    try {
                        nm.setUidFirewallRule(OEM_DENY_CHAIN, uid, rule)
                    } catch (_: NoSuchMethodError) {
                        nm.setFirewallUidRule(OEM_DENY_CHAIN, uid, rule)
                    } catch (_: AbstractMethodError) {
                        nm.setFirewallUidRule(OEM_DENY_CHAIN, uid, rule)
                    }
                    return true
                }
            } catch (_: Throwable) {
            }
        }

        // 3) 精确签名反射兜底（固定 int/int/int 三参签名，绝不匹配 (int, boolean) 防 DENY=2 被转 true 变成 ALLOW）
        for (raw in listOfNotNull(connBinder, mgmtBinder)) {
            try {
                val stubName = if (raw === connBinder) {
                    "android.net.IConnectivityManager\$Stub"
                } else {
                    "android.os.INetworkManagementService\$Stub"
                }
                val iface = Class.forName(stubName)
                    .getMethod("asInterface", IBinder::class.java)
                    .invoke(null, ShizukuBinderWrapper(raw))
                    ?: continue
                if (block) invokeExactChainEnabled(iface, true)
                invokeExactUidRule(iface, uid, rule)
                return true
            } catch (_: Throwable) {
            }
        }
        return false
    }

    private fun invokeExactChainEnabled(target: Any, enable: Boolean) {
        try {
            val m = target.javaClass.getMethod(
                "setFirewallChainEnabled",
                Int::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
            )
            m.isAccessible = true
            m.invoke(target, OEM_DENY_CHAIN, enable)
        } catch (_: Throwable) {}
    }

    private fun invokeExactUidRule(target: Any, uid: Int, rule: Int) {
        val intType = Int::class.javaPrimitiveType!!
        val triple = arrayOf<Class<*>>(intType, intType, intType)
        val candidates = listOf(
            "setUidFirewallRule" to triple,
            "setFirewallUidRule" to triple,
        )
        var lastError: Throwable? = null
        for ((name, types) in candidates) {
            try {
                val m: Method = target.javaClass.getMethod(name, *types)
                m.isAccessible = true
                m.invoke(target, OEM_DENY_CHAIN, uid, rule)
                return
            } catch (t: Throwable) {
                lastError = if (t is InvocationTargetException) (t.targetException ?: t) else t
            }
        }
        throw (lastError ?: NoSuchMethodException("setUidFirewallRule(int,int,int)"))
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
            // 立即关闭 stdin 写入端向 su 发送 EOF（API 1 通用，避免 API 26+ ProcessBuilder.redirectInput 的 NewApi 限制）
            try { p.outputStream.close() } catch (_: Throwable) {}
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
}
