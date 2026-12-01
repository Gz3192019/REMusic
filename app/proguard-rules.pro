# R8 keep 规则（只在 release 生效，debug 构建不受影响）
#
# 原则：只保留真正靠反射/JNI 契约工作的部分，其余交给 R8 和依赖自带的 consumer 规则。

# ---------- QuickJS（JNI，类名与方法签名必须原样保留） ----------
-keep class app.cash.quickjs.** { *; }
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-dontwarn app.cash.quickjs.**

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
