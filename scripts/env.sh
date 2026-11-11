#!/usr/bin/env bash
# REMusic 开发环境（Git Bash）：source scripts/env.sh
#
# 这里踩过三个坑，都写在变量旁边了 —— 换机器时照抄能避开。

# 1) Flutter SDK 必须走纯 ASCII 路径。
#    impellerc（shader 编译器）用 ANSI API 处理路径，中文目录名会被编译成乱码，
#    导致 #include <flutter/runtime_effect.glsl> 报 Included file not found。
#    所以 worktool 里建了 flutter-sdk 这个 junction 指向中文路径下的真实 SDK。
export FLUTTER_ROOT="D:/Github/worktool/flutter-sdk"

export REMUSIC_HOME="D:/Github/workhome/REmusic"
export DART_SDK="D:/Github/worktool/开发环境/dart-sdk-3.13.7"
export JAVA_HOME="D:/Github/worktool/android-tools/jdk-17.0.2"
export ANDROID_HOME="D:/Github/worktool/android-tools"
export ANDROID_SDK_ROOT="$ANDROID_HOME"

# 2) PATH 里的 git 必须前置到 worktool 的 PortableGit。
#    宿主 PATH 第一个 git 是 WorkBuddy 自带的 PortableGit，那个 exe 在 Dart 的
#    CreateProcess 下报「拒绝访问」，flutter_tools 一启动就死在 git log 上。
export FLUTTER_BIN="/d/Github/worktool/flutter-sdk/bin"
export JAVA_BIN="/d/Github/worktool/android-tools/jdk-17.0.2/bin"
export GIT_USABLE="/d/Github/worktool/开发环境/PortableGit/cmd:/d/Github/worktool/开发环境/PortableGit/bin"
export PATH="$FLUTTER_BIN:$JAVA_BIN:$GIT_USABLE:$PATH"

# 3) flutter_tools 会写 %APPDATA%\.flutter_tool_state，重定向到项目内避免权限问题。
export APPDATA="$REMUSIC_HOME/.toolstate"
export FLUTTER_SUPPRESS_ANALYTICS=true
# 7) PUB_CACHE 也必须落在项目内：jni / CMake 会往包源码目录下的 .cxx/ 写
#    configure_fingerprint.bin，落在 C:\Users\itgua 下会被拒（AccessDenied）。
#    项目内 .pub_cache 已有完整包缓存，直接复用即可。
export PUB_CACHE="$REMUSIC_HOME/.pub_cache"

# 4) 宿主设了 http(s)_proxy=http://127.0.0.1:13264，dart:io 会把连 flutter_tester
#    的 localhost WebSocket 也丢给代理，报 "Invalid WebSocket upgrade request"。
export NO_PROXY="localhost,127.0.0.1,::1"
export no_proxy="$NO_PROXY"

# 5) Gradle / Kotlin 在系统临时目录建锁文件和 .alive 标记时被拒
#    （AccessDeniedException），把临时目录也搬进项目内。
export TMP="$REMUSIC_HOME/.tmp"
export TEMP="$TMP"
export TMPDIR="$TMP"
mkdir -p "$TMP" 2>/dev/null || true

# 6) JVM 进程在 C:\Users\itgua 下创建任何 *.lock 都被拒（native-platform.dll.lock、
#    registry.bin.lock、debug.keystore.lock 一路撞过来）。把 Android 用户目录也搬到项目内，
#    AGP 会在新位置生成 debug.keystore。
#    只设 ANDROID_USER_HOME（它直接替代 ~/.android）；再设旧的 ANDROID_SDK_HOME 会多拼一层
#    .android，AGP 直接报 Could not create AndroidLocationsBuildService。
export ANDROID_USER_HOME="$REMUSIC_HOME/.android_home"
mkdir -p "$ANDROID_USER_HOME" 2>/dev/null || true
