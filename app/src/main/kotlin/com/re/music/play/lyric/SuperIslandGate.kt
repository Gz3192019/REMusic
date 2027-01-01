package com.re.music.play.lyric

/** 超级岛白名单绕过通道（二选一，运行时优先 Shizuku，Root 兜底）。 */
enum class SuperIslandBypassBackend {
    SHIZUKU,
    ROOT,
}

/** 超级岛前置条件缺失原因，决定设置页弹窗的文案与引导按钮。 */
enum class SuperIslandBlockReason {
    /** 非小米 / 红米澎湃 OS（MIUI）设备，系统本身不支持超级岛。 */
    NOT_XIAOMI,

    /** 系统通知权限未开启。 */
    NOTIFICATION_OFF,

    /** Shizuku 服务在运行但尚未给本应用授权，且当前 Root 也不可用。 */
    NEED_SHIZUKU_PERMISSION,

    /** 既无可用 Root 授权，也无已授权的 Shizuku（服务未运行、未安装或未授权）。 */
    PRIVILEGE_MISSING,
}

/**
 * 前置条件采集快照（Android 侧采集好原始布尔值后传入，判定逻辑本身纯 JVM，便于本地单测）。
 */
data class SuperIslandGateSnapshot(
    val isXiaomiRom: Boolean,
    val notificationsEnabled: Boolean,
    val shizukuBinderAlive: Boolean,
    val shizukuPermissionGranted: Boolean,
    val rootAvailable: Boolean,
)

data class SuperIslandGateDecision(
    val allowed: Boolean,
    val backend: SuperIslandBypassBackend?,
    val reasons: List<SuperIslandBlockReason>,
)

/**
 * 超级岛歌词开关门禁规则（对齐 Megurine LabSettingsScreen 的「非小米不可开 + 权限达标才开」思路，并兼容 Root）：
 *
 * 1. 必须是小米 / 红米 HyperOS / MIUI（其它安卓 ROM 没有 `miui.focus.param` 超级岛渲染器）；
 * 2. 系统通知权限必须已开启（否则连普通通知都发不出去）；
 * 3. 必须具备绕过小米焦点通知白名单的权限通道：**Shizuku 已授权** 或 **Root 可用** 至少满足其一
 *    （小米对白名单外三方应用拦截 `miui.focus.param`，不绕过就会退化成通知栏普通卡片）。
 *
 * 只要任一硬条件缺失，`allowed = false`，UI 与持久化都保持关闭，不允许出现「开关显示开了却只落通知栏」。
 */
object SuperIslandGate {

    fun evaluate(snapshot: SuperIslandGateSnapshot): SuperIslandGateDecision {
        val reasons = mutableListOf<SuperIslandBlockReason>()
        if (!snapshot.isXiaomiRom) reasons += SuperIslandBlockReason.NOT_XIAOMI
        if (!snapshot.notificationsEnabled) reasons += SuperIslandBlockReason.NOTIFICATION_OFF

        val shizukuReady = snapshot.shizukuBinderAlive && snapshot.shizukuPermissionGranted
        val backend = when {
            shizukuReady -> SuperIslandBypassBackend.SHIZUKU
            snapshot.rootAvailable -> SuperIslandBypassBackend.ROOT
            else -> null
        }
        if (backend == null) {
            if (snapshot.shizukuBinderAlive && !snapshot.shizukuPermissionGranted) {
                reasons += SuperIslandBlockReason.NEED_SHIZUKU_PERMISSION
            } else {
                reasons += SuperIslandBlockReason.PRIVILEGE_MISSING
            }
        }

        return SuperIslandGateDecision(
            allowed = reasons.isEmpty(),
            backend = if (reasons.isEmpty()) backend else null,
            reasons = reasons,
        )
    }
}
