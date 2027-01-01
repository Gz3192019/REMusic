// REmusic × Miuix — 同栈重构根构建脚本
// AGP 9.x 内置 Kotlin 编译，这里只额外声明 Compose 编译器插件。
plugins {
    id("com.android.application") version "9.5.3" apply false
    id("com.android.library") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}
