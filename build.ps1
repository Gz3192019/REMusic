# REmusic（Compose / Miuix 重构版）构建入口
# 用法: pwsh -NoProfile -File .\build.ps1 -Task assembleDebug
#       pwsh -NoProfile -File .\build.ps1 -Task assembleRelease
#       pwsh -NoProfile -File .\build.ps1 -Task release   （构建 + 产物验收）
#
# `release` 这个任务是**发布闸门**：assembleRelease 之后自动跑 scripts/verify_release.py，
# 检查 R8 有没有把 QuickJS 桥接口合并掉（v1.0.35 那个「release 包脚本源全部失败、
# debug 正常」的坑）。验收不过就以非零码退出，不能当成功交付。

param(
    [string]$Task = 'assembleDebug',
    # 期望版本号；只对 release / verify 生效。留空则跳过版本比对。
    [string]$ExpectVersionCode = '',
    [string]$ExpectVersionName = ''
)

$ErrorActionPreference = 'Stop'

$env:JAVA_HOME = 'D:\files\JAVA\jdk-22.0.2'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:GRADLE_USER_HOME = Join-Path $PSScriptRoot '.gradle-home'

Set-Location $PSScriptRoot

function Invoke-Gradle([string]$task) {
    $launcher = Join-Path $PSScriptRoot '.toolchain\gradle-9.6.0\lib\gradle-launcher-9.6.0.jar'
    if (-not (Test-Path -LiteralPath $launcher)) {
        throw "Gradle launcher not found: $launcher"
    }
    & java -cp $launcher org.gradle.launcher.GradleMain $task '--console=plain'
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle 任务 $task 失败（退出码 $LASTEXITCODE）"
    }
}

function Invoke-VerifyRelease {
    $script = Join-Path $PSScriptRoot 'scripts\verify_release.py'
    if (-not (Test-Path -LiteralPath $script)) {
        throw "验收脚本不存在: $script"
    }
    $argv = @($script)
    if ($ExpectVersionCode -and $ExpectVersionName) {
        $argv += @('--expect-version', $ExpectVersionCode, $ExpectVersionName)
    }
    & python @argv
    if ($LASTEXITCODE -ne 0) {
        throw "release 产物验收未通过（退出码 $LASTEXITCODE）—— 不要交付这个包"
    }
}

switch ($Task) {
    'release' {
        # 发布闸门第一步：Lint（带 lint-baseline.xml 基线，新增 Error 直接失败，不产出发布包）
        Invoke-Gradle 'lintDebug'
        Invoke-Gradle 'assembleRelease'
        Invoke-VerifyRelease
    }
    'lint' {
        Invoke-Gradle 'lintDebug'
    }
    'verify' {
        Invoke-VerifyRelease
    }
    default {
        Invoke-Gradle $Task
    }
}
