<#
.SYNOPSIS
    本地启动 TAGLIB 后端（读取 jar 同目录外置配置或环境变量）。

.DESCRIPTION
    Spring Boot 2.7 需要 JDK 21：脚本优先使用 JAVA_HOME，其次自动查找
    C:\Program Files\Java\jdk-21*。数据库账号从环境变量读取：
      $env:TAGLIB_DB_USERNAME / $env:TAGLIB_DB_PASSWORD
    也可直接改 backend/src/main/resources/application.yml 的默认值。

.EXAMPLE
    .\run-local.ps1
    .\run-local.ps1 -Jar ..\target\taglib-backend-1.0.jar -Profile prod
#>
[CmdletBinding()]
param(
    [string]$Jar,
    [string]$Profile = 'dev',
    [string]$JavaHome = $env:JAVA_HOME
)

$ErrorActionPreference = 'Stop'

$backendDir = Split-Path -Parent $PSScriptRoot

if (-not $Jar) {
    $candidate = Get-ChildItem -LiteralPath (Join-Path $backendDir 'target') -Filter 'taglib-backend-*.jar' -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -notlike '*.original' } |
        Sort-Object LastWriteTime -Descending |
        Select-Object -First 1
    if (-not $candidate) {
        throw '未找到 jar，请先运行 .\deploy.ps1 构建。'
    }
    $Jar = $candidate.FullName
}

if (-not $JavaHome) {
    $JavaHome = (Get-ChildItem 'C:\Program Files\Java' -Directory -Filter 'jdk-21*' -ErrorAction SilentlyContinue |
        Select-Object -First 1).FullName
}
if (-not $JavaHome) {
    throw '未找到 JDK 21，请设置 JAVA_HOME（Spring Boot 2.7 不能运行在 JDK 26 上）。'
}

$java = Join-Path $JavaHome 'bin\java.exe'
Write-Host "启动 $Jar（profile=$Profile）" -ForegroundColor Cyan
& $java -jar $Jar "--spring.profiles.active=$Profile"