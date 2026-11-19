# REmusic（Compose / Miuix 重构版）构建入口
# 用法: pwsh -NoProfile -File .\build.ps1 -Task assembleDebug

param(
    [string]$Task = 'assembleDebug'
)

$ErrorActionPreference = 'Stop'

$env:JAVA_HOME = 'D:\files\JAVA\jdk-22.0.2'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:GRADLE_USER_HOME = Join-Path $PSScriptRoot '.gradle-home'

Set-Location $PSScriptRoot

$launcher = Join-Path $PSScriptRoot '.toolchain\gradle-9.6.0\lib\gradle-launcher-9.6.0.jar'
if (-not (Test-Path -LiteralPath $launcher)) {
    throw "Gradle launcher not found: $launcher"
}

& java -cp $launcher org.gradle.launcher.GradleMain $Task '--console=plain'
