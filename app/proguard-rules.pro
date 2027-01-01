# R8 keep 规则（只在 release 生效，debug 构建不受影响）
#
# 原则：只保留真正靠反射/JNI 契约工作的部分，其余交给 R8 和依赖自带的 consumer 规则。

# ---------- QuickJS（JNI，类名与方法签名必须原样保留） ----------
-keep class app.cash.quickjs.** { *; }
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-dontwarn app.cash.quickjs.**

# ---------- QuickJS 的 Java 桥接口（必须原样是接口） ----------
# `QuickJs.set(name, 接口, 实例)` 走 JNI 的 Java 动态代理，第二个参数**必须**是接口。
# R8 默认会做「垂直类合并」：一个接口只被一个类实现时，接口被合并进实现类并从 dex 里删掉，
# 运行时传下去的就成了 class，native 直接抛
#   Only interfaces can be bound. Received: class ck1
# debug 构建不混淆所以看不出来，release 包里全部脚本一条都跑不起来
# （v1.0.35 用户反馈的「洛雪源全部失败」就是这个，不是脚本的问题）。
# 这几条不能用 -keep,allowoptimization：允许优化就等于允许再合并回去。
-keep interface com.re.music.data.plugin.LxRuntime$HttpBridge { *; }
-keep interface com.re.music.data.plugin.LxRuntime$HostBridge { *; }
-keep interface com.re.music.data.plugin.ScriptEngine$HttpBridge { *; }
-keep interface com.re.music.data.plugin.ScriptEngine$HostBridge { *; }

# ---------- Media3 / ExoPlayer ----------
# 不再 `-keep class androidx.media3.exoplayer.** { *; }`：那等于把整个 ExoPlayer
# （含所有 Renderer / Extractor / 解码器兜底类）原样留在 dex 里，R8 只能干看着。
# media3 各 AAR 自带完整 consumer 规则；应用只用默认 ExoPlayer + DefaultAudioSink，
# 没有反射实例化自定义组件，交给 R8 正常裁剪和优化。
-dontwarn androidx.media3.**

# ---------- Miuix（Compose 库，大量 inline lambda，避免过度裁剪） ----------
-dontwarn top.yukonga.miuix.**

# ---------- Kotlin 元数据 / 协程 ----------
-keepclassmembers class kotlin.Metadata { *; }
-dontwarn kotlinx.coroutines.**

# 允许 R8 收窄访问级别：更多方法能内联、去虚化，dex 更小、热点路径也更快。
# 只影响编译产物，不改变 App 对外契约。
-allowaccessmodification

# ---------- 保留行号，崩溃栈可读 ----------
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
# ---------- Shizuku 与 HiddenApiBypass（超级岛白名单绕过） ----------
-keep class rikka.shizuku.** { *; }
-keep class org.lsposed.hiddenapibypass.** { *; }
-dontwarn rikka.shizuku.**
-dontwarn org.lsposed.hiddenapibypass.**
-dontwarn android.net.IConnectivityManager
-dontwarn android.os.INetworkManagementService
