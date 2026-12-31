package com.re.music

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.re.music.data.SettingsStore
import com.re.music.data.SpringFestivalDates

/**
 * 春节限定桌面图标切换器（activity-alias 方案）。
 *
 * 设计要点：
 * - `MainActivity` 本体始终保持 enabled=true，但不直接声明 LAUNCHER 类别，只承担运行与显式跳转
 *   （通知栏 PendingIntent、超级岛、长按快捷方式的 targetClass 全部指向 `com.re.music.MainActivity`，
 *   一旦禁用 MainActivity 这些跳转都会抛 ActivityNotFoundException）。
 * - 桌面入口由两个 `<activity-alias>` 承担：`.LauncherDefault`（常态图标）与 `.LauncherSpring`（春节图标），
 *   切换只开关别名组件，不影响正在运行的 MainActivity。
 * - 默认春节窗口见 [SpringFestivalDates]（除夕至正月十五）；关闭「春节限定图标」开关则常年保持普通图标。
 * - 应用每次启动 / 回前台时对账一次组件开关状态：只在状态不一致时才调用 PackageManager，避免桌面图标闪动。
 * - 用户不打开 App 时进程不在运行，图标不会自行跨天切换；下次打开（或回到前台）时会自动校正到当天对应图标。
 */
object LauncherIconSwitcher {

    private const val DEFAULT_ALIAS_CLASS = "com.re.music.LauncherDefault"
    private const val SPRING_ALIAS_CLASS = "com.re.music.LauncherSpring"

    /** 按当前偏好与日期同步桌面图标；返回本次目标是否为春节图标。 */
    fun apply(context: Context): Boolean {
        val appContext = context.applicationContext
        val wantSpring = SettingsStore(appContext).springIconAuto && SpringFestivalDates.isSpringFestival()
        return applyState(appContext, wantSpring)
    }

    /** 显式指定是否使用春节图标（测试或手动强制调用时使用）。 */
    fun applyState(context: Context, wantSpring: Boolean): Boolean {
        val pm = context.packageManager
        val springComp = ComponentName(context.packageName, SPRING_ALIAS_CLASS)
        val defaultComp = ComponentName(context.packageName, DEFAULT_ALIAS_CLASS)
        runCatching {
            val springOn = isEffectivelyEnabled(pm, springComp, manifestDefault = false)
            val defaultOn = isEffectivelyEnabled(pm, defaultComp, manifestDefault = true)
            if (wantSpring) {
                // 先启用新入口、再禁用旧入口，避免出现「两个入口全关」导致桌面短暂找不到图标。
                if (!springOn) setState(pm, springComp, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
                if (defaultOn) setState(pm, defaultComp, PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
            } else {
                if (!defaultOn) setState(pm, defaultComp, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
                if (springOn) setState(pm, springComp, PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
            }
        }.getOrDefault(Unit)
        return wantSpring
    }

    private fun setState(pm: PackageManager, component: ComponentName, state: Int) {
        pm.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
    }

    private fun isEffectivelyEnabled(pm: PackageManager, component: ComponentName, manifestDefault: Boolean): Boolean =
        when (pm.getComponentEnabledSetting(component)) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
            else -> manifestDefault
        }
}
