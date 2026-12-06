<#
.SYNOPSIS
    构建并部署 TAGLIB：前端 Vite 产物进 jar 的 static，后端打成可执行 jar（SRS 7.2 / 7.3 部署脚本）。

.DESCRIPTION
    1. frontend：npm install（缺 node_modules 时）+ npm run build；
    2. 把 frontend/dist 复制到 backend/src/main/resources/static（WebConfig 的 SPA fallback 依赖它）；
    3. backend：mvn -DskipTests package，产出 backend/target/taglib-backend-1.0.jar。

    需要 JDK 21（默认 java 若是 26，请设置 JAVA_HOME 指向 21）、Node 18+、Maven 3.8+。

.EXAMPLE
    .\deploy.ps1
    .\deploy.ps1 -SkipFrontend          # 只重新打后端 jar
    .\deploy.ps1 -MavenCmd 'C:\tools\apache-maven-3.9.16\bin\mvn.cmd'

.EXAMPLE
    # 构建完成后本地启动
    java -jar ..\target\taglib-backend-1.0.jar
#>
[CmdletBinding()]
param(
    [switch]$SkipFrontend,
    [switch]$SkipBackend,
    [string]$MavenCmd = $env:TAGLIB_MAVEN_CMD
)

$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$frontendDir = Join-Path $repoRoot 'frontend'
$backendDir = Join-Path $repoRoot 'backend'
$distDir = Join-Path $frontendDir 'dist'
$staticDir = Join-Path $backendDir 'src\main\resources\static'

function Resolve-Maven {
    if ($MavenCmd -and (Test-Path -LiteralPath $MavenCmd)) {
        return $MavenCmd
    }
    $command = Get-Command mvn -ErrorAction SilentlyContinue
    if ($command) {
        return $command.Source
    }
    if ($env:MAVEN_HOME) {
        $candidate = Join-Path $env:MAVEN_HOME 'bin\mvn.cmd'
        if (Test-Path -LiteralPath $candidate) {
            return $candidate
        }
    }
    $known = @(
        'C:\Users\Lenovo\Documents\deepseek-harness\default-workspace\tools\apache-maven-3.9.16\bin\mvn.cmd'
    )
    foreach ($candidate in $known) {
        if (Test-Path -LiteralPath $candidate) {
            return $candidate
        }
    }
    throw '未找到 Maven。请安装 Maven、设置 MAVEN_HOME，或用 -MavenCmd 指定 mvn.cmd 路径。'
}

function Assert-Java21 {
    $javaHome = $env:JAVA_HOME
    if (-not $javaHome) {
        $candidate = Get-ChildItem 'C:\Program Files\Java' -Directory -Filter 'jdk-21*' -ErrorAction SilentlyContinue |
            Select-Object -First 1
        if ($candidate) {
            $javaHome = $candidate.FullName
            $env:JAVA_HOME = $javaHome
            Write-Host "未设置 JAVA_HOME，临时使用 $javaHome" -ForegroundColor Yellow
        }
    }
    if (-not $javaHome) {
        throw '未找到 JDK 21。请安装 JDK 21 并设置 JAVA_HOME（Spring Boot 2.7 不能运行在 JDK 26 上）。'
    }
    $javaExe = Join-Path $javaHome 'bin\java.exe'
    $version = (& $javaExe -version 2>&1 | Select-Object -First 1)
    if ($version -notmatch '"21\.') {
        Write-Warning "当前 JAVA_HOME 版本可能不是 21：$version"
    }
    $env:Path = "$javaHome\bin;$env:Path"
    Write-Host "JDK：$version" -ForegroundColor DarkGray
}

if (-not $SkipFrontend) {
    Push-Location $frontendDir
    try {
        if (-not (Test-Path -LiteralPath (Join-Path $frontendDir 'node_modules'))) {
            Write-Host '安装前端依赖 npm install ...' -ForegroundColor Cyan
            & npm install --no-audit --no-fund
            if ($LASTEXITCODE -ne 0) { throw "npm install 失败，退出码 $LASTEXITCODE" }
        }
        Write-Host '构建前端 npm run build ...' -ForegroundColor Cyan
        & npm run build
        if ($LASTEXITCODE -ne 0) { throw "npm run build 失败，退出码 $LASTEXITCODE" }
    }
    finally {
        Pop-Location
    }

    if (-not (Test-Path -LiteralPath (Join-Path $distDir 'index.html'))) {
        throw "前端产物不存在：$distDir\index.html"
    }

    # 只清理并覆盖 backend 下的 static 目录，避免误删其它源码
    $resolvedBackend = (Resolve-Path -LiteralPath $backendDir).Path
    if (-not $staticDir.StartsWith($resolvedBackend, [System.StringComparison]::OrdinalIgnoreCase)) {
        throw "静态目录路径异常，拒绝清理：$staticDir"
    }
    if (Test-Path -LiteralPath $staticDir) {
        Remove-Item -LiteralPath $staticDir -Recurse -Force
    }
    New-Item -ItemType Directory -Force -Path $staticDir | Out-Null
    Copy-Item -Path (Join-Path $distDir '*') -Destination $staticDir -Recurse -Force
    Write-Host "前端产物已复制到 $staticDir" -ForegroundColor Green
}

if (-not $SkipBackend) {
    Assert-Java21
    $mvn = Resolve-Maven
    Push-Location $backendDir
    try {
        Write-Host '打包后端 mvn package ...' -ForegroundColor Cyan
        & $mvn -B -ntp -DskipTests package
        if ($LASTEXITCODE -ne 0) { throw "mvn package 失败，退出码 $LASTEXITCODE" }
    }
    finally {
        Pop-Location
    }

    $jar = Get-ChildItem -LiteralPath (Join-Path $backendDir 'target') -Filter 'taglib-backend-*.jar' |
        Where-Object { $_.Name -notlike '*.original' } |
        Sort-Object LastWriteTime -Descending |
        Select-Object -First 1
    if (-not $jar) {
        throw '未找到构建产物 jar'
    }
    Write-Host "构建完成：$($jar.FullName)" -ForegroundColor Green
    Write-Host "启动：java -jar `"$($jar.FullName)`"" -ForegroundColor DarkGray
}