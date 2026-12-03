<#
.SYNOPSIS
    管理员后台联调用例（SRS 7.1 / 7.2 / 7.3 + EXT-02 / EXT-03 / EXT-06）。

.DESCRIPTION
    覆盖：鉴权（401/403 ADMIN_REQUIRED）、资源审核列表与下架参数校验、公共标签
    新增/重名拒绝/修改/禁用/重复禁用/启用、审计日志检索、统计总览与按日聚合重算、
    清理任务试运行。全部用例只读或使用“冒烟测试-时间戳”临时标签，不会下架真实资源。

    运行前：
      1. 已执行 db/schema.sql 与 db/seed-admin.sql（admin、demo 账号）；
      2. 后端已启动在 http://localhost:8080。

.EXAMPLE
    .\admin-smoke-test.ps1
    .\admin-smoke-test.ps1 -Base http://localhost:8080
#>
[CmdletBinding()]
param(
    [string]$Base = 'http://localhost:8080',
    [string]$AdminUser = 'admin',
    [string]$AdminPassword = 'Admin@123456',
    [string]$NormalUser = 'demo',
    [string]$NormalPassword = 'Demo@123456'
)

$ErrorActionPreference = 'Stop'

$script:pass = 0
$script:fail = 0

function Check {
    param([string]$Name, [bool]$Condition, [string]$Detail = '')
    if ($Condition) {
        $script:pass++
        Write-Host "  [PASS] $Name" -ForegroundColor Green
    }
    else {
        $script:fail++
        Write-Host "  [FAIL] $Name $Detail" -ForegroundColor Red
    }
}

function CheckEqual {
    param([string]$Name, $Actual, $Expected)
    Check -Name $Name -Condition ($Actual -eq $Expected) -Detail "(期望 $Expected，实际 $Actual)"
}

function Invoke-Api {
    param(
        [string]$Method,
        [string]$Path,
        $Body = $null,
        $Session = $null,
        [int]$TimeoutSec = 20
    )
    $request = @{
        Uri                = "$Base$Path"
        Method             = $Method
        SkipHttpErrorCheck = $true
        TimeoutSec         = $TimeoutSec
    }
    if ($null -ne $Session) {
        $request.WebSession = $Session
    }
    if ($null -ne $Body) {
        $request.ContentType = 'application/json; charset=utf-8'
        $request.Body = [System.Text.Encoding]::UTF8.GetBytes(($Body | ConvertTo-Json -Depth 6 -Compress))
    }
    $response = Invoke-WebRequest @request
    $json = $null
    if ($response.Content) {
        try {
            $json = $response.Content | ConvertFrom-Json
        }
        catch {
            $json = $null
        }
    }
    return [pscustomobject]@{
        Status = [int]$response.StatusCode
        Json   = $json
        Raw    = $response.Content
    }
}

function New-Session {
    return New-Object Microsoft.PowerShell.Commands.WebRequestSession
}

Write-Host "TAGLIB 管理员后台联调：$Base" -ForegroundColor Cyan

# ------------------------------------------------------------------ 1. 鉴权
Write-Host '1. 鉴权与角色隔离' -ForegroundColor Yellow
$anonymous = Invoke-Api -Method GET -Path '/api/admin/stats/overview'
CheckEqual '未登录访问后台接口应 401' $anonymous.Status 401

$normalSession = New-Session
$normalLogin = Invoke-Api -Method POST -Path '/api/auth/login' `
    -Body @{ username = $NormalUser; password = $NormalPassword } -Session $normalSession
CheckEqual '普通用户登录' $normalLogin.Json.code 'OK'

$normalOverview = Invoke-Api -Method GET -Path '/api/admin/stats/overview' -Session $normalSession
Check '普通用户访问后台被拒绝' ($normalOverview.Status -eq 403 -or $normalOverview.Json.code -eq 'ADMIN_REQUIRED') `
    "(期望 403/ADMIN_REQUIRED，实际 HTTP $($normalOverview.Status) / $($normalOverview.Json.code))"

$adminSession = New-Session
$adminLogin = Invoke-Api -Method POST -Path '/api/auth/login' `
    -Body @{ username = $AdminUser; password = $AdminPassword } -Session $adminSession
CheckEqual '管理员登录' $adminLogin.Json.code 'OK'
CheckEqual '登录角色为 ADMIN' $adminLogin.Json.data.role 'ADMIN'

# ------------------------------------------------------------------ 2. 统计
Write-Host '2. 统计总览与按日聚合（EXT-06）' -ForegroundColor Yellow
$overview = Invoke-Api -Method GET -Path '/api/admin/stats/overview' -Session $adminSession
CheckEqual '总览接口' $overview.Json.code 'OK'
Check '总览包含 uploadTotal' ($null -ne $overview.Json.data.uploadTotal)
Check '总览包含 downloadTotal' ($null -ne $overview.Json.data.downloadTotal)
Check '总览包含 resourceTotal' ($null -ne $overview.Json.data.resourceTotal)

$daily = Invoke-Api -Method GET -Path '/api/admin/stats/daily?days=7' -Session $adminSession
CheckEqual '按日统计接口' $daily.Json.code 'OK'
CheckEqual '近 7 天返回 7 个数据点' @($daily.Json.data.list).Count 7
$dates = @($daily.Json.data.list | ForEach-Object { $_.statDate })
Check '按日统计按日期升序且无空洞' (($dates -join ',') -eq ((@($dates | Sort-Object) -join ',')))
Check '按日统计字段完整' ($null -ne $daily.Json.data.list[0].uploadCount -and $null -ne $daily.Json.data.list[0].downloadCount -and $null -ne $daily.Json.data.list[0].activeResources)

$rebuild = Invoke-Api -Method POST -Path '/api/admin/stats/rebuild?days=3' -Session $adminSession
CheckEqual '统计重算接口' $rebuild.Json.code 'OK'

# ------------------------------------------------------------------ 3. 资源审核
Write-Host '3. 资源审核（7.1.0 / 3.3.7.1）' -ForegroundColor Yellow
$resources = Invoke-Api -Method GET -Path '/api/admin/resources?page=1&page_size=10' -Session $adminSession
CheckEqual '资源列表接口' $resources.Json.code 'OK'
CheckEqual '分页大小回显 10' $resources.Json.data.pageSize 10
Check '资源列表返回数组' ($resources.Json.data.list -is [array] -or $null -eq $resources.Json.data.list)

$filtered = Invoke-Api -Method GET -Path '/api/admin/resources?material_type=COURSEWARE&page_size=10' -Session $adminSession
CheckEqual '资源类型过滤接口' $filtered.Json.code 'OK'
$wrongType = @($filtered.Json.data.list | Where-Object { $_.materialType -ne 'COURSEWARE' })
CheckEqual '类型过滤结果全部为 COURSEWARE' $wrongType.Count 0

$badStatus = Invoke-Api -Method GET -Path '/api/admin/resources?status=NOT_A_STATUS' -Session $adminSession
CheckEqual '非法状态枚举返回 PARAM_ERROR' $badStatus.Json.code 'PARAM_ERROR'

$noReason = Invoke-Api -Method DELETE -Path '/api/admin/resources/999999' -Body @{} -Session $adminSession
CheckEqual '下架缺少原因返回 PARAM_ERROR' $noReason.Json.code 'PARAM_ERROR'

$notFound = Invoke-Api -Method DELETE -Path '/api/admin/resources/999999' -Body @{ reason = '联调测试：资源不存在' } -Session $adminSession
CheckEqual '下架不存在资源返回 RESOURCE_NOT_FOUND' $notFound.Json.code 'RESOURCE_NOT_FOUND'

# ------------------------------------------------------------------ 4. 公共标签
Write-Host '4. 公共标签管理（7.1.0 / 3.3.7.2）' -ForegroundColor Yellow
$tagName = "冒烟测试-$(Get-Date -Format 'MMddHHmmss')"
$create = Invoke-Api -Method POST -Path '/api/admin/tags' `
    -Body @{ tagName = $tagName; dimension = 'OTHER' } -Session $adminSession
CheckEqual '新增公共标签' $create.Json.code 'OK'
$tagId = $create.Json.data.tagId
Check '新增返回 tagId' ($null -ne $tagId)

$duplicate = Invoke-Api -Method POST -Path '/api/admin/tags' `
    -Body @{ tagName = " $tagName "; dimension = 'OTHER' } -Session $adminSession
CheckEqual '同分类重名（含空格）返回 TAG_INVALID' $duplicate.Json.code 'TAG_INVALID'

$badDimension = Invoke-Api -Method POST -Path '/api/admin/tags' `
    -Body @{ tagName = "$tagName-B"; dimension = 'NOT_A_DIM' } -Session $adminSession
CheckEqual '非法标签分类返回 PARAM_ERROR' $badDimension.Json.code 'PARAM_ERROR'

$renamed = "$tagName-改"
$update = Invoke-Api -Method PUT -Path "/api/admin/tags/$tagId" `
    -Body @{ tagName = $renamed; dimension = 'COURSE' } -Session $adminSession
CheckEqual '修改公共标签' $update.Json.code 'OK'
CheckEqual '修改后名称生效' $update.Json.data.tagName $renamed
CheckEqual '修改后分类生效' $update.Json.data.dimension 'COURSE'

$disable = Invoke-Api -Method PATCH -Path "/api/admin/tags/$tagId/disable" -Session $adminSession
CheckEqual '禁用公共标签' $disable.Json.code 'OK'
CheckEqual '禁用改变状态' $disable.Json.data.changed $true

$disableAgain = Invoke-Api -Method PATCH -Path "/api/admin/tags/$tagId/disable" -Session $adminSession
CheckEqual '重复禁用幂等（changed=false）' $disableAgain.Json.data.changed $false

$keyword = [uri]::EscapeDataString($renamed)
$tagList = Invoke-Api -Method GET -Path "/api/admin/tags?keyword=$keyword&page_size=10" -Session $adminSession
CheckEqual '标签检索接口' $tagList.Json.code 'OK'
Check '同名标签可被检索到' (@($tagList.Json.data.list | Where-Object { $_.tagId -eq $tagId }).Count -eq 1)
Check '禁用状态已落库' (@($tagList.Json.data.list | Where-Object { $_.tagId -eq $tagId -and $_.status -eq 'DISABLED' }).Count -eq 1)

$enable = Invoke-Api -Method PATCH -Path "/api/admin/tags/$tagId/enable" -Session $adminSession
CheckEqual '启用公共标签' $enable.Json.code 'OK'
CheckEqual '启用改变状态' $enable.Json.data.changed $true

# ------------------------------------------------------------------ 5. 审计
Write-Host '5. 审计日志（EXT-02）' -ForegroundColor Yellow
$audit = Invoke-Api -Method GET -Path '/api/admin/audit-logs?action=CREATE_TAG&page_size=10' -Session $adminSession
CheckEqual '审计检索接口' $audit.Json.code 'OK'
Check '新增标签已写入审计' ([int]$audit.Json.data.total -ge 1)
Check '审计记录包含 actorId/action/targetType/result' `
    ($null -ne $audit.Json.data.list[0].actorId -and $null -ne $audit.Json.data.list[0].action -and $null -ne $audit.Json.data.list[0].targetType -and $null -ne $audit.Json.data.list[0].result)
Check '审计详情不含明文密码' (-not ($audit.Raw -match 'password'))

$today = (Get-Date).ToString('yyyy-MM-dd')
$auditRange = Invoke-Api -Method GET -Path "/api/admin/audit-logs?from=$today&to=$today&page_size=10" -Session $adminSession
CheckEqual '审计按时间范围检索' $auditRange.Json.code 'OK'

$badDate = Invoke-Api -Method GET -Path '/api/admin/audit-logs?from=2026-13-99' -Session $adminSession
CheckEqual '非法日期返回 PARAM_ERROR' $badDate.Json.code 'PARAM_ERROR'

# ------------------------------------------------------------------ 6. 维护任务
Write-Host '6. 清理任务（EXT-03）' -ForegroundColor Yellow
$cleanup = Invoke-Api -Method POST -Path '/api/admin/maintenance/cleanup?dry_run=true' -Session $adminSession
CheckEqual '清理试运行接口' $cleanup.Json.code 'OK'
CheckEqual '试运行标记正确' $cleanup.Json.data.dryRun $true
Check '试运行输出影响面' ($null -ne $cleanup.Json.data.affectedTotal -and $null -ne $cleanup.Json.data.batches)

$cleanupAudit = Invoke-Api -Method GET -Path '/api/admin/audit-logs?action=CLEANUP_TEMP_FILES&page_size=10' -Session $adminSession
Check '清理任务结果写入审计' ([int]$cleanupAudit.Json.data.total -ge 1)

# ------------------------------------------------------------------ 7. 退出
Write-Host '7. 退出登录' -ForegroundColor Yellow
$logout = Invoke-Api -Method POST -Path '/api/auth/logout' -Session $adminSession
CheckEqual '退出登录' $logout.Json.code 'OK'
$afterLogout = Invoke-Api -Method GET -Path '/api/admin/stats/overview' -Session $adminSession
CheckEqual '退出后再次访问后台返回 401' $afterLogout.Status 401

Write-Host ''
$total = $script:pass + $script:fail
if ($script:fail -eq 0) {
    Write-Host "全部通过：$($script:pass)/$total" -ForegroundColor Green
}
else {
    Write-Host "通过 $($script:pass) 失败 $($script:fail)（共 $total）" -ForegroundColor Red
    exit 1
}