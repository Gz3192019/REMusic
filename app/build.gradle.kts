plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    // applicationId 与 namespace 统一为 com.re.music（与 Flutter 版一致）
    namespace = "com.re.music"
    // Miuix 0.9.5 起要求 compileSdk 37.2（平台 37 的 minor revision 2），
    // AGP 9 用 spec 写法指定 minor：release(37) { minorApiLevel = 2 }
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.re.music"
        minSdk = 24
        targetSdk = 37
        // 主干：160 / v-1.0.11.MIUI（main 分支，未合实验分支前不动）
        // 实验分支 feat/miuix-rc02-glass：从 161 起独立占用号段，主干下次发版从 162 开始，
        // 两边不共用 versionCode；分支名靠 versionName 的 -labN 后缀区分。
        versionCode = 161
        versionName = "v-1.0.11.MIUI-lab54"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            // 正式版继续沿用 debug 签名：本机一路装的都是 debug 包，换一把新 keystore 会签名冲突，
            // 必须先卸载才能装（本地播放器的歌单 / 收藏 / 设置都在应用数据里，卸载等于丢档）。
            // 用同一把 key 签，release 包能直接覆盖升级。正式对外分发时再换成独立 keystore。
            signingConfig = signingConfigs.getByName("debug")
            // R8 压缩 + 资源裁剪：之前是 `isMinifyEnabled = false`，发布包和 debug 一样大
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // 真机只有 arm；x86/x86_64 的 libquickjs.so 是给模拟器用的，不进发布包
            ndk {
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            }
        }
    }
}

dependencies {
    implementation("androidx.activity:activity-compose:1.13.0")

    // SAF 目录遍历（解锁页选文件夹后要递归列出里面的加密文件）
    implementation("androidx.documentfile:documentfile:1.0.1")

    // 播放内核：media3 ExoPlayer + MediaSession（后台播放 / 通知栏 / 锁屏 / 耳机键）
    implementation("androidx.media3:media3-exoplayer:1.7.1")
    implementation("androidx.media3:media3-session:1.7.1")

    // Compose Multiplatform（Android 目标）
    // 1.13.0-rc01：Miuix 0.9.5-rc02 的 AAR 就是按这个版本编译的，跨版本会撞 API
    implementation("org.jetbrains.compose.foundation:foundation:1.13.0-rc01")
    implementation("org.jetbrains.compose.ui:ui:1.13.0-rc01")
    implementation("org.jetbrains.compose.animation:animation:1.13.0-rc01")

    // Miuix 0.9.5-rc02（Maven Central 当前最新正式序列；含 miuix-glass 玻璃组件模块）
    implementation("top.yukonga.miuix.kmp:miuix-ui:0.9.5-rc02")
    implementation("top.yukonga.miuix.kmp:miuix-icons:0.9.5-rc02")
    implementation("top.yukonga.miuix.kmp:miuix-blur:0.9.5-rc02")
    implementation("top.yukonga.miuix.kmp:miuix-squircle:0.9.5-rc02")
    // 液态玻璃：官方 miuix-glass，但用**本地修补版**（见 libs/README.md）
    // Maven 上的 0.9.5-rc02 着色器写了 `const float2 kVogel[25] = float2[25](...)`，
    // 小米 MTK / 澎湃OS 的 SkSL 编译器不接受数组构造 → RuntimeShader 构造即抛 IllegalArgumentException，
    // 而且发生在 draw 阶段，应用层 try/catch 抓不到。上游 ec9c4773 已改成逐点展开，只是还没发版；
    // 这里只把官方 AAR 里的 GlassShaderKt 换成上游修复版，其余二进制原封不动。
    implementation(files("libs/miuix-glass-0.9.5-rc02-fix.aar"))

    // 随机 / 循环 / 上下一首：Miuix extended 图标集（0.9.4、0.9.5-beta01 都核过，共 156 枚，
    // 没有 Shuffle/Repeat/Skip 这一类），改用 Google Material Rounded 图标的原始路径数据，
    // 内联在 ui/design/MaterialGlyphs.kt（Apache-2.0，非手绘），不引入整个图标库以免包体涨 7MB。

    // LX 脚本沙箱（D2/D3）：QuickJS 提供隔离的 JS 运行时，脚本只能通过注入的 http 桥上网
    implementation("app.cash.quickjs:quickjs-android:0.9.2")

    // 扫码登录：网易云只给 unikey、不给二维码图，需要本地把登录 URL 编成二维码
    // （ZXing core 只有 Java 部分，R8 之后约 300KB，不引 Android 端）
    implementation("com.google.zxing:core:3.5.3")

    // 解密核心的单元测试（纯 JVM，不需要真机/模拟器）
    testImplementation("junit:junit:4.13.2")
}







































































