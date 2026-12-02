<#
  D 模块（检索与互动）冒烟测试 —— SRS 4.1.0 / 4.2.0 / 4.3.0 / 4.4.0 / 5.1.0 / 5.2.0 / 5.3.0

  前置条件
    1. MySQL 已建 taglib 库并执行过 db/schema.sql
    2. 后端已在 8080 端口启动（backend 目录下 mvn spring-boot:run）

  用法（两种 PowerShell 都可以）
    powershell -ExecutionPolicy Bypass -File scripts\smoke-test-d.ps1
    pwsh -File scripts\smoke-test-d.ps1

  说明
    脚本可重复执行：先清理再灌数据，测试用户固定为 dtest_alice / dtest_bob。
    断言失败时退出码为 1，可直接接进 CI 或联调脚本。
#>
param(
    [string]$BaseUrl = "http://127.0.0.1:8080",
    [string]$MysqlExe = "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe",
    [string]$DbUser = "jim666",
    [string]$DbPassword = "Yan6666"
)

$ErrorActionPreference = "Continue"
$script:pass = 0
$script:fail = 0

# ---------- 通用工具 ----------

function Check($name, $actual, $expect) {
    if ("$actual" -eq "$expect") {
        Write-Host ("  [PASS] {0}  -> {1}" -f $name, $actual) -ForegroundColor Green
        $script:pass++
    } else {
        Write-Host ("  [FAIL] {0}  期望={1} 实际={2}" -f $name, $expect, $actual) -ForegroundColor Red
        $script:fail++
    }
}

# 统一解成 UTF-8：Spring 返回的 Content-Type 是 application/json 不带 charset，
# Windows PowerShell 5.1 会按 Latin-1 解码导致中文乱码，这里直接取原始字节。
function Read-Json($resp) {
    if ($null -eq $resp) { return $null }
    $bytes = $resp.RawContentStream.ToArray()
    if ($bytes.Length -eq 0) { return $null }
    $text = [System.Text.Encoding]::UTF8.GetString($bytes)
    try { return $text | ConvertFrom-Json } catch { return $null }
}

function Api($method, $path, $body, $session) {
    $p = @{ Uri = "$BaseUrl$path"; Method = $method; UseBasicParsing = $true }
    if ($session) { $p.WebSession = $session }
    if ($null -ne $body) {
        $p.ContentType = "application/json;charset=UTF-8"
        # 允许两种用法：传 hashtable（自动序列化）或直接传 JSON 字符串（避免二次序列化）
        $p.Body = if ($body -is [string]) { $body } else { $body | ConvertTo-Json -Compress }
    }
    try {
        $resp = Invoke-WebRequest @p
        return @{ status = [int]$resp.StatusCode; body = (Read-Json $resp) }
    } catch {
        $status = 0
        if ($_.Exception.Response) { $status = [int]$_.Exception.Response.StatusCode }
        $parsed = $null
        if ($_.ErrorDetails.Message) { try { $parsed = $_.ErrorDetails.Message | ConvertFrom-Json } catch { } }
        return @{ status = $status; body = $parsed }
    }
}

function SqlOne($query) {
    $out = & $MysqlExe -u $DbUser "-p$DbPassword" -N -B --default-character-set=utf8mb4 `
        -e "USE taglib; $query" 2>$null
    return ($out | Select-Object -First 1)
}

$sqlDir = Join-Path $env:TEMP "taglib-smoke"
New-Item -ItemType Directory -Force -Path $sqlDir | Out-Null

function Invoke-SqlText($name, $sql) {
    $path = Join-Path $sqlDir "$name.sql"
    [System.IO.File]::WriteAllText($path, $sql, (New-Object System.Text.UTF8Encoding($false)))
    & $MysqlExe -u $DbUser "-p$DbPassword" --default-character-set=utf8mb4 -e "source $path" 2>$null | Out-Null
}

# ---------- 测试数据 ----------

$resetSql = @'
USE taglib;
SET @a := (SELECT user_id FROM user WHERE username = 'dtest_alice');
SET @b := (SELECT user_id FROM user WHERE username = 'dtest_bob');
DELETE FROM rating          WHERE user_id IN (@a, @b);
DELETE FROM favorite        WHERE user_id IN (@a, @b);
DELETE FROM download_record WHERE user_id IN (@a, @b);
DELETE rt FROM resource_tag rt JOIN resource r ON rt.resource_id = r.resource_id WHERE r.owner_id IN (@a, @b);
DELETE fo FROM file_object fo JOIN resource r ON fo.resource_id = r.resource_id WHERE r.owner_id IN (@a, @b);
DELETE FROM resource WHERE owner_id IN (@a, @b);
DELETE FROM tag WHERE creator_id = 0 AND tag_name IN ('计组', '期末', '2025', '课件', '禁用标签');
DELETE FROM user WHERE username IN ('dtest_alice', 'dtest_bob');
'@

$seedSql = @'
USE taglib;
SET @a := (SELECT user_id FROM user WHERE username = 'dtest_alice');
SET @b := (SELECT user_id FROM user WHERE username = 'dtest_bob');

INSERT INTO tag (tag_name, dimension, scope, creator_id, status) VALUES
  ('计组',     'COURSE',   'PUBLIC', 0, 'ACTIVE'),
  ('期末',     'EXAM',     'PUBLIC', 0, 'ACTIVE'),
  ('2025',     'YEAR',     'PUBLIC', 0, 'ACTIVE'),
  ('课件',     'MATERIAL', 'PUBLIC', 0, 'ACTIVE'),
  ('禁用标签', 'OTHER',    'PUBLIC', 0, 'DISABLED');

SET @t1 := (SELECT tag_id FROM tag WHERE tag_name = '计组'     AND creator_id = 0);
SET @t2 := (SELECT tag_id FROM tag WHERE tag_name = '期末'     AND creator_id = 0);
SET @t3 := (SELECT tag_id FROM tag WHERE tag_name = '2025'     AND creator_id = 0);
SET @t4 := (SELECT tag_id FROM tag WHERE tag_name = '课件'     AND creator_id = 0);

INSERT INTO resource (owner_id, title, description, material_type, visibility, status, download_count) VALUES
  (@a, '计组第五章课件',   '流水线与指令系统讲义', 'COURSEWARE', 'PUBLIC',  'ACTIVE',  5),
  (@b, '计组期末试卷2025', '往年期末真题',         'EXAM',       'PUBLIC',  'ACTIVE',  60),
  (@b, '计组习题册',       '课后习题',             'EXERCISE',   'PUBLIC',  'ACTIVE',  1),
  (@b, '计组私有笔记',     '仅自己可见',           'NOTE',       'PRIVATE', 'ACTIVE',  0),
  (@a, '计组已下架课件',   '管理员下架',           'COURSEWARE', 'PUBLIC',  'BLOCKED', 0);

SET @r1 := (SELECT resource_id FROM resource WHERE owner_id = @a AND title = '计组第五章课件');
SET @r2 := (SELECT resource_id FROM resource WHERE owner_id = @b AND title = '计组期末试卷2025');
SET @r3 := (SELECT resource_id FROM resource WHERE owner_id = @b AND title = '计组习题册');
SET @r4 := (SELECT resource_id FROM resource WHERE owner_id = @b AND title = '计组私有笔记');
SET @r5 := (SELECT resource_id FROM resource WHERE owner_id = @a AND title = '计组已下架课件');

INSERT INTO resource_tag (resource_id, tag_id) VALUES
  (@r1, @t1), (@r1, @t2), (@r1, @t3), (@r1, @t4),
  (@r2, @t1), (@r2, @t2),
  (@r3, @t1),
  (@r4, @t1), (@r4, @t2), (@r4, @t3),
  (@r5, @t1);

INSERT INTO file_object (file_id, resource_id, original_name, storage_key, extension, mime_type,
                         size_bytes, scan_status, storage_status)
VALUES ('test-file-0001', @r1, '计组第五章课件.txt', '202611/testfile.txt', 'txt', 'text/plain',
        27, 'PASSED', 'AVAILABLE');
'@

Write-Host "== 准备测试数据 ==" -ForegroundColor Cyan
Invoke-SqlText "reset" $resetSql
foreach ($name in @("dtest_alice", "dtest_bob")) {
    $body = @{ username = $name; password = "pass1234"; nickname = $name } | ConvertTo-Json -Compress
    $r = Api POST "/api/auth/register" $body $null
    Write-Host ("  注册 {0} -> {1}" -f $name, $r.body.code)
}
Invoke-SqlText "seed" $seedSql

# 下载测试需要一个真实文件：路径相对 backend 目录
$uploadFile = Join-Path (Split-Path $PSScriptRoot -Parent) "data\upload\202611\testfile.txt"
New-Item -ItemType Directory -Force -Path (Split-Path $uploadFile) | Out-Null
[System.IO.File]::WriteAllText($uploadFile, ('x' * 27))

# ---------- 取 id（全部用 ASCII 条件，避免命令行传中文） ----------
$tCourse = SqlOne "SELECT tag_id FROM tag WHERE dimension='COURSE'   AND status='ACTIVE'"
$tExam = SqlOne "SELECT tag_id FROM tag WHERE dimension='EXAM'     AND status='ACTIVE'"
$tYear = SqlOne "SELECT tag_id FROM tag WHERE dimension='YEAR'     AND status='ACTIVE'"
$tDisabled = SqlOne "SELECT tag_id FROM tag WHERE status='DISABLED' LIMIT 1"
$r1 = SqlOne "SELECT resource_id FROM resource WHERE download_count=5 LIMIT 1"
$r2 = SqlOne "SELECT resource_id FROM resource WHERE download_count=60 LIMIT 1"
$r3 = SqlOne "SELECT resource_id FROM resource WHERE download_count=1 LIMIT 1"
$rPrivate = SqlOne "SELECT resource_id FROM resource WHERE visibility='PRIVATE' LIMIT 1"
Write-Host ("  标签 COURSE={0} EXAM={1} YEAR={2} 禁用={3}；资源 r1={4} r2={5} r3={6} 私有={7}" -f `
        $tCourse, $tExam, $tYear, $tDisabled, $r1, $r2, $r3, $rPrivate)

# ---------- 1. 未登录 ----------
Write-Host "`n== 1. 未登录访问检索 ==" -ForegroundColor Cyan
$r = Api GET "/api/search" $null $null
Check "未登录返回 401" $r.status 401

# ---------- 2. 登录 ----------
Write-Host "`n== 2. 登录 ==" -ForegroundColor Cyan
$login = Invoke-WebRequest -Uri "$BaseUrl/api/auth/login" -Method Post `
    -ContentType "application/json;charset=UTF-8" `
    -Body '{"username":"dtest_alice","password":"pass1234"}' `
    -SessionVariable sess -UseBasicParsing
Check "登录成功" (Read-Json $login).code "OK"

# ---------- 3. 检索：单个/多个标签交集 ----------
Write-Host "`n== 3. 检索：单标签 / 多标签交集 ==" -ForegroundColor Cyan
$r = Api GET "/api/search" $null $sess
Check "无条件 total（不含私有与已下架）" $r.body.data.total 3
Check "默认 pageSize" $r.body.data.pageSize 20
Check "返回内容" (($r.body.data.list | ForEach-Object { $_.resourceId } | Sort-Object) -join ",") (($r1, $r2, $r3 | Sort-Object) -join ",")

$r = Api GET "/api/search?tag_ids=$tCourse" $null $sess
Check "单标签(计组) total" $r.body.data.total 3

$r = Api GET "/api/search?tag_ids=$tCourse,$tExam" $null $sess
Check "双标签交集 total" $r.body.data.total 2
Check "双标签交集内容" (($r.body.data.list | ForEach-Object { $_.resourceId } | Sort-Object) -join ",") (($r1, $r2 | Sort-Object) -join ",")

$r = Api GET "/api/search?tag_ids=$tCourse,$tExam,$tYear" $null $sess
Check "三标签交集 total" $r.body.data.total 1
Check "三标签交集命中 r1" $r.body.data.list[0].resourceId $r1
Check "列表项带 4 个标签" $r.body.data.list[0].tags.Count 4
Check "列表项带上传者昵称" $r.body.data.list[0].ownerName "dtest_alice"

$r = Api GET "/api/search?tag_ids=$tCourse,$tCourse" $null $sess
Check "重复标签去重" $r.body.data.total 3

# ---------- 4. 关键词 / 排序 / 分页 ----------
Write-Host "`n== 4. 检索：关键词 / 排序 / 分页 ==" -ForegroundColor Cyan
$r = Api GET ("/api/search?keyword=" + [System.Uri]::EscapeDataString("习题")) $null $sess
Check "关键词(习题) total" $r.body.data.total 1
Check "关键词命中 r3" $r.body.data.list[0].resourceId $r3

$r = Api GET ("/api/search?keyword=" + [System.Uri]::EscapeDataString("计组")) $null $sess
Check "关键词(计组) total" $r.body.data.total 3

$r = Api GET "/api/search?sort_by=DOWNLOAD_COUNT" $null $sess
Check "按下载量排序首条 r2" $r.body.data.list[0].resourceId $r2
Check "按下载量排序次条 r1" $r.body.data.list[1].resourceId $r1

$r = Api GET "/api/search?sort_by=UPLOAD_TIME&page_size=10" $null $sess
Check "page_size=10 生效" $r.body.data.pageSize 10

$r = Api GET "/api/search?page=99" $null $sess
Check "超出最大页 code" $r.body.code "OK"
Check "超出最大页 total 不变" $r.body.data.total 3
Check "超出最大页 list 为空" $r.body.data.list.Count 0

# ---------- 5. 参数校验 ----------
Write-Host "`n== 5. 检索：参数校验 ==" -ForegroundColor Cyan
Check "非法排序字段" (Api GET "/api/search?sort_by=LIKE_COUNT" $null $sess).body.code "PARAM_ERROR"
Check "非法 page_size 静默回落 20" (Api GET "/api/search?page_size=30" $null $sess).body.data.pageSize 20
Check "page=0 按第 1 页处理" (Api GET "/api/search?page=0" $null $sess).body.data.page 1
Check "不存在的标签" (Api GET "/api/search?tag_ids=999999" $null $sess).body.code "TAG_INVALID"
Check "禁用标签" (Api GET "/api/search?tag_ids=$tDisabled" $null $sess).body.code "TAG_INVALID"
Check "超过 20 个标签" (Api GET ("/api/search?tag_ids=" + ((1..21) -join ",")) $null $sess).body.code "PARAM_ERROR"

# ---------- 6. 详情 ----------
Write-Host "`n== 6. 资源详情 ==" -ForegroundColor Cyan
$r = Api GET "/api/resources/$r1" $null $sess
Check "详情 code" $r.body.code "OK"
Check "owner=true" $r.body.data.owner $true
Check "标签数" $r.body.data.tags.Count 4
Check "中文文件名未乱码" $r.body.data.fileName "计组第五章课件.txt"
Check "fileSize" $r.body.data.fileSize 27
Check "myRating 初始" $r.body.data.myRating "NONE"
Check "favorited 初始" $r.body.data.favorited $false
Check "createdAt 为 UTC ISO 8601" ($r.body.data.createdAt -match '^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$') $true

Check "他人私有资源详情 403" (Api GET "/api/resources/$rPrivate" $null $sess).status 403
Check "不存在资源详情 403(防枚举)" (Api GET "/api/resources/99999999" $null $sess).status 403

# ---------- 7. 点赞 / 差评 ----------
Write-Host "`n== 7. 点赞 / 差评 ==" -ForegroundColor Cyan
$r = Api POST "/api/resources/$r1/rating" @{ rating = "LIKE" } $sess
Check "点赞 code" $r.body.code "OK"
Check "点赞后 likeCount" $r.body.data.likeCount 1
Check "点赞后 myRating" $r.body.data.myRating "LIKE"

$r = Api POST "/api/resources/$r1/rating" @{ rating = "LIKE" } $sess
Check "重复点赞=取消 likeCount" $r.body.data.likeCount 0
Check "重复点赞=取消 myRating" $r.body.data.myRating "NONE"

$r = Api POST "/api/resources/$r1/rating" @{ rating = "DISLIKE" } $sess
Check "差评后 dislikeCount" $r.body.data.dislikeCount 1
Check "差评后 likeCount 不变" $r.body.data.likeCount 0

$r = Api POST "/api/resources/$r1/rating" @{ rating = "LIKE" } $sess
Check "差评切点赞 likeCount" $r.body.data.likeCount 1
Check "差评切点赞 dislikeCount" $r.body.data.dislikeCount 0

Check "非法评价类型" (Api POST "/api/resources/$r1/rating" @{ rating = "STAR" } $sess).body.code "PARAM_ERROR"
Check "评论他人私有资源" (Api POST "/api/resources/$rPrivate/rating" @{ rating = "LIKE" } $sess).body.code "RESOURCE_FORBIDDEN"
Check "评价表只有一行" (SqlOne "SELECT COUNT(*) FROM rating WHERE resource_id=$r1") 1

$r = Api GET "/api/resources/$r1" $null $sess
Check "详情回显 myRating" $r.body.data.myRating "LIKE"
Check "详情回显 likeCount" $r.body.data.likeCount 1

# ---------- 8. 收藏 ----------
Write-Host "`n== 8. 收藏 ==" -ForegroundColor Cyan
$r = Api POST "/api/resources/$r1/favorite" @{ favorite = $true } $sess
Check "收藏 code" $r.body.code "OK"
Check "收藏后 favorited" $r.body.data.favorited $true

$r = Api POST "/api/resources/$r1/favorite" @{ favorite = $true } $sess
Check "重复收藏仍 favorited" $r.body.data.favorited $true
Check "favorite 表只有一行" (SqlOne "SELECT COUNT(*) FROM favorite WHERE resource_id=$r1") 1

$r = Api POST "/api/resources/$r1/favorite" @{ favorite = $false } $sess
Check "取消收藏" $r.body.data.favorited $false
Check "重复取消不报错" (Api POST "/api/resources/$r1/favorite" @{ favorite = $false } $sess).body.code "OK"

# ---------- 9. 下载 ----------
Write-Host "`n== 9. 下载 ==" -ForegroundColor Cyan
$before = [int](SqlOne "SELECT download_count FROM resource WHERE resource_id=$r1")
$resp = Invoke-WebRequest -Uri "$BaseUrl/api/resources/$r1/download" -WebSession $sess -UseBasicParsing
Check "下载返回 200" ([int]$resp.StatusCode) 200
Check "下载字节数" $resp.RawContentLength 27
Check "Content-Disposition 含 filename*" ($resp.Headers["Content-Disposition"] -match "filename\*=UTF-8''") $true
$after = [int](SqlOne "SELECT download_count FROM resource WHERE resource_id=$r1")
Check "下载量 +1" ($after - $before) 1
Check "写入 download_record" (SqlOne "SELECT COUNT(*) FROM download_record WHERE resource_id=$r1 AND result='SUCCESS'") 1

# 私有资源下载必须 403（拦截器统一判权）
$status = 0
try {
    Invoke-WebRequest -Uri "$BaseUrl/api/resources/$rPrivate/download" -WebSession $sess -UseBasicParsing | Out-Null
    $status = 200
} catch {
    $status = [int]$_.Exception.Response.StatusCode
}
Check "下载他人私有资源 403" $status 403

# ---------- 汇总 ----------
Write-Host "`n============================" -ForegroundColor Cyan
if ($script:fail -eq 0) {
    Write-Host ("全部通过：{0} 项" -f $script:pass) -ForegroundColor Green
    exit 0
} else {
    Write-Host ("通过 {0} 项，失败 {1} 项" -f $script:pass, $script:fail) -ForegroundColor Red
    exit 1
}
