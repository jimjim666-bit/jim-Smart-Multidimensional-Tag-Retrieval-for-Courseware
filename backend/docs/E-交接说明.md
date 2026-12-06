# E 组交接说明（管理员后台 / 审计 / 运维）

> 面向 A、B、C、D 四位同学，以及后续接手的人。目标：**别人拿到这份文档，不需要我在场也能继续开发、联调和交付。**
> 配套文档：[E-管理员后台实现说明.md](./E-管理员后台实现说明.md)（实现细节、接口表、FAQ）、[../http/admin.http](../http/admin.http)（手测）、[../scripts/admin-smoke-test.ps1](../scripts/admin-smoke-test.ps1)（自动化验收）。

## 0. 一句话交接

E 的代码已全部合入主目录并通过真实 MySQL 全链路验证（冒烟 49/49）。**其他人不需要等 E**：管理后台只调用 `/api/admin/**` 自己的接口；别人要做的只有三件事——① 在关键操作处调用 `AuditLogService.record`；② 保证 `resource` / `file_object` / `download_record` 按第 3 节的字段契约写数据；③ 用 E 的前端骨架替换/扩展自己的页面。

## 1. 交接物清单

| 类别 | 文件 | 用途 / 状态 |
| --- | --- | --- |
| 后端 | `backend/src/main/java/com/taglib/admin/**`（12 个类） | 资源审核、公共标签、统计、审计、清理、定时任务；已编译进 jar |
| 前端 | `frontend/**`（17 个源文件） | 完整脚手架 + 登录 + 管理后台 4 页 + 公共组件；`npm run build` 通过 |
| 数据 | `db/seed-admin.sql`、`db/seed-demo.sql` | 测试账号、15 个公共标签、10 个演示资源 + 100 条下载记录 |
| 脚本 | `backend/scripts/{deploy,run-local,backup-db,admin-smoke-test}.ps1` | 一键构建、本地启动、数据库备份、49 项验收 |
| 配置 | `backend/src/main/resources/{application.yml,logback-spring.xml}` | 维护/统计/调度参数、日志按天轮转 30 天 |
| 文档 | `backend/docs/E-管理员后台实现说明.md` | 接口、口径、验证记录、FAQ |

## 2. 我对外提供的契约

### 2.1 管理员接口（全部在 `/api/admin/**`，登录拦截器已强制 `role=ADMIN`）

| 方法 | 路径 | 关键参数 | 返回要点 |
| --- | --- | --- | --- |
| GET | `/resources` | `keyword,status,visibility,material_type,owner_id,page,page_size` | `{total,page,pageSize,list[]}`，list 含 `resourceId,title,materialType,visibility,status,ownerId,ownerUsername,fileName,fileSize,createdAt...` |
| DELETE | `/resources/{id}` | body `{reason}`（1~200 字，必填） | `{resourceId,status:"BLOCKED",changed,reason}`；重复下架 `changed=false` |
| GET | `/tags` | `keyword,dimension,status,page,page_size` | 含 `DISABLED`，`bindCount` 为绑定资源数 |
| POST | `/tags` | `{tagName,dimension}` | `{tagId,tagName,dimension,status:"ACTIVE"}`；重名 `TAG_INVALID` |
| PUT | `/tags/{id}` | `{tagName?,dimension?}` | 只改名称/分类；无变更 `changed=false`；`MERGED` 拒绝 |
| PATCH | `/tags/{id}/disable` | - | `{tagId,status:"DISABLED",bindCount,changed}` |
| PATCH | `/tags/{id}/enable` | - | 仅 `DISABLED → ACTIVE`，幂等 |
| GET | `/stats/overview` | - | `uploadTotal,downloadTotal,resourceTotal,activeResourceTotal,blockedResourceTotal,todayUploadTotal,todayDownloadTotal,userTotal,publicTagTotal` |
| GET | `/stats/daily` | `days`（1~90，默认 30） | `{days,startDate,endDate,list[{statDate,uploadCount,downloadCount,activeResources}]}`，日期升序无空洞 |
| POST | `/stats/rebuild` | `days` | 逐日从明细重算并 upsert |
| GET | `/audit-logs` | `actor_id,action,target_type,target_id,from,to,page,page_size` | `from/to` 支持 `yyyy-MM-dd`（北京时间整天）或 ISO 8601 |
| POST | `/maintenance/cleanup` | `dry_run=true/false` | 影响面 + 实际删除数；同时写 `CLEANUP_TEMP_FILES` 审计 |

> 文档 4.5 只列了 7 个接口，`GET /tags`、`GET /audit-logs`、`POST /stats/rebuild`、`PATCH /tags/{id}/enable`、`POST /maintenance/cleanup` 是 E 为满足 EXT-02/03/06 补充的，已写进文档 4.5 的扩展说明。

**分页与错误约定（全员一致）**：`page` 默认 1；`page_size` 只允许 10/20/50，默认 20；业务失败 HTTP 仍 200，看 `code`；错误码 `PARAM_ERROR / RESOURCE_NOT_FOUND / TAG_INVALID / ADMIN_REQUIRED / SYSTEM_ERROR`。

### 2.2 别人可以直接复用的代码

1. **审计写入**（A 禁用账号、C 合并标签、B 物理删除文件时都应调用）：

   ```java
   // 与业务同事务：审计失败 → 业务回滚（保证“关键操作必有审计”）
   auditLogService.record(
       actorId,                 // 当前登录用户；系统任务传 AuditActions.SYSTEM_ACTOR (0)
       AuditActions.UPDATE_TAG, // 稳定操作码，新增时在 AuditActions 里加常量
       "TAG",                   // targetType: RESOURCE/TAG/USER/FILE/TASK/SYSTEM
       tagId,
       Map.of("oldName", oldName, "newName", newName), // 任意 Map，自动 JSON 化并附 requestId
       "SUCCESS");              // 或 "FAILURE"
   ```

   约束：detail 里**不得出现密码、密文、Session/CSRF 令牌**；detail 超 500 字符会被截断；actor 为空按系统处理。

2. **前端公共组件**：`components/EmptyState.vue`（`description`、`imageSize`、默认插槽）与 `components/PaginationBar.vue`（`total/page/pageSize`，`@change` 抛出 `{page,pageSize}`）。E 的 4 个页面都只用了这两个组件，替换 Element Plus 原生分页时全组保持同一交互。

3. **HTTP 层**：`src/api/request.js`（A 的基线）已统一 `withCredentials`、业务 code 判断、401 清登录态跳转。**不要另起 axios 实例**；新模块在 `src/api/` 下加文件，import 这个实例即可，响应已解包为 `data`。

4. **格式化与枚举**：通用格式化在 `utils/format.js`（`formatDateTime` 等），后台专用枚举在 `utils/admin.js`（`RESOURCE_STATUS / TAG_DIMENSIONS / TAG_STATUS / AUDIT_ACTIONS / AUDIT_RESULTS / formatBytes / formatNumber / formatDate`），前后端枚举以这两处为准。

### 2.3 可复现的验收手段（交接时当面跑一遍）

```powershell
cd backend
$env:TAGLIB_DB_USERNAME='jim666'; $env:TAGLIB_DB_PASSWORD='Yan6666'
.\scripts\run-local.ps1          # 需 JDK21 + MySQL 已导入 db/*.sql
.\scripts\admin-smoke-test.ps1    # 期望：全部通过：49/49
```

清理任务不破坏数据，可反复试运行：`POST /api/admin/maintenance/cleanup?dry_run=true`。

## 3. 我依赖别人的契约（重点：这些字段一变，统计/清理就错）

### A（公共骨架 / 用户域）

- 依赖：`LoginInterceptor` 对 `/api/admin/**` 的 `role=ADMIN` 校验；Session 键 `userId`(Long)、`role`；`Result` / `BizException` / `MyMetaObjectHandler`；`WebConfig` 的 `/api/**` 拦截与 SPA fallback。
- 我需要 A 保证：上述类不改包名/方法签名；新增的 `/api/admin/**` 路径自动落入管理员校验（当前按前缀匹配，无需登记）。
- 交接动作：登录页、注册页、导航栏均沿用 A 的基线实现（`views/Login.vue`、`views/Register.vue`、`components/AppNavbar.vue`），E 只在 `AppNavbar` 里加了“仅 ADMIN 可见的管理后台入口”。请保留 `api/request.js` 的 401 处理与 `utils/auth.js` 的 `currentUser / getLocalUser / setLocalUser / clearLocalUser`；`AdminLayout` 的退出登录逻辑可直接复用。

### B（资源文件）

- 依赖字段：`resource.status` 的 `UPLOADING/PROCESSING/ACTIVE/FAILED/DELETED/BLOCKED` 流转；`resource.deleted_at`（逻辑删除时间，E 的“到期文件清理”按它算 30 天）；`file_object.storage_key`（E 用它与磁盘文件名比对，识别孤儿文件）、`storage_status`（E 置 `DELETED`）。
- 我需要 B 保证：`storage_key` 存**相对 upload-dir 的路径**（如 `202611/<uuid>`），不要存绝对路径；逻辑删除只写 `deleted_at` 与 `status='DELETED'`，不删 `file_object` 行（否则清理任务无法追溯）。
- 边界：E 的清理只删“文件 + file_object 行”，**不删 resource/download_record/audit_log**，B 的回收站语义不受影响。

### C（标签）

- 依赖：`tag.scope='PUBLIC'` 且 `creator_id=0`；`tag.status` 三态；唯一键 `(scope,dimension,tag_name,creator_id)`。
- 我需要 C 保证：`/api/tags/mine` 不返回 `DISABLED` 标签（或前端标注不可选）；公共标签被 E 禁用后，`resource_tag` 绑定关系保留（E 不禁用即解绑），检索侧按 `t.status='ACTIVE'` 过滤即可。
- 冲突点：C 若实现“合并标签”（MERGED），请调用 `AuditLogService.record(... "MERGE_TAG", "TAG", ...)`，并在 `AuditActions` 补常量，不要自建审计表。

### D（检索与互动）

- 依赖字段：`download_record.result ∈ SUCCESS/DENIED/NOT_FOUND/ERROR`、`created_at` 由数据库默认值/UTC 写入；`resource.download_count` 原子自增。
- 统计口径：E 的 `daily.download_count` **只统计 `result='SUCCESS'`**，按 `CONVERT_TZ(created_at,'+00:00','+08:00')` 划北京自然日；`downloadTotal` 同理。D 若漏写成功记录，统计页会直接少数据。
- 我需要 D 保证：下载成功必须“自增计数 + 写 SUCCESS 记录”同事务；被拒绝/不存在也要落 `DENIED/NOT_FOUND`（用于排查，不计入统计）。
- 详情/下载接口请处理 `BLOCKED`：owner 与 ADMIN 可见并标注“已下架”，普通用户按不存在处理；否则会出现“列表已被 E 下架、详情仍能下载”的漏洞。

### 全员 / 构建

- `backend/scripts/deploy.ps1` 是**唯一**打包入口（先 `npm run build`，再把 `frontend/dist` 拷进 `backend/src/main/resources/static`，最后 `mvn package`）。不要手工往 `static/` 提交产物，`.gitignore` 已排除。
- 本地端口：后端 8080、前端 dev 5173（Vite 代理 `/api`）；生产同域，无 CORS。
- 时区：UTC 存储与输出，前端 `formatDateTime` 转本地；cron 按 UTC 写（北京 00:10 = UTC 16:10）。

## 4. 合并顺序与冲突处理

1. **第一天**：A 的骨架 + 本目录已有的 E 管理端先合 main；B/C/D 从 main 拉分支，在自己页面里直接 import E 的 `EmptyState/PaginationBar`。
2. **E 的文件被别人改动的概率**：`router/index.js`、`api/admin.js`、`AdminLayout.vue` 最高。约定：新增页面只**追加**路由与菜单项，不改已有四个路由的 path/name；`api/admin.js` 只追加函数。
3. **高冲突文件清单**（改前先在群里说一声）：`db/schema.sql`、`backend/pom.xml`、`backend/src/main/resources/application.yml`、`src/main/resources/static/**`（生成物）、`frontend/package.json`。
4. **分支**：`user/a`…`user/e`，每日合 main；合前必须 `mvn -DskipTests package` + `npm run build` 双绿。
5. **接口字段**：驼峰 + UTC ISO 8601；新增字段只在响应里**追加**，不改名不删字段（E 的页面与冒烟脚本按字段名断言）。
6. **C 标签域已合入** `feat/e-admin-and-b`（2026-12-06）：C 的 `com.taglib.tag`、`api/tag.js`、`TagPicker/CreateTagForm` 与标签版 `Upload/MyResources` 已就位；合并时 `application.yml`、`router/index.js`、`AppNavbar.vue`、`Login.vue` 保留 E 版本，后续谁再动这几个文件请先跑 `admin-smoke-test.ps1` 与标签页冒烟，确认管理员入口与角色守卫没被覆盖。

## 5. 数据库与统计口径变更流程

- E 负责的两张表已定稿：`daily_statistics(stat_date 唯一)`、`audit_log(audit_id 主键)`。**不要**给 `audit_log` 加可空外键或改 `audit_id` 类型（历史数据要保留 6 个月）。
- 需要加列/加索引时：在 `db/` 下新建 `migrations/YYYYMMDD_说明.sql`（幂等 `ADD COLUMN IF NOT EXISTS` 风格），同时改对应 Mapper XML，并在 PR 描述里写“对统计/清理/备份的影响”。
- 口径变更（例如上传数是否含已删除资源）必须同步三处：`DailyStatisticsMapper.xml` 的 `aggregateDay`、文档 5.3 节、`admin-smoke-test.ps1` 的断言。E 当前口径：上传数含之后删除的资源，活跃资源为截至当日的存量，下载只计 SUCCESS。
- 备份：改表结构后当天跑一次 `backup-db.ps1`，确认新表/新列在 dump 里（脚本会校验文件非空）。

## 6. 联调步骤（新人 30 分钟可跑通）

1. 装 JDK 21、MySQL 8、Node 20+；建库 `taglib`（utf8mb4），依次导入 `db/schema.sql` → `seed-admin.sql` → `seed-demo.sql`。
2. `cd backend && $env:TAGLIB_DB_USERNAME=...; $env:TAGLIB_DB_PASSWORD=...; .\scripts\run-local.ps1`。
3. 浏览器 `http://localhost:8080/login`，`admin / Admin@123456` 进 `/admin/stats`；`demo / Demo@123456` 验证 403 提示。
4. `.\scripts\admin-smoke-test.ps1` 必须 49/49；改动过统计/标签/清理后**必须重跑**。
5. 前端改页面：`cd frontend && npm run dev`，5173 端口热更新；交付前跑 `deploy.ps1` 出 jar，用 jar 再点一遍四个页面（Vite 下正常、jar 下 404 通常是 router 用了 hash 或静态资源没拷）。

## 7. 已知限制 / 后续建议

| 项 | 说明 | 建议 |
| --- | --- | --- |
| Element Plus 全量引入 | 首页 chunk ~1.1 MB | 后续按需引入 `ElTable/ElForm` 等 |
| 统计定时任务未跨天实测 | 仅用 `stats/rebuild` 与 cron 表达式验证 | 上线首日核对 `daily_statistics` 与明细 |
| 日志 30 天轮转 | 配置已验证，未等真实跨天 | 观察 `data/logs/` 一周 |
| 便携 MySQL | `tools/mysql-8.4.3-winx64`，root 空密码、仅本机 | 仅开发用，交付环境换正式实例并改密 |
| 审计保留期 | 代码不自动删（SRS 要求 ≥6 个月） | 由备份/归档策略保证，勿加清理任务 |
| 清理任务并发 | 假设单实例调度 | 多实例部署时给 `ScheduledTasks` 加分布式锁或改用独立任务进程 |

## 8. 交接确认

| 角色 | 已确认内容 | 日期 | 签字 |
| --- | --- | --- | --- |
| A | 拦截器/Result/Session 契约；登录页替换方式 |  |  |
| B | `storage_key`/`deleted_at` 契约；清理边界 |  |  |
| C | 公共标签约束；合并标签写审计 |  |  |
| D | `download_record` 口径；BLOCKED 处理 |  |  |
| E | 上述交付物与验证结果 |  |  |