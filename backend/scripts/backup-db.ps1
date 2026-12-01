<#
.SYNOPSIS
    手动备份 taglib 数据库（SRS 7.2：提供手动备份脚本，配置集中在配置文件/环境变量）。

.DESCRIPTION
    使用 mysqldump 导出一致性快照（--single-transaction），默认输出到仓库根目录 backups/，
    文件名形如 taglib_20260101_030000.sql，默认保留 14 天。

    连接信息优先取参数，其次取环境变量 TAGLIB_DB_USERNAME / TAGLIB_DB_PASSWORD，
    与 backend/src/main/resources/application.yml 中的数据源配置保持一致。

.EXAMPLE
    # 使用环境变量中的账号密码
    .\backup-db.ps1

.EXAMPLE
    # 指定输出目录、压缩并保留 30 天
    .\backup-db.ps1 -OutDir D:\backups -Compress -KeepDays 30

.NOTES
    恢复：mysql -u root -p taglib < backups\taglib_20260101_030000.sql
#>
[CmdletBinding()]
param(
    [string]$Database = 'taglib',
    [string]$HostName = '127.0.0.1',
    [int]$Port = 3306,
    [string]$User = $env:TAGLIB_DB_USERNAME,
    [string]$Password = $env:TAGLIB_DB_PASSWORD,
    [string]$OutDir,
    [int]$KeepDays = 14,
    [switch]$Compress
)

$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
if (-not $OutDir) {
    $OutDir = Join-Path $repoRoot 'backups'
}

function Resolve-MySqlDump {
    $command = Get-Command mysqldump -ErrorAction SilentlyContinue
    if ($command) {
        return $command.Source
    }
    # 便携版 MySQL：把 bin 目录指到 TAGLIB_MYSQL_BIN 即可，无需改 PATH
    if ($env:TAGLIB_MYSQL_BIN) {
        $candidate = Join-Path $env:TAGLIB_MYSQL_BIN 'mysqldump.exe'
        if (Test-Path -LiteralPath $candidate) {
            return $candidate
        }
    }
    $candidates = @(
        'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysqldump.exe',
        'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysqldump.exe',
        'C:\Program Files\MariaDB 11.4\bin\mysqldump.exe',
        'C:\Program Files\MariaDB 10.11\bin\mysqldump.exe'
    )
    foreach ($candidate in $candidates) {
        if (Test-Path -LiteralPath $candidate) {
            return $candidate
        }
    }
    throw '未找到 mysqldump。请安装 MySQL 客户端并加入 PATH，或用 -User/-Password 手动指定后重试。'
}

if (-not $User) {
    $User = Read-Host 'MySQL 用户名'
}
if (-not $Password) {
    $secure = Read-Host "MySQL 密码（用户 $User）" -AsSecureString
    $Password = [System.Net.NetworkCredential]::new('', $secure).Password
}

$dump = Resolve-MySqlDump
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

$stamp = Get-Date -Format 'yyyyMMdd_HHmmss'
$sqlPath = Join-Path $OutDir "taglib_$stamp.sql"

Write-Host "备份 $Database@$HostName`:$Port → $sqlPath" -ForegroundColor Cyan

# 用 MYSQL_PWD 传密码，避免出现在命令行/进程列表里；结束后立即清除。
# 说明：不让 mysqldump 直接 --result-file 写仓库目录——Windows“受控文件夹访问”等
# 安全策略会拦截第三方 exe 写 Desktop/Documents（OS errno 13），改为 PowerShell 接收
# 标准输出后落盘，文件创建者始终是 PowerShell，兼容性更好。
$errFile = Join-Path ([System.IO.Path]::GetTempPath()) "taglib_dump_$stamp.err"
$env:MYSQL_PWD = $Password
$previousEncoding = [Console]::OutputEncoding
try {
    [Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
    & $dump `
        "--host=$HostName" `
        "--port=$Port" `
        "--user=$User" `
        '--single-transaction' `
        '--quick' `
        '--no-tablespaces' `
        '--routines' `
        '--triggers' `
        '--default-character-set=utf8mb4' `
        '--databases' $Database 2>$errFile |
        Set-Content -LiteralPath $sqlPath -Encoding utf8NoBOM
    if ($LASTEXITCODE -ne 0) {
        $detail = if (Test-Path -LiteralPath $errFile) { (Get-Content -LiteralPath $errFile -Raw).Trim() } else { '' }
        throw "mysqldump 执行失败，退出码 $LASTEXITCODE。$detail"
    }
}
finally {
    [Console]::OutputEncoding = $previousEncoding
    Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $errFile -Force -ErrorAction SilentlyContinue
}

$file = Get-Item -LiteralPath $sqlPath
if ($file.Length -lt 1024) {
    throw "备份文件异常（$($file.Length) 字节），请检查数据库是否存在以及账号权限。"
}

$resultPath = $sqlPath
if ($Compress) {
    $zipPath = [System.IO.Path]::ChangeExtension($sqlPath, '.sql.zip')
    Compress-Archive -LiteralPath $sqlPath -DestinationPath $zipPath -Force
    Remove-Item -LiteralPath $sqlPath -Force
    $resultPath = $zipPath
}

# 保留策略：按最后写入时间清理过期备份，避免磁盘被占满
$cutoff = (Get-Date).AddDays(-$KeepDays)
Get-ChildItem -LiteralPath $OutDir -File |
    Where-Object { $_.Name -like 'taglib_*.sql*' -and $_.LastWriteTime -lt $cutoff } |
    ForEach-Object {
        Write-Host "删除过期备份 $($_.Name)" -ForegroundColor DarkGray
        Remove-Item -LiteralPath $_.FullName -Force
    }

$sizeMb = [math]::Round((Get-Item -LiteralPath $resultPath).Length / 1MB, 2)
Write-Host "备份完成：$resultPath（$sizeMb MB），保留 $KeepDays 天" -ForegroundColor Green
if ($Compress) {
    Write-Host "恢复：先解压 $resultPath，再执行 mysql -u root -p $Database < 解压出的 .sql" -ForegroundColor DarkGray
}
else {
    Write-Host "恢复命令：mysql -u root -p $Database < $resultPath" -ForegroundColor DarkGray
}