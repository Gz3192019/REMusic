#!/usr/bin/env bash
# 构建 Android APK：bash scripts/build_android.sh [debug|release]
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=env.sh
source "$HERE/env.sh"
export PATH="$HERE:$PATH"

# 1) Gradle 缓存搬进项目：~/.gradle 下的 daemon/native 目录在本机被拒写锁文件
#    （java.io.FileNotFoundException ...registry.bin.lock 拒绝访问），换成项目内目录即可。
export GRADLE_USER_HOME="$REMUSIC_HOME/.gradle_home"

# 2) Gradle 会读 http_proxy 环境变量，宿主代理做了 TLS 中间人，
#    下载 AGP 时报 PKIX path building failed。dl.google.com 和 Maven Central 直连都通，
#    所以构建时清掉代理。
unset http_proxy https_proxy HTTP_PROXY HTTPS_PROXY

MODE="${1:-debug}"
cd "$HERE/../app"
exec flutter build apk "--$MODE"
