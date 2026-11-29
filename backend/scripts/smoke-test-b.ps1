# B 部分（资源文件域）接口冒烟测试：
# 先启动 MySQL（导入 db/schema.sql）与后端（8080），再在 backend 目录执行：
#   pwsh -File scripts\smoke-test-b.ps1  或  powershell -ExecutionPolicy Bypass -File scripts\smoke-test-b.ps1
$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Net.Http

$BASE = "http://localhost:8080"
$script:pass = 0
$script:fail = 0

function Check($name, $actual, $expect) {
    if ($actual -eq $expect) {
        Write-Host "[PASS] $name  code=$actual" -ForegroundColor Green
        $script:pass++
    } else {
        Write-Host "[FAIL] $name  expect=$expect actual=$actual" -ForegroundColor Red
        $script:fail++
    }
}

function New-Client {
    $handler = New-Object System.Net.Http.HttpClientHandler
    $handler.UseCookies = $true
    $handler.CookieContainer = New-Object System.Net.CookieContainer
    $client = New-Object System.Net.Http.HttpClient($handler)
    $client.BaseAddress = [Uri]$BASE
    return $client
}

function Send-Json($client, $method, $path, $jsonBody) {
    $req = New-Object System.Net.Http.HttpRequestMessage([System.Net.Http.HttpMethod]::new($method), $path)
    if ($null -ne $jsonBody) {
        $req.Content = New-Object System.Net.Http.StringContent($jsonBody, [System.Text.Encoding]::UTF8, "application/json")
    }
    $resp = $client.SendAsync($req).GetAwaiter().GetResult()
    $raw = $resp.Content.ReadAsStringAsync().GetAwaiter().GetResult()
    return [pscustomobject]@{
        StatusCode = [int]$resp.StatusCode
        Body       = ($raw | ConvertFrom-Json)
    }
}

function Send-Multipart($client, $path, $fileName, $contentType, [byte[]]$bytes, $title, $desc, $materialType, $visibility) {
    $form = New-Object System.Net.Http.MultipartFormDataContent
    $fileContent = New-Object System.Net.Http.ByteArrayContent(,$bytes)
    $fileContent.Headers.ContentType = [System.Net.Http.Headers.MediaTypeHeaderValue]::Parse($contentType)
    $form.Add($fileContent, "file", $fileName)
    $form.Add((New-Object System.Net.Http.StringContent($title, [System.Text.Encoding]::UTF8)), "title")
    $form.Add((New-Object System.Net.Http.StringContent($desc, [System.Text.Encoding]::UTF8)), "description")
    $form.Add((New-Object System.Net.Http.StringContent($materialType, [System.Text.Encoding]::UTF8)), "materialType")
    $form.Add((New-Object System.Net.Http.StringContent($visibility, [System.Text.Encoding]::UTF8)), "visibility")
    $resp = $client.PostAsync($path, $form).GetAwaiter().GetResult()
    $raw = $resp.Content.ReadAsStringAsync().GetAwaiter().GetResult()
    return [pscustomobject]@{
        StatusCode = [int]$resp.StatusCode
        Body       = ($raw | ConvertFrom-Json)
    }
}

$ts = [DateTimeOffset]::Now.ToUnixTimeSeconds()
$userA = "smkb1_$ts"
$userB = "smkb2_$ts"

$clientA = New-Client
$clientB = New-Client

try {
    # 1. 注册并登录账号 A、账号 B
    $r = Send-Json $clientA "POST" "/api/auth/register" "{`"username`":`"$userA`",`"password`":`"12345678`",`"nickname`":`"B测试甲`"}"
    Check "注册账号A" $r.Body.code "OK"
    $r = Send-Json $clientA "POST" "/api/auth/login" "{`"username`":`"$userA`",`"password`":`"12345678`"}"
    Check "登录账号A" $r.Body.code "OK"

    $r = Send-Json $clientB "POST" "/api/auth/register" "{`"username`":`"$userB`",`"password`":`"12345678`",`"nickname`":`"B测试乙`"}"
    Check "注册账号B" $r.Body.code "OK"
    $r = Send-Json $clientB "POST" "/api/auth/login" "{`"username`":`"$userB`",`"password`":`"12345678`"}"
    Check "登录账号B" $r.Body.code "OK"

    # 2. 上传正常 PDF
    $pdfBytes = [System.Text.Encoding]::UTF8.GetBytes("%PDF-1.7`n1 0 obj`n<<>>`nendobj`n")
    $r = Send-Multipart $clientA "/api/resources" "操作系统期末真题.pdf" "application/pdf" $pdfBytes "2024操作系统期末真题" "含参考答案" "EXAM" "PRIVATE"
    Check "上传正常PDF" $r.Body.code "OK"
    Check "上传后状态为ACTIVE" $r.Body.data.status "ACTIVE"
    $resourceId = $r.Body.data.resourceId

    # 3. 上传伪造 PDF（EXE 文件头改名 .pdf）应被拦截
    $mzBytes = [byte[]](0x4D, 0x5A, 0x90, 0x00, 0x03, 0x00)
    $r = Send-Multipart $clientA "/api/resources" "伪造.pdf" "application/pdf" $mzBytes "伪造文件" "" "NOTE" "PRIVATE"
    Check "伪造PDF魔数拦截" $r.Body.code "RESOURCE_EXTENSION_NOT_ALLOWED"

    # 4. 调用 A 的 /api/profile/my-resources 验证能查到刚上传的资源
    $r = Send-Json $clientA "GET" "/api/profile/my-resources?page=1&page_size=20" $null
    Check "查询我的资源列表" $r.Body.code "OK"
    $found = $r.Body.data.list | Where-Object { [string]$_.resourceId -eq [string]$resourceId }
    Check "我的资源列表包含新上传资源" ($null -ne $found) "True"

    # 5. 账号 A 编辑元数据
    $r = Send-Json $clientA "PUT" "/api/resources/$resourceId" "{`"title`":`"2024操作系统期末真题(修订)`",`"materialType`":`"COURSEWARE`"}"
    Check "owner编辑元数据" $r.Body.code "OK"
    Check "更新后标题生效" $r.Body.data.title "2024操作系统期末真题(修订)"

    # 6. 账号 A 切换可见性为 PUBLIC
    $r = Send-Json $clientA "PATCH" "/api/resources/$resourceId/visibility" "{`"visibility`":`"PUBLIC`"}"
    Check "owner切换可见性" $r.Body.code "OK"
    Check "切换后为PUBLIC" $r.Body.data.visibility "PUBLIC"

    # 7. 账号 B 尝试越权修改、切可见性、删除，均应返回 RESOURCE_FORBIDDEN
    $r = Send-Json $clientB "PUT" "/api/resources/$resourceId" "{`"title`":`"恶意篡改`"}"
    Check "非owner编辑拦截" $r.Body.code "RESOURCE_FORBIDDEN"
    $r = Send-Json $clientB "PATCH" "/api/resources/$resourceId/visibility" "{`"visibility`":`"PRIVATE`"}"
    Check "非owner切可见性拦截" $r.Body.code "RESOURCE_FORBIDDEN"
    $r = Send-Json $clientB "DELETE" "/api/resources/$resourceId" $null
    Check "非owner删除拦截" $r.Body.code "RESOURCE_FORBIDDEN"

    # 8. 账号 A 逻辑删除资源
    $r = Send-Json $clientA "DELETE" "/api/resources/$resourceId" $null
    Check "owner逻辑删除" $r.Body.code "OK"

    # 9. 删除后从 my-resources 列表中消失
    $r = Send-Json $clientA "GET" "/api/profile/my-resources?page=1&page_size=20" $null
    $stillThere = $r.Body.data.list | Where-Object { [string]$_.resourceId -eq [string]$resourceId }
    Check "删除后不再出现在我的资源" ($null -eq $stillThere) "True"
}
finally {
    $clientA.Dispose()
    $clientB.Dispose()
}

Write-Host ""
Write-Host "通过 $script:pass  失败 $script:fail"
if ($script:fail -gt 0) { exit 1 }
