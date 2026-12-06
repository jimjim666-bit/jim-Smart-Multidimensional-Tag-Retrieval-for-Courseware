# TAGLIB 管理员后台实现说明（E · 管理与运维）

> 对应 SRS：7.1.0 管理员功能、7.2.0 非功能（备份/配置）、7.3.0 交付物，以及 EXT-02 审计日志、
> EXT-03 临时文件清理、EXT-06 按日统计聚合。
> 前端页面：`frontend/src/views/admin/`；后端代码：`backend/src/main/java/com/taglib/admin/`。

## 1. 交付物索引

| 交付物 | 位置 |
| --- | --- |
| 管理员接口（资源审核 / 公共标签 / 统计 / 审计 / 维护） | `backend/src/main/java/com/taglib/admin/controller/AdminController.java` |
| 业务与统计实现 | `backend/src/main/java/com/taglib/admin/service/{AdminService,StatisticsService,CleanupService,AuditLogService}.java` |
| 定时任务（每日聚合、清理、磁盘告警） | `backend/src/main/java/com/taglib/admin/task/ScheduledTasks.java` |
| MyBatis 映射 | `backend/src/main/resources/mapper/{AdminMapper,AuditLogMapper,DailyStatisticsMapper}.xml` |
| 日志落盘与 30 天轮转 | `backend/src/main/resources/logback-spring.xml` |
| 测试账号与演示数据 | `db/seed-admin.sql`、`db/seed-demo.sql` |
| 数据库备份脚本 | `backend/scripts/backup-db.ps1` |
| 一键构建 / 部署脚本 | `backend/scripts/deploy.ps1` |
| 本地启动脚本 | `backend/scripts/run-local.ps1` |
| 联调用例（HTTP 手测） | `backend/http/admin.http` |
| 联调用例（自动化冒烟） | `backend/scripts/admin-smoke-test.ps1` |
| 管理后台页面 | `frontend/src/views/admin/{AdminLayout,Stats,ResourceAudit,TagAdmin,Audit}.vue` |
| 后台接口封装 | `frontend/src/api/admin.js`（复用 A 的 `api/request.js`，不另建 axios 实例） |
| 后台枚举与格式化 | `frontend/src/utils/admin.js` |
| 后台布局样式 | `frontend/src/styles/admin.css`（沿用 `styles/theme.css` 的手绘硬边框风格） |
| 公共组件（空状态 / 分页） | `frontend/src/components/{EmptyState,PaginationBar}.vue` |

### 1.1 与 A 前端基线的整合

本仓库以 A 交付的 `frontend/` 为基线，E 只做增量，不另起一套工程：

| 能力 | 复用 A 的基线 | E 新增 |
| --- | --- | --- |
| 请求层 | `api/request.js`：`withCredentials`、解包 `data`、401 清态跳登录 | `api/admin.js` 只 import 该实例 |
| 登录态 | `utils/auth.js`：`currentUser` / `getLocalUser` / `clearLocalUser` | 路由守卫读 `role` 判断管理员 |
| 样式 | `styles/theme.css` 的硬边框 + 硬阴影主题 | `styles/admin.css` 只补卡片/统计卡/图表/侧栏骨架 |
| 登录注册、导航栏 | `views/Login.vue`、`views/Register.vue`、`components/AppNavbar.vue` | 导航栏增加“仅 ADMIN 可见”的管理后台入口 |
| 路由 | `router/index.js` 既有 7 条路由 | `/admin` 父路由 + 4 个子路由，父路由统一 `meta.admin` 守卫 |
| 组件库 | Element Plus 由 unplugin 按需自动引入 | 新增依赖只有 `echarts ^5.5.1`（按需引入 LineChart） |

管理员登录后从导航栏“管理后台”进入，默认落在 `/admin/stats`；普通用户直接访问 `/admin/**` 会被守卫弹回首页，接口层仍由 `LoginInterceptor` 兜底 403 `ADMIN_REQUIRED`。

## 2. 测试账号

| 账号 | 密码 | 角色 | 说明 |
| --- | --- | --- | --- |
| `admin` | `Admin@123456` | ADMIN | 管理后台全部功能 |
| `demo` | `Demo@123456` | USER | 验证 403 `ADMIN_REQUIRED`、资源/统计的普通视角 |

```bash
mysql -u root -p taglib < db/schema.sql
mysql -u root -p taglib < db/seed-admin.sql   # 账号 + 15 个公共标签
mysql -u root -p taglib < db/seed-demo.sql    # 可选：10 个资源与下载记录，便于看统计曲线
```

账号由脚本幂等写入（`ON DUPLICATE KEY UPDATE`），重复执行会把密码、角色、状态重置为初始值，
因此**生产环境不要执行**，或执行后立即改密。

## 3. 本地启动

前置：JDK 21（Spring Boot 2.7 不支持 JDK 26）、Node 20+、MySQL 8。

```powershell
# 1) 后端
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21.0.12.1'
$env:TAGLIB_DB_USERNAME = 'jim666'
$env:TAGLIB_DB_PASSWORD = 'Yan6666'
cd backend
.\scripts\deploy.ps1          # 构建前端 + 打包 jar（首次会 npm install）
.\scripts\run-local.ps1       # java -jar，默认 profile=dev

# 2) 前端开发模式（热更新，代理 /api 到 8080）
cd frontend
npm install
npm run dev                   # http://localhost:5173/login
```

生产部署只需 `deploy.ps1` 产出的 jar：前端 `dist` 已被复制进 `backend/src/main/resources/static`，
由 Spring Boot 同域托管，不存在跨域问题。

## 4. 接口清单

统一响应：`{ code, message, data, requestId }`，成功 `code="OK"`；业务失败仍是 HTTP 200，看 `code`。
鉴权：Session + `LoginInterceptor`；`/api/admin/**` 非 ADMIN 返回 HTTP 403 + `code=ADMIN_REQUIRED`。

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/admin/resources` | 全部资源（含私有、含 BLOCKED，不含逻辑删除）。参数 `keyword,status,visibility,material_type,owner_id,page,page_size` |
| DELETE | `/api/admin/resources/{id}` | 下架资源，body `{ "reason": "..." }`，写审计 `DELETE_RESOURCE`；已下架返回 `changed=false` |
| GET | `/api/admin/tags` | 公共标签列表（含 DISABLED）。参数 `keyword,dimension,status,page,page_size` |
| POST | `/api/admin/tags` | 新增公共标签，body `{ tagName, dimension }` |
| PUT | `/api/admin/tags/{id}` | 修改名称 / 分类，body `{ tagName, dimension }` |
| PATCH | `/api/admin/tags/{id}/disable` | 禁用，返回 `bindCount` 便于评估影响面 |
| PATCH | `/api/admin/tags/{id}/enable` | 重新启用（文档外补充，便于误操作恢复） |
| GET | `/api/admin/stats/overview` | 累计上传/下载、今日、资源总数、活跃/下架、用户数、公共标签数 |
| GET | `/api/admin/stats/daily?days=30` | 近 N 天 `daily_statistics`（1~90），供 ECharts 折线图 |
| POST | `/api/admin/stats/rebuild?days=30` | 从明细重算统计（EXT-06），写审计 `REBUILD_STATISTICS` |
| GET | `/api/admin/audit-logs` | 审计检索（EXT-02）。参数 `actor_id,action,target_type,target_id,from,to,page,page_size` |
| POST | `/api/admin/maintenance/cleanup?dry_run=true` | 清理任务试运行 / 正式执行（EXT-03），返回影响面 |

`from`/`to` 支持 `yyyy-MM-dd`（按北京时间自然日解析）或 ISO 8601；`page_size` 仅允许 10/20/50，默认 20。

## 5. 业务规则与数据口径

### 5.1 资源审核
- 下架只把 `resource.status` 置为 `BLOCKED` 并写 `updated_at`，不物理删除，相关下载记录、评分、收藏保留。
- 原因必填（1~200 字），与资源、审计同事务：审计写失败会回滚下架，避免“无记录的操作”。
- 幂等：对已 BLOCKED 资源再次下架返回 `changed=false`，不重复写审计。

### 5.2 公共标签
- 名称做 NFKC、去首尾空白、连续空白归一；长度 1~50；分类只允许 `COURSE / EXAM / MATERIAL / YEAR / OTHER`。
- 唯一键 `(scope, dimension, tag_name, creator_id)`：公共标签 `creator_id=0`，同分类同名返回 `TAG_INVALID`。
- `MERGED` 标签只读（合并由后续数据治理脚本处理）；禁用不解除资源绑定，仅影响新选择与检索展示。
- 修改 / 禁用 / 启用均写审计（`UPDATE_TAG / DISABLE_TAG / ENABLE_TAG`）。

### 5.3 统计（EXT-06）
- `daily_statistics` 每天一行，`stat_date` 唯一；日期按**北京时间自然日**：
  `DATE(CONVERT_TZ(created_at,'+00:00','+08:00'))`。
- `upload_count` = 当日创建的 resource 行数（含之后被下架/删除的，反映真实上传行为）。
  > 与 B 模块合并后注意：上传失败会保留一条 `FAILED` 记录，因此“上传总数/当日上传数”也包含失败尝试；
  > 若产品口径要求只统计成功发布（`ACTIVE` 及之后被下架/删除的），需同时改 `AdminMapper.xml`、
  > `DailyStatisticsMapper.xml` 与本节的描述，并同步冒烟断言。
- `download_count` = 当日 `download_record.result='SUCCESS'` 条数。
- `active_resources` = 截至当日仍 `status='ACTIVE'` 且未删除的存量。
- 写入用 `INSERT ... ON DUPLICATE KEY UPDATE`，可重复执行；管理端“重算统计”与定时任务走同一 SQL。
- 漏跑补偿：查询近 N 天时对缺失日期与今天实时补算并落库，因此页面不会出现空洞。
- 定时任务聚合“昨天”后会对比聚合值与明细，偏差超过 `taglib.stats.deviation-threshold` 写
  `STATS_DEVIATION/FAILURE` 审计并打 ERROR 日志。

### 5.4 审计（EXT-02）
- 只追加：无更新/删除接口；`audit_id` 为 UUID，`created_at` 由数据库默认值填充。
- 记录操作者（定时任务为 `0`）、操作码、对象类型/ID、结果（`SUCCESS/FAILURE`）、详情。
- 详情为 JSON，**追加 `requestId`**，与响应头 `X-Request-Id` 对应；超过 500 字符截断。
- 明确不记录密码、会话令牌；联调脚本会断言审计响应中不含 `password`。
- 保留期：SRS 5.5 要求至少 6 个月，代码不做自动删除，由备份/归档策略保证。

### 5.5 清理任务（EXT-03）
三阶段，均支持 `dry_run` 只统计：
1. **孤儿文件**：上传目录中不被 `file_object.storage_key` 引用、且修改时间早于
   `temp-retention-days`（默认 3 天）的文件；
2. **失败/中断上传**：`UPLOADING/FAILED` 且 `updated_at` 超期的资源，删除其 `AVAILABLE` 文件并把
   `file_object.storage_status` 置 `DELETED`；
3. **到期逻辑删除资源**：`deleted_at` 超过 `deleted-retention-days`（默认 30 天）的资源，同上处理。
按 `resource_id` 游标分批（默认 200/批，最多 20 批），批间无长事务；失败后下一次调度从断点继续。
只删文件与 `file_object` 行，**保留** `resource / download_record / rating / favorite / audit_log`，
避免破坏 6 个月明细与外键关系；管理端“重算统计”不受影响（上传数按 resource 行统计）。

## 6. 定时任务

| 任务 | 默认 cron（UTC） | 北京时间 | 说明 |
| --- | --- | --- | --- |
| 日统计聚合 | `0 10 16 * * ?` | 00:10 | 聚合昨天，偏差告警 |
| 清理临时文件 | `0 30 19 * * ?` | 03:30 | 低峰期，正式执行 |
| 磁盘占用检查 | `0 0 18 * * ?` | 02:00 | 上传/日志目录所在盘 ≥70% 写 `DISK_USAGE_ALERT` |

JVM 时区在 `TaglibApplication` 静态块固定为 UTC，因此 cron 必须按 UTC 书写。
本地调试可设 `TAGLIB_SCHEDULE_ENABLED=false` 关闭全部定时任务。

## 7. 日志与磁盘（SRS 5.4）

- 输出到控制台 + `./data/logs/taglib.log`，ERROR 另写 `taglib-error.log`。
- 按天 + 50MB 双重轮转，`maxHistory=30`（只保留 30 天），`totalSizeCap` 主日志 2GB、错误日志 1GB。
- 每行含 `requestId`，与接口响应头一致。
- 目录优先级：`-Dtaglib.log-dir`（或 yml `taglib.log-dir`）> 环境变量 `LOG_DIR` > `./data/logs`。
- 磁盘占用 ≥ `taglib.monitor.disk-usage-threshold`（默认 0.7）时，`ScheduledTasks.checkDiskUsage()`
  写审计并打 ERROR 日志，供 Prometheus/日志告警规则抓取。
- MyBatis `StdOutImpl` 会绕开 logback 打印 SQL，生产建议在 `application-prod.yml` 关闭
  （`mybatis-plus.configuration.log-impl=org.apache.ibatis.logging.slf4j.Slf4jImpl`）。

## 8. 备份与恢复（SRS 7.2）

```powershell
# 备份（默认输出到 backend/backups/，保留 14 天）
cd backend
$env:TAGLIB_DB_USERNAME='jim666'; $env:TAGLIB_DB_PASSWORD='Yan6666'
.\scripts\backup-db.ps1                       # 可选 -Compress、-KeepDays 30、-OutputDir D:\backup

# 建议每日 02:00 通过任务计划程序执行：
#   powershell -NoProfile -File D:\taglib\backend\scripts\backup-db.ps1 -Compress -KeepDays 30
```

恢复：

```bash
# 未压缩
mysql -u root -p taglib < backups/taglib_20261113_020000.sql

# -Compress 产物：先解压
Expand-Archive backups/taglib_20261113_020000.sql.zip -DestinationPath .
mysql -u root -p taglib < taglib_20261113_020000.sql
```

备份用 `--single-transaction` 保证一致性，`--no-tablespaces` 避免普通账号缺 `PROCESS` 权限报错；
密码只通过 `MYSQL_PWD` 临时传入并随后清除，不落在命令行历史。
所有可调参数集中在 `application.yml`（或同名环境变量），脚本不硬编码业务配置。

`--result-file` 让 mysqldump 自己建文件，在 Windows“受控文件夹访问”下会被拦（`OS errno 13`）；
脚本因此改为 PowerShell 接收 stdout 后以 UTF-8 无 BOM 落盘。找不到 mysqldump 时可用
`$env:TAGLIB_MYSQL_BIN='C:\...\bin'` 指定目录，或 `-MySqlDump` 传完整路径。

## 9. 联调

```powershell
# 自动化冒烟（需后端已启动、已导入种子数据）
cd backend
.\scripts\admin-smoke-test.ps1
# 通过：全部通过：N/N；失败：逐条 [FAIL] 并 exit 1
```

`admin.http` 覆盖同一批接口，适合在 IDE 里逐条手测；两个脚本都不下架真实资源，
只创建/禁用/启用形如 `冒烟测试-MMddHHmmss` 的临时标签。

关键用例：

1. 未登录 → 401；普通用户 → 403 `ADMIN_REQUIRED`；
2. 资源列表分页、类型过滤、非法枚举 → `PARAM_ERROR`；
3. 下架缺原因 → `PARAM_ERROR`；资源不存在 → `RESOURCE_NOT_FOUND`；
4. 标签新增、同分类重名（含空格归一）→ `TAG_INVALID`、改名、禁用、重复禁用幂等、启用；
5. 审计按操作码/时间范围检索，且不含密码；
6. 统计总览字段、`daily?days=7` 连续 7 个点、重算 3 天；
7. 清理试运行输出影响面并写 `CLEANUP_TEMP_FILES` 审计；
8. 退出登录后后台接口回到 401。

## 10. 常见问题

| 现象 | 原因 / 处理 |
| --- | --- |
| 启动报 `Unsupported class file major version 70` | 用了 JDK 26，设 `JAVA_HOME` 到 JDK 21 |
| 后台接口 403 `ADMIN_REQUIRED` | 当前账号不是 ADMIN，或 Session 过期后重登 |
| 统计页全 0 | 未导入 `seed-demo.sql`，点“重算统计”；或时区不是 UTC（检查 `TagLibApplication` 静态块） |
| 清理试运行影响 0 | 上传目录为空或文件未超过保留期，属正常 |
| 日志未落盘 | 启动目录没有写权限；用 `taglib.log-dir` 指到可写目录 |
| 定时任务没触发 | `taglib.schedule.enabled=false`；或 cron 按北京时间误写（应为 UTC） |
| 备份报 `errno 13 Permission denied` | 杀软/受控文件夹访问拦截了第三方 exe 建文件；本脚本已改为 PowerShell 落盘，若仍失败把 `-OutputDir` 指到非受保护目录 |

## 11. 验证记录（本机实测）

| 验证项 | 结果 |
| --- | --- |
| `mvn -DskipTests package`（JDK 21） | BUILD SUCCESS，产物 `backend/target/taglib-backend-1.0.jar` |
| `npm run build` | 成功；ECharts 按需引入后统计页 chunk 约 490 kB（gzip 165 kB） |
| SPA 静态资源 | `/login`、`/admin/stats` 均 200（history fallback） |
| 未登录访问 `/api/admin/**` | 401 `UNAUTHORIZED` |
| `admin-smoke-test.ps1`（真实 MySQL 8.4） | **全部通过：49/49** |
| 管理端页面（Playwright） | 统计 4 卡 + 折线图 canvas + 30 行明细；资源/标签/审计列表均正常；下架弹窗、标签增改禁用、审计展开可用 |
| 资源下架 | `changed=true`，重复下架 `changed=false`；审计 `DELETE_RESOURCE` 含原因/原状态/requestId |
| 统计一致性 | 种子数据每日 up=1、down=10，活跃资源数逐日递增，与明细重算一致 |
| 清理三阶段 | 孤儿文件、超期 FAILED 资源文件、超期逻辑删除资源文件均按 dry-run 预估后真实删除，审计 `CLEANUP_TEMP_FILES` 落库 |
| 磁盘告警 | 阈值调至 1% 时写 `DISK_USAGE_ALERT` 审计（actor=0、targetType=SYSTEM、result=FAILURE），并在 `taglib.log` 打 ERROR |
| 备份脚本 | 生成 24,111 字节 SQL、10 张表齐全、中文与 BCrypt 哈希完好、含 `Dump completed` |
| 日志轮转配置 | `logback-spring.xml` 按天 + 50MB 轮转、`maxHistory=30`、`totalSizeCap=2GB`，行内含 requestId |

### 11.1 迁移到 A 基线后的复验（2026-11-30）

| 验证项 | 结果 |
| --- | --- |
| `npm install` + `npm run build`（Vite 5 + unplugin 按需引入） | 成功，8.68s；`Stats` chunk 488.94 kB（gzip 165.42 kB），其余后台页面 6~10 kB |
| `backend/scripts/deploy.ps1`（JAVA_HOME 自动发现 JDK21） | BUILD SUCCESS，产出 `backend/target/taglib-backend-1.0.jar` |
| `admin-smoke-test.ps1` 复跑 | **全部通过：49/49**（鉴权、统计、资源、标签、审计、清理、退出） |
| Playwright（jar 内静态资源，8080 端口） | 登录后 4 个后台页均渲染：统计 4 卡 + 1 个 canvas + 30 行明细；资源 10 行；标签 16 行；审计 20 行且 JSON 详情可展开 |
| 角色守卫 | `demo` 登录后直接访问 `/admin/stats` 被弹回 `/`，导航栏不显示“管理后台” |
| 日志 | `taglib.log-dir` 默认 `./data/logs`，缓存的 `logback-spring.xml` 读取同一配置后正常落盘 |

### 11.2 与 B（资源文件域）合并后的复验（2026-12-01）

合入内容：`com.taglib.resource`（controller/entity/mapper/service 共 8 个类）、`src/test` 下 2 个测试类、
`scripts/smoke-test-b.ps1`、前端 `api/resource.js` 与 `views/{Upload,MyResources}.vue`；
`pom.xml` 追加 `spring-boot-starter-test`（test scope）；路由与导航栏沿用基线已有入口，无需改动。

| 验证项 | 结果 |
| --- | --- |
| `mvn test`（JDK 21，合并后 34 个源文件） | BUILD SUCCESS，**13/13**（B 的 8 例文件校验 + 5 例资源服务） |
| `npm run build` | 成功 14.46s；`Upload` 26.64 kB、`MyResources` 12.58 kB、`Stats` 489.02 kB |
| `deploy.ps1` | BUILD SUCCESS，jar 重新打包成功 |
| `smoke-test-b.ps1`（真实 MySQL 8.4） | **18/18 通过**（注册/上传/魔数拦截/我的资源/编辑/可见性/越权/逻辑删除） |
| `admin-smoke-test.ps1`（同一实例复跑） | **49/49 通过**，B 的数据未干扰统计、审核与审计 |
| 页面（Playwright，jar 内静态资源） | `/upload` 拖拽区、表单、确认上传按钮正常；`/my` 渲染 10 条资源、编辑/删除可用，控制台 0 error |
| 数据隔离 | B 上传文件写入 `backend/data/upload/yyyyMM/<uuid>`，与 E 清理任务的 `storage_key` 白名单规则一致（`CleanupService.java:126` 同时匹配完整相对路径与 basename） |

### 11.3 单元测试与统计口径补强（2026-12-03）

| 变更 | 说明 |
| --- | --- |
| 新增单测 5 个类 | `AdminServiceTest`(24)、`StatisticsServiceTest`(9)、`AuditLogServiceTest`(10)、`CleanupServiceTest`(8)、`ScheduledTasksTest`(6)，另有 `DailyStatisticsMapperSqlTest`(1) 做 SQL 回归断言；合并 B 的 13 例后共 **71 例全绿** |
| 覆盖的关键路径 | 服务层 `requireActor` 越权兜底；下架幂等（重复下架 `changed=false` 且不重复写审计）；标签 NFKC/控制字符/超长/重名/并发唯一键冲突、MERGED 状态机、禁用/启用幂等；统计补洞与今日重算、deviation 一致/偏差/无基线；审计 detail 截断（按 code point）、无时区时间串拒绝、北京时间日界换算；清理 dry-run、审计先行、审计失败中止删除、到期资源分批与 file_object 置 DELETED；定时任务异常吞掉并写 FAILURE、磁盘阈值告警 |
| `activeResources` 口径 | `DailyStatisticsMapper.xml#aggregateDay` 由“按当前状态回填所有历史日”改为按事件时间回填：`ACTIVE` 计至当前；`BLOCKED` 计到 `updated_at` 当日之前；`DELETED` 计到 `deleted_at` 当日之前，且始终要求 `deleted_at IS NULL` 才计入存量 |
| 时间参数 | `/api/admin/audit-logs` 的 `from`/`to` 不再接受 `2026-11-13T10:00:00` 这类无时区串，必须带偏移（`+08:00`/`Z`）；只写日期时按北京时间自然日解释 |
| 清理安全 | 孤儿文件由“边删边记”改为“先写 `CLEANUP_TEMP_FILES` 计划审计（含抽样路径与数量）再删除”，审计写入失败则整批不删 |
| 真机复验 | 下架 11-08 创建的资源后，11-29~12-02 存量仍为 10、当日为 9；把 `updated_at` 回拨到 12-01 再重算，12-01 起为 9、此前为 10；恢复后重算回到 10/10 |
| 页面联调 | 非管理员访问 `/admin/**` 被弹回首页且导航无入口；下架原因为空时弹窗提示“请填写下架原因”且不提交；绑定 1 个资源的标签禁用确认框提示“当前绑定 1 个资源”；统计页 30 个日期连续无空洞，审计页可展开 detail |

### 11.4 合入 C（标签域）后的复验（2026-12-06）

合入内容：`backend/src/main/java/com/taglib/tag/**`（controller/entity/mapper/service 共 8 个类）、
`backend/src/test/java/com/taglib/tag/**`（`TagServiceTest`、`TagMysqlTest`）、前端 `api/tag.js`、
`components/{TagPicker,CreateTagForm}.vue`、C 版 `views/{Upload,MyResources}.vue`。
冲突取舍：`application.yml`、`package.json`、`vite.config.js`、`router/index.js`、`AppNavbar.vue`、`Login.vue`
一律保留 E 基线版本（E 的后台配置/路由/管理员入口不能被覆盖），只采用 C 的标签相关新增文件与两个页面；
`pom.xml`、`db/schema.sql` 哈希一致，无需合并。

| 验证项 | 结果 |
| --- | --- |
| `npm run build` | 成功 7.70s，2358 modules；`Upload`、`MyResources` 已带标签选择区 |
| `mvn test` | **84 例**：83 通过 + 1 跳过（`TagMysqlTest` 默认跳过，需 `TAGLIB_TEST_MYSQL_PORT`） |
| `TagMysqlTest`（真实 MySQL 8.4，临时库自建自删） | **11/11 通过**；覆盖 PUBLIC/PRIVATE 可见性、唯一键、绑定上限、REPLACE 历史保留、越权与会话校验、回滚 |
| `smoke-test-b.ps1` | **18/18 通过**（资源上传/编辑/可见性/越权/逻辑删除未被标签代码破坏） |
| `admin-smoke-test.ps1` | **49/49 通过**（E 的后台接口不受标签合并影响） |
| 标签 API 端到端（打包后的 jar，8080） | demo 建私有标签→`/tags/mine` 可见→APPEND/REPLACE/解绑 resource 1 均 OK；admin 建公共标签后 demo 可绑定；验后清理测试标签与绑定 |
| 页面（Playwright） | `/my` 编辑弹窗出现“管理资源标签”区（课程 6/考试 3/资料类型 3/年份 3，共 15 个公共标签），勾选 2 个保存提示“标签已保存。”，清空后恢复 0；`/admin/stats` 4 卡 + canvas + 30 行、`/admin/tags` 15 行、导航含“管理后台”，控制台 0 error（仅 el-link 弃用告警） |