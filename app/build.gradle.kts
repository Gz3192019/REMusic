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
        // 186 / v-1.0.36.MIUI：修 release 包脚本全灭 + 社区清单失效——
        // ① release 里 R8 把只被一个类实现的桥接口合并进实现类，`QuickJs.set(name, 接口, 实例)`
        //    拿到的是 class，native 抛「Only interfaces can be bound」，于是所有洛雪源 / 脚本源
        //    一条都跑不起来（debug 正常，之前一直在真机上没验到）；proguard 里 keep 四个桥接口；
        // ② 社区仓库清单源 shellsec/lx-music-source 仓库已被删除（404），改成内置的 5 条实测社区源。
        versionCode = 186
        versionName = "v-1.0.36.MIUI"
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
    // 1.13.0 正式版：Miuix 0.9.5-rc05 的 pom 要求 foundation 1.13.0 + kotlin-stdlib 2.5.0
    implementation("org.jetbrains.compose.foundation:foundation:1.13.0")
    implementation("org.jetbrains.compose.ui:ui:1.13.0")
    implementation("org.jetbrains.compose.animation:animation:1.13.0")

    // Miuix 0.9.5-rc05（Maven Central 当前最新）：四件套 + 官方 glass，不再需要本地修补 AAR。
    // 上游 ec9c4773（MTK 着色器重建）与 ff58eff4（Vogel 预计算）已进入发布版。
    // 注意 miuix-icons 停在 rc02：从 rc03 起内置图标迁到 miuix-icons-symbol，
    // 由 miuix-ui/glass 传递依赖，代码里 MiuixIcons.X 改 MiuixIcons.Symbol.X。
    implementation("top.yukonga.miuix.kmp:miuix-ui:0.9.5-rc05")
    implementation("top.yukonga.miuix.kmp:miuix-blur:0.9.5-rc05")
    implementation("top.yukonga.miuix.kmp:miuix-squircle:0.9.5-rc05")
    implementation("top.yukonga.miuix.kmp:miuix-glass:0.9.5-rc05")
    // icons-symbol：内置图标与 rememberSymbolPainter 的宿主模块，必须显式依赖
    implementation("top.yukonga.miuix.kmp:miuix-icons-symbol:0.9.5-rc05")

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







































































