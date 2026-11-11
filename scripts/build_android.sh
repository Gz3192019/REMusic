#!/usr/bin/env bash
# 构建 Android APK：bash scripts/build_android.sh [release|debug] [android-arm64]
#
# 自用机固定 arm64：fat APK 里 3 套 .so 占 94.5%（72,682,367 B），
# 同代码单 ABI 实测 26,811,785 B。换设备时传第二个参数改平台即可。
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=env.sh
source "$HERE/env.sh"
export PATH="$HERE:$PATH"

# ~/.gradle 下的 daemon/native 目录在本机被拒写锁文件，缓存搬进项目内。
export GRADLE_USER_HOME="$REMUSIC_HOME/.gradle_home"
# 宿主代理做了 TLS 中间人，Gradle 下载 AGP 会 PKIX 失败；直连可达，构建时清掉。
unset http_proxy https_proxy HTTP_PROXY HTTPS_PROXY

MODE="${1:-release}"
TARGET_PLATFORM="${2:-android-arm64}"
APP_DIR="$HERE/../app"
DIST="$REMUSIC_HOME/dist"
mkdir -p "$DIST" "$REMUSIC_HOME/logs"

VERSION_LINE="$(grep -m1 '^version:' "$APP_DIR/pubspec.yaml" || true)"
VERSION="${VERSION_LINE#version: }"
VERSION="${VERSION%%+*}"
VERSION="${VERSION//[[:space:]]/}"
if [ -z "$VERSION" ]; then VERSION="dev"; fi

TS="$(date +%Y%m%d-%H%M%S)"
LOG="$REMUSIC_HOME/logs/build-$MODE-$TS.log"
echo "[build] mode=$MODE platform=$TARGET_PLATFORM version=$VERSION"
echo "[build] log=$LOG"

cd "$APP_DIR"
set +e
flutter build apk "--$MODE" \
  --target-platform="$TARGET_PLATFORM" \
  --no-pub 2>&1 | tee "$LOG"
STATUS=${PIPESTATUS[0]}
set -e
if [ "$STATUS" -ne 0 ]; then
  echo "[build] 构建失败，退出码=$STATUS，日志：$LOG" >&2
  exit "$STATUS"
fi

APK=""
for candidate in \
  "$APP_DIR/build/app/outputs/flutter-apk/app-$MODE.apk" \
  "$APP_DIR/build/app/outputs/apk/$MODE/app-$MODE.apk"; do
  if [ -f "$candidate" ]; then APK="$candidate"; break; fi
done
if [ -z "$APK" ]; then
  echo "[build] 未找到 APK 产物，检查 $APP_DIR/build/app/outputs/" >&2
  exit 1
fi

OUT="$DIST/REmusic-$VERSION-${TARGET_PLATFORM#android-}-$MODE.apk"
# 替换已有产物前先留一份，绝不静默覆盖。清理旧包由用户显式决定。
if [ -f "$OUT" ]; then
  cp -f "$OUT" "$OUT.prev-$TS"
  echo "[build] 已有同名产物，备份为 $OUT.prev-$TS"
fi
cp -f "$APK" "$OUT"
( cd "$DIST" && sha256sum "$(basename "$OUT")" > "$(basename "$OUT").sha256" )

echo "[build] 完成：$OUT"
echo "[build] 体积：$(stat -c %s "$OUT") B"
echo "[build] 校验：$(cat "$OUT.sha256")"
