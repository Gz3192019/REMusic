package com.re.music.play

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.os.Build
import android.provider.Settings
import com.re.music.quietly

/**
 * 设备自带音效（杜比 / DTS / Dirac / Histen…）的探测与入口。
 *
 * 关键事实：这些是**厂商在 HAL 层实现的系统音效**，第三方 App 无法接管。
 * Android 公共 API 里 `AudioEffect` 只剩 `AudioEffect(Descriptor)` 这条构造路径，
 * 而它是 `@hide` 的，Android 9 起被 hiddenapi 策略拦截 —— 即便反射拿到句柄，
 * 调参数也需要系统签名权限。所以这里只做两件诚实的事：
 *
 * 1. **告诉用户本机有什么**：扫 [AudioEffect.queryEffects] 的 effect 列表 + 厂商服务包，
 *    比让用户自己去「设置 → 声音」翻要省事；
 * 2. **一键跳过去开**：跳到系统声音设置（或厂商的杜比控制页），
 *    在那里打开的音效是全局生效的，本 App 的播放同样受益。
 *
 * 想在不支持杜比的机器上得到类似听感，用 [com.re.music.play.dsp.SoundStyle] 那套自研 DSP。
 */
object VendorSound {

    /** 一条探测到的设备音效。 */
    data class Engine(
        /** 展示名，如「Dolby Atmos」。 */
        val name: String,
        /** 从 effect 描述符或包名里拿到的原始线索，用于自证不是瞎猜。 */
        val evidence: String,
        /** 是系统 effect 还是厂商服务包。 */
        val kind: Kind,
    ) enum class Kind { Effect, Service, Hardware }

    data class Probe(
        val engines: List<Engine>,
        /** 系统 effect 全量名（调试用，页面上折叠显示）。 */
        val allEffects: List<String>,
    ) {
        val hasAtmos: Boolean get() = engines.any { it.name.contains("Atmos", true) || it.name.contains("Dolby", true) }
        val hasDts: Boolean get() = engines.any { it.name.contains("DTS", true) }
    }

    private val KEYWORDS = listOf(
        Triple("dolby", "Dolby Atmos", "杜比"),
        Triple("atmos", "Dolby Atmos", "杜比"),
        Triple("dax", "Dolby Atmos", "杜比"),
        Triple("dts", "DTS", "DTS"),
        Triple("dirac", "Dirac", "Dirac"),
        Triple("histen", "华为 Histen", "Huawei"),
        Triple("misound", "小米音效", "Xiaomi"),
        Triple("harman", "Harman", "Harman"),
        Triple("jbl", "JBL", "JBL"),
        Triple("akg", "AKG", "AKG"),
        Triple("xperi", "Xperi", "Xperi"),
    )

    /** 厂商音效的控制服务包名（只用来判断「这台机器带这个」）。 */
    private val VENDOR_PACKAGES = listOf(
        "com.dolby" to "Dolby Atmos",
        "com.dolby.daxservice" to "Dolby Atmos",
        "com.dts.dtsx" to "DTS",
        "com.dts.evaluate" to "DTS",
        "com.dirac.audio" to "Dirac",
        "com.miui.audioeffect" to "小米音效",
        "com.huawei.histen" to "华为 Histen",
    )

    fun probe(context: Context): Probe {
        val engines = LinkedHashMap<String, Engine>()
        val all = mutableListOf<String>()

        quietly {
            AudioEffect.queryEffects()?.forEach { d ->
                val name = d.name ?: ""
                val impl = d.implementor ?: ""
                val line = listOf(name, impl).filter { it.isNotBlank() }.joinToString(" / ")
                if (line.isNotBlank()) all.add(line)
                val hay = "$name $impl".lowercase()
                for ((key, label, brand) in KEYWORDS) {
                    if (hay.contains(key)) {
                        engines.putIfAbsent(
                            label,
                            Engine(label, line.ifBlank { brand }, Kind.Effect),
                        )
                    }
                }
            }
        }

        quietly {
            val pm = context.packageManager
            for ((pkg, label) in VENDOR_PACKAGES) {
                if (pm.getPackageInfo(pkg, 0) != null) {
                    engines.putIfAbsent(label, Engine(label, "已安装 $pkg", Kind.Service))
                }
            }
        }

        // 系统里既没有 effect 也没装服务，但机型是常见的「带杜比」品牌时只给一条硬件线索，
        // 不下结论——真正能不能开，还得用户去系统设置里看。
        if (engines.isEmpty()) {
            val brand = "${Build.MANUFACTURER} ${Build.MODEL}".lowercase()
            val guess = when {
                brand.contains("xiaomi") || brand.contains("redmi") -> "小米机型通常带杜比/DTS 开关"
                brand.contains("oppo") || brand.contains("oneplus") || brand.contains("realme") ->
                    "OPPO 系机型通常带杜比全景声开关"
                brand.contains("vivo") || brand.contains("iqoo") -> "vivo 系机型通常带 DTS:X 开关"
                brand.contains("huawei") || brand.contains("honor") -> "华为/荣耀机型通常带 Histen"
                else -> ""
            }
            if (guess.isNotBlank()) {
                engines["系统音效"] = Engine("系统音效（未探到具体实现）", guess, Kind.Hardware)
            }
        }

        return Probe(engines.values.toList(), all.distinct().take(40))
    }

    /**
     * 打开系统声音设置。优先厂商的杜比控制页，其次系统声音设置。
     * 返回 true 表示有一页被打开了（不代表用户开了音效）。
     */
    fun openSystemSound(context: Context): Boolean {
        val intents = listOf(
            Intent().setComponent(
                ComponentName("com.dolby.daxservice", "com.dolby.daxservice.MainActivity"),
            ),
            Intent().setComponent(
                ComponentName("com.dolby", "com.dolby.daxappUI.MainActivity"),
            ),
            Intent(Settings.ACTION_SOUND_SETTINGS),
        )
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolvable = runCatching {
                context.packageManager.resolveActivity(intent, 0) != null
            }.getOrDefault(false)
            if (!resolvable) continue
            if (runCatching { context.startActivity(intent) }.isSuccess) return true
        }
        return false
    }
}
