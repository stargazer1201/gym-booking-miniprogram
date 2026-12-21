param(
    [switch]$SkipBackend
)

$ErrorActionPreference = "Stop"
$RepoRoot = Split-Path -Parent $PSScriptRoot

Write-Host "==========================================================" -ForegroundColor Cyan
Write-Host "  健身房会员预约管理微信小程序 · 本地一键全仓体检脚本" -ForegroundColor Cyan
Write-Host "==========================================================" -ForegroundColor Cyan

# Step 1: 前端静态质量、Vant组件/图标、前后端契约与敏感文件检查
Write-Host "`n[1/2] 执行小程序静态质量、接口契约与安全防泄露检查..." -ForegroundColor Yellow
Push-Location $RepoRoot
try {
    node "$RepoRoot\scripts\audit_miniprogram.js"
    if ($LASTEXITCODE -ne 0) {
        Write-Host "[FAIL] 前端/安全检查未通过，请根据上方提示修复。" -ForegroundColor Red
        exit $LASTEXITCODE
    }
} finally {
    Pop-Location
}

if ($SkipBackend) {
    Write-Host "`n[2/2] 已指定 -SkipBackend，跳过后端 Maven 测试。" -ForegroundColor DarkGray
    Write-Host "`n[OK] 快速检查全部通过！" -ForegroundColor Green
    exit 0
}

# Step 2: 后端全套集成测试（含 A01-A19 真实 MySQL 并发验收）
Write-Host "`n[2/2] 执行后端全套集成与并发验收测试 (mvn test)..." -ForegroundColor Yellow
$ServerDir = Join-Path $RepoRoot "server"

if (-not $env:JAVA_HOME -and (Test-Path "D:\java_jdk_17")) {
    $env:JAVA_HOME = "D:\java_jdk_17"
    $env:Path = "$env:JAVA_HOME\bin;$env:Path"
}

Push-Location $ServerDir
try {
    mvn test
    if ($LASTEXITCODE -ne 0) {
        Write-Host "[FAIL] 后端测试未通过，请查看上方 Maven 日志。" -ForegroundColor Red
        exit $LASTEXITCODE
    }
} finally {
    Pop-Location
}

Write-Host "`n==========================================================" -ForegroundColor Green
Write-Host "  [ALL PASS] 前后端全量检查与 25 项自动化测试全部通过！" -ForegroundColor Green
Write-Host "==========================================================" -ForegroundColor Green
exit 0
