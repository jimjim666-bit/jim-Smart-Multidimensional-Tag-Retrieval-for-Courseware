# TAGLIB B 部分（资源文件域）开发进度与交接记录

> **合并状态**：2026-12-01 已并入 A+E 主工程（`com.taglib.resource` 8 个类、2 个测试类、
> `smoke-test-b.ps1`、`api/resource.js`、`Upload.vue`、`MyResources.vue`）；合并后 13/13 单测、
> 18/18 B 冒烟、49/49 管理端冒烟全部通过。下文“下一步待办”中的 Git 提交/PR 条目已不适用。
>
> **最后更新**：2026-11-30
> **当前 Git 分支**：`user/b`（已合并 `origin/main` 的前端骨架提交）
> **开发基准**：`TAGLIB技术实现与五人分工.md` 与仓库现有 `common/`、`user/`、`frontend/`、`db/schema.sql`

---

## 一、已完成工作（阶段 0 ～ 阶段 4 前后端主体闭环）

| 阶段 | 状态 | 完成内容 |
|---|---|---|
| **阶段 0：准备与对齐** | ✅ 已完成 | 通读 `common/`、`user/` 与 `ProfileMapper.xml`，确认统一使用字符串 `"OK"` 错误码、`Instant`（UTC）时间、`HttpSession` 中的 `userId` |
| **阶段 1：数据层与文件存储** | ✅ 已完成 | 完成 `Resource`、`FileObject`、`ResourceMapper`、`FileObjectMapper`、`FileStorageService` |
| **阶段 2：业务服务与接口** | ✅ 已完成 | 完成 `ResourceService` 与 `ResourceController` 的 4 个 REST 接口及全部 `ownerId` 越权校验 |
| **阶段 3：测试与验证** | ✅ 全部通过 | 单元测试 13/13 通过；真机连库冒烟 18/18 通过；已提交至 `user/b`（`389e7ba`） |
| **阶段 4：B 部分前端开发** | ✅ 已完成构建与联调验证<br>⏳ 待浏览器人工验收后提交 | 合并 `origin/main` 前端骨架；编写 `api/resource.js`、`views/Upload.vue`、`views/MyResources.vue`；`npm run build` 通过 |

### 已新增 / 修改文件清单

* **后端源码**（均位于 `backend/src/main/java/com/taglib/resource/`）：
  * `entity/Resource.java`（严格对应 `resource` 表，不冗余存 `file_id`）
  * `entity/FileObject.java`（对应 `file_object` 表）
  * `mapper/ResourceMapper.java`
  * `mapper/FileObjectMapper.java`（含 `selectLatestAvailableByResourceId`）
  * `service/FileStorageService.java`（≤100MB 校验、12 种扩展名白名单、文件头魔数 + MIME 联合校验、SHA-256、UTC 年月+UUID 落盘、异常清理，以及供 D 调用的 `loadForDownload`）
  * `service/ResourceService.java`（上传 `UPLOADING→ACTIVE/FAILED` 状态流转、元数据编辑、逻辑删除、切换 `PUBLIC/PRIVATE`）
  * `controller/ResourceController.java`（`POST /api/resources`、`PUT /api/resources/{id}`、`DELETE /api/resources/{id}`、`PATCH /api/resources/{id}/visibility`，入参兼容 `materialType` 与 `material_type`）
* **前端源码**（均位于 `frontend/src/`）：
  * `api/resource.js`（封装 `uploadResource`、`updateResource`、`deleteResource`、`updateResourceVisibility`）
  * `views/Upload.vue`（路由 `/upload`：拖拽选文件、12 种扩展名与 ≤100MB 前端校验、上传进度条、结果回显、预留 `TagPicker` 接入注释）
  * `views/MyResources.vue`（路由 `/my`：复用 `fetchMyResources`、10/20/50 分页、非 `ACTIVE` 状态禁用编辑与可见性切换、编辑弹窗、公开/私有切换、删除确认、预留 `TagPicker` 接入注释）
* **测试与配置**：
  * `backend/pom.xml`（仅追加 `<scope>test</scope>` 的 `spring-boot-starter-test`）
  * `backend/src/test/java/com/taglib/resource/FileStorageServiceTest.java`（8 个测试用例）
  * `backend/src/test/java/com/taglib/resource/ResourceServiceTest.java`（5 个测试用例）
  * `backend/scripts/smoke-test-b.ps1`（端到端冒烟脚本）

### 验证结果

**单元测试**（`backend/` 执行 `mvn test`）：

* `FileStorageServiceTest`：8 passed, 0 failed
* `ResourceServiceTest`：5 passed, 0 failed
* 合计：**13/13 PASS（BUILD SUCCESS）**

**真机冒烟**（MySQL 8.0 + 后端 8080，执行 `backend/scripts/smoke-test-b.ps1`）：

* **18 项全部通过，0 失败**
* 覆盖链路：注册登录两个账号 → 上传正常 PDF → 伪造 PDF 魔数拦截 → `/api/profile/my-resources` 查询 → 编辑元数据 → 切换可见性 → 非 owner 越权拦截（编辑/切可见性/删除）→ 逻辑删除 → 删除后列表消失

**前端构建**（`frontend/` 执行 `npm run build`）：

* **构建通过，0 报错**（1768 modules transformed）
* 未修改 `package.json` / `package-lock.json` / `backend/`，未引入新依赖

**前后端联调**（前端开发服务器 5173 的 `/api` 代理 → 后端 8080）：

* 注册登录 → 上传 PDF → 我的资源列表 → 编辑元数据 → 切换公开/私有 → 删除 → 列表消失，全链路返回 `code: "OK"`

### 与后端接口的 8 项约定核对

1. `resourceId` 全程 `String(...)` 归一化（上传接口返回字符串、列表接口返回数字，均已覆盖）；
2. 分页读取 `list / total / page / pageSize`，请求参数 `page_size`，可选 10/20/50，默认 20；
3. `status !== 'ACTIVE'`（含 `FAILED`）时禁用编辑按钮和公开/私有开关，但允许删除；
4. 时间统一调用 `formatDateTime()` 按浏览器本地时区展示，未手工 ±8 小时；
5. 扩展名 12 种白名单与 100MB 上限与后端 `FileStorageService` 一致；
6. 未引入 `@element-plus/icons-vue`（图标使用内联 SVG 与纯文字）；
7. `PUT` 编辑与 `PATCH` 可见性仅使用 `PUBLIC` / `PRIVATE` 枚举；
8. `DELETE` 接口返回 `data: null`，前端不读取返回对象属性。

> 说明：上传失败会保留一条 `FAILED` 状态的资源记录（按 `UPLOADING→ACTIVE/FAILED` 设计），后续可考虑增加定时清理任务。

---

## 二、给 D 同学（下载接口）的交接说明

按分工文档要求，D 的下载接口（`GET /api/resources/{id}/download`）不直接拼接本地磁盘路径，而是直接注入 B 的 `FileStorageService`：

```java
import com.taglib.resource.service.FileStorageService;
import com.taglib.resource.service.FileStorageService.DownloadableFile;

// 在权限校验（PUBLIC+ACTIVE 或 owner 或 ADMIN）通过后调用：
DownloadableFile file = fileStorageService.loadForDownload(resourceId);

response.setContentType(
    file.getMimeType() != null && !file.getMimeType().isBlank()
        ? file.getMimeType()
        : MediaType.APPLICATION_OCTET_STREAM_VALUE
);
response.setContentLengthLong(file.getSizeBytes());
response.setHeader(
    "Content-Disposition",
    "attachment; filename*=UTF-8''" + file.getEncodedFilename()
);

try (InputStream in = file.openStream();
     OutputStream out = response.getOutputStream()) {
    in.transferTo(out);
    out.flush();
}
```

* `loadForDownload(resourceId)` 会自动查询 `storage_status='AVAILABLE'` 的最新文件记录，校验路径安全与磁盘文件存在性；若不存在会抛出 `BizException("RESOURCE_NOT_FOUND", ...)`。

---

## 三、下一步待办

1. **浏览器人工验收**：同时启动后端（8080）与前端（`npm run dev`，5173），走通「登录 → 上传 → 我的资源 → 编辑 → 切可见性 → 删除」，确认交互与提示正常后提交推送 `user/b` 并发起 PR 合入 `main`。
2. **等待 C 同学**：`TagPicker.vue` 提交后，取消 `Upload.vue` 上传成功区与 `MyResources.vue` 编辑弹窗中 `TODO(C)` 处的注释，接入标签选择。
3. **配合 D 同学**：在资源详情页 `/resource/:id` 验证跳转与下载流联调。

### 联调中发现的前端衔接问题（供 A / D 参考，非 B 范围）

浏览器实测时按「注册 → 登录 → 上传」流程走，发现两处体验上的断点，记录如下：

1. **注册成功后不会自动登录**：现有 `Register.vue`（A 的账号模块）在注册成功后提示“注册成功，请登录”并跳转回 `/login`，需要再登录一次才能进入系统。若产品希望“注册即登录”，需由 A 调整注册页逻辑。
2. **登录后的落点暂无内容**：`Login.vue` 默认跳转 `/`（首页），而该页目前是 D 的占位页，因此登录后看起来像“没有反应”。待 D 完成检索首页后，这个衔接会自然补齐。
3. **入口位置**：顶部导航（`AppNavbar.vue`）仅在登录后显示「首页 / 上传资料 / 我的资源」入口，B 的 `/upload`、`/my` 从导航点击即可进入，无需手动输入地址。

> 以上均属骨架（A）与首页（D）的既有设计，B 未擅自修改他人文件，仅在此提醒相关同学顺手优化。
