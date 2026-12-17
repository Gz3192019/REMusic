#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
release 产物验收：把「只有装了 release 包才会暴露」的缺陷拦在交付之前。

背景（v1.0.35 的教训）：
  R8 会把「只被一个匿名类实现的接口」合并进实现类并从 dex 里删掉。
  `QuickJs.set(name, 接口, 实例)` 走 JNI 的 Java 动态代理，第二个参数**必须**是接口，
  传下去成了 class 就抛 `Only interfaces can be bound. Received: class ck1`，
  于是 release 包里洛雪源 / 脚本源一条都跑不起来，而 debug 包完全正常。
  这类差异**只有构建并检查 release 产物才能发现**，人工流程必然漏。

所以这个脚本只做一件事：对 release APK 做静态检查，任何一条不过就非零退出。

用法：
    python scripts/verify_release.py                    # 验 app/build/outputs/apk/release
    python scripts/verify_release.py --apk <path>       # 验指定 APK
    python scripts/verify_release.py --expect-version 192 v-1.0.43.MIUI

退出码：0 = 全部通过；1 = 有检查项失败；2 = 环境缺件（找不到 aapt2 / dexdump / APK）。
"""
from __future__ import annotations

import argparse
import os
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from dataclasses import dataclass, field

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DEFAULT_APK_DIR = os.path.join(ROOT, "app", "build", "outputs", "apk", "release")
DEFAULT_MAPPING_DIR = os.path.join(ROOT, "app", "build", "outputs", "mapping", "release")

# SDK 位置：local.properties 的 sdk.dir 优先，其次 ANDROID_HOME / ANDROID_SDK_ROOT
def _sdk_dir() -> str | None:
    local = os.path.join(ROOT, "local.properties")
    if os.path.isfile(local):
        with open(local, "r", encoding="utf-8", errors="replace") as f:
            for line in f:
                m = re.match(r"\s*sdk\.dir\s*=\s*(.+?)\s*$", line)
                if m:
                    return m.group(1).replace("\\\\", "\\")
    for key in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        v = os.environ.get(key)
        if v and os.path.isdir(v):
            return v
    return None


def _build_tool(name: str) -> str | None:
    """在 build-tools 下找工具（Windows 带 .exe），取版本号最大的那个。"""
    sdk = _sdk_dir()
    if not sdk:
        return None
    bt = os.path.join(sdk, "build-tools")
    if not os.path.isdir(bt):
        return None
    versions = sorted(
        (d for d in os.listdir(bt) if os.path.isdir(os.path.join(bt, d))),
        key=lambda s: [int(p) if p.isdigit() else 0 for p in re.split(r"[.\-]", s)],
    )
    for v in reversed(versions):
        for cand in (name, name + ".exe"):
            p = os.path.join(bt, v, cand)
            if os.path.isfile(p):
                return p
    return None


# 必须原样是接口的四个桥：QuickJs.set 的第二个参数
BRIDGE_INTERFACES = [
    "com.re.music.data.plugin.LxRuntime$HttpBridge",
    "com.re.music.data.plugin.LxRuntime$HostBridge",
    "com.re.music.data.plugin.ScriptEngine$HttpBridge",
    "com.re.music.data.plugin.ScriptEngine$HostBridge",
]

# 形状标记方法：两个同名 HttpBridge 方法集完全相同，R8 会当成同一个接口、
# 把实现类交叉挂到别家接口上。各自加一个名字不同的标记方法就是防这个。
SHAPE_TAGS = {
    "com.re.music.data.plugin.LxRuntime$HttpBridge": "lxHttpTag",
    "com.re.music.data.plugin.ScriptEngine$HttpBridge": "scriptHttpTag",
}

# release 的 abiFilters：真机只有 arm，x86 那份 libquickjs.so 是给模拟器的
EXPECTED_ABIS = {"arm64-v8a", "armeabi-v7a"}
FORBIDDEN_ABIS = {"x86", "x86_64"}


@dataclass
class Report:
    passed: list[str] = field(default_factory=list)
    failed: list[str] = field(default_factory=list)

    def ok(self, msg: str) -> None:
        self.passed.append(msg)
        print(f"  [PASS] {msg}")

    def bad(self, msg: str) -> None:
        self.failed.append(msg)
        print(f"  [FAIL] {msg}")


def run(cmd: list[str]) -> tuple[int, str]:
    p = subprocess.run(cmd, capture_output=True, text=True, errors="replace")
    return p.returncode, (p.stdout or "") + (p.stderr or "")


def find_apk(explicit: str | None) -> str | None:
    if explicit:
        return explicit if os.path.isfile(explicit) else None
    if not os.path.isdir(DEFAULT_APK_DIR):
        return None
    apks = [f for f in os.listdir(DEFAULT_APK_DIR) if f.lower().endswith(".apk")]
    if not apks:
        return None
    # output-metadata.json 里的 outputFile 最准；退而求其次取名字最短的（app-release.apk）
    meta = os.path.join(DEFAULT_APK_DIR, "output-metadata.json")
    if os.path.isfile(meta):
        with open(meta, "r", encoding="utf-8", errors="replace") as f:
            m = re.search(r'"outputFile"\s*:\s*"([^"]+)"', f.read())
        if m and m.group(1) in apks:
            return os.path.join(DEFAULT_APK_DIR, m.group(1))
    return os.path.join(DEFAULT_APK_DIR, sorted(apks, key=len)[0])


def check_version(aapt2: str, apk: str, expect: tuple[str, str] | None, rep: Report) -> None:
    code, out = run([aapt2, "dump", "badging", apk])
    if code != 0:
        rep.bad(f"aapt2 dump badging 失败：{out.strip()[:200]}")
        return
    m = re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", out)
    if not m:
        rep.bad("aapt2 输出里解析不到 package/version 行")
        return
    pkg, vcode, vname = m.group(1), m.group(2), m.group(3)
    rep.ok(f"包名 {pkg}，versionCode={vcode}，versionName={vname}")
    if pkg != "com.re.music":
        rep.bad(f"applicationId 不是 com.re.music（实际 {pkg}）—— 装不上覆盖升级")
    if expect:
        want_code, want_name = expect
        if vcode != want_code:
            rep.bad(f"versionCode 应为 {want_code}，实际 {vcode}")
        else:
            rep.ok(f"versionCode 与期望一致（{want_code}）")
        if vname != want_name:
            rep.bad(f"versionName 应为 {want_name}，实际 {vname}")
        else:
            rep.ok(f"versionName 与期望一致（{want_name}）")


def check_bridges_in_dex(dexdump: str, apk: str, rep: Report) -> None:
    tmp = tempfile.mkdtemp(prefix="remusic-verify-")
    try:
        with zipfile.ZipFile(apk) as z:
            dexes = [n for n in z.namelist() if re.fullmatch(r"classes\d*\.dex", n)]
            if not dexes:
                rep.bad("APK 里没有 classes.dex")
                return
            z.extractall(tmp, dexes)
        rep.ok(f"解出 {len(dexes)} 个 dex：{', '.join(sorted(dexes))}")

        # dexdump -f 打印每个类的 descriptor + access flags
        blob = []
        for d in sorted(dexes):
            code, out = run([dexdump, "-f", os.path.join(tmp, d)])
            if code != 0 and not out:
                rep.bad(f"dexdump 对 {d} 失败")
                return
            blob.append(out)
        dump = "\n".join(blob)

        for iface in BRIDGE_INTERFACES:
            desc = "L" + iface.replace(".", "/") + ";"
            # 取该类 descriptor 之后紧跟的 access flags
            m = re.search(
                re.escape("Class descriptor  : '" + desc + "'") + r"\s*\n\s*Access flags\s*:\s*(0x[0-9a-fA-F]+)\s*\(([^)]*)\)",
                dump,
            )
            if not m:
                rep.bad(
                    f"{iface} 不在 dex 里 —— R8 把它合并进实现类了，"
                    f"运行时 QuickJs.set 会抛 Only interfaces can be bound"
                )
                continue
            flags, names = m.group(1), m.group(2)
            if "INTERFACE" not in names.upper():
                rep.bad(f"{iface} 不是接口了（access={flags} {names}）—— QuickJs.set 会抛异常")
                continue
            if "ABSTRACT" not in names.upper():
                rep.bad(f"{iface} 缺 ABSTRACT（access={flags} {names}）—— 接口被塞了实现，形状不对")
                continue
            rep.ok(f"{iface} 仍是接口（{flags} {names}）")

            tag = SHAPE_TAGS.get(iface)
            if tag:
                # 标记方法必须还在，否则两个 HttpBridge 会被 R8 认成同一个
                block = dump[m.end(): m.end() + 20000]
                if f"name          : '{tag}'" not in block:
                    rep.bad(f"{iface} 的形状标记方法 {tag}() 不见了 —— 两个同名 HttpBridge 会被交叉合并")
                else:
                    rep.ok(f"{iface} 的形状标记 {tag}() 在")
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def check_usage(mapping_dir: str, rep: Report) -> None:
    usage = os.path.join(mapping_dir, "usage.txt")
    if not os.path.isfile(usage):
        rep.bad(f"找不到 {usage} —— 没有 mapping 就无法证明 R8 没删桥接口，请先 assembleRelease")
        return
    with open(usage, "r", encoding="utf-8", errors="replace") as f:
        body = f.read()
    hit = [i for i in BRIDGE_INTERFACES if i in body]
    if hit:
        for i in hit:
            rep.bad(f"usage.txt 记录 {i} 被 R8 删除 —— 就是 v1.0.35 那个坑")
    else:
        rep.ok(f"usage.txt 中四个桥接口都没被删（共 {len(BRIDGE_INTERFACES)} 个）")


def check_native_libs(apk: str, rep: Report) -> None:
    with zipfile.ZipFile(apk) as z:
        libs = [n for n in z.namelist() if n.startswith("lib/") and n.endswith(".so")]
    abis = {n.split("/")[1] for n in libs}
    quickjs = {n.split("/")[1] for n in libs if n.endswith("libquickjs.so")}
    if not quickjs:
        rep.bad("APK 里没有 libquickjs.so —— 脚本引擎会直接崩")
    else:
        rep.ok(f"libquickjs.so 落在 {', '.join(sorted(quickjs))}")
    stray = abis & FORBIDDEN_ABIS
    if stray:
        rep.bad(f"release 包里混进了 {', '.join(sorted(stray))} 的 so —— abiFilters 没生效，包会变大")
    else:
        rep.ok(f"so 只在 {', '.join(sorted(abis))}（无 x86）")
    missing = EXPECTED_ABIS - abis
    if missing:
        rep.bad(f"缺 {', '.join(sorted(missing))} 的 so —— 部分机型装不上或脚本跑不起来")
    else:
        rep.ok("arm64-v8a / armeabi-v7a 都有 so")


def main() -> int:
    ap = argparse.ArgumentParser(description="REmusic release 产物验收")
    ap.add_argument("--apk", help="指定 APK 路径（默认 app/build/outputs/apk/release）")
    ap.add_argument("--mapping-dir", default=DEFAULT_MAPPING_DIR, help="mapping 目录")
    ap.add_argument(
        "--expect-version",
        nargs=2,
        metavar=("CODE", "NAME"),
        help="期望的 versionCode 与 versionName",
    )
    args = ap.parse_args()

    apk = find_apk(args.apk)
    if not apk:
        print("找不到 release APK，请先跑 assembleRelease", file=sys.stderr)
        return 2
    aapt2 = _build_tool("aapt2")
    dexdump = _build_tool("dexdump")
    if not aapt2 or not dexdump:
        print(
            "找不到 aapt2 / dexdump（检查 local.properties 的 sdk.dir 或 ANDROID_HOME）",
            file=sys.stderr,
        )
        return 2

    print(f"验收对象：{apk}")
    print(f"aapt2   ：{aapt2}")
    print(f"dexdump ：{dexdump}")
    print()

    rep = Report()
    print("[1/4] 版本与包名")
    check_version(aapt2, apk, tuple(args.expect_version) if args.expect_version else None, rep)
    print("[2/4] QuickJS 桥接口在 dex 里仍是接口")
    check_bridges_in_dex(dexdump, apk, rep)
    print("[3/4] R8 usage.txt 没有删掉桥接口")
    check_usage(args.mapping_dir, rep)
    print("[4/4] native 库落位")
    check_native_libs(apk, rep)

    print()
    if rep.failed:
        print(f"验收未通过：{len(rep.failed)} 项失败 / {len(rep.passed)} 项通过")
        for f in rep.failed:
            print(f"  - {f}")
        return 1
    print(f"验收通过：{len(rep.passed)} 项全过")
    return 0


if __name__ == "__main__":
    sys.exit(main())
