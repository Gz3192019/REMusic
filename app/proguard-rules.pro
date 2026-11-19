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
# 库自带 consumer 规则，这里只兜底反射实例化的 Renderer / Extractor
-keep class androidx.media3.exoplayer.** { *; }
-dontwarn androidx.media3.**

# ---------- Miuix（Compose 库，大量 inline lambda，避免过度裁剪） ----------
-dontwarn top.yukonga.miuix.**

# ---------- Kotlin 元数据 / 协程 ----------
-keepclassmembers class kotlin.Metadata { *; }
-dontwarn kotlinx.coroutines.**

# ---------- 保留行号，崩溃栈可读 ----------
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
