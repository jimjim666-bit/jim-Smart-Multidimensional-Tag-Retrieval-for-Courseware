package com.taglib.admin.controller;

import com.taglib.admin.service.AdminService;
import com.taglib.admin.service.AuditLogService;
import com.taglib.admin.service.CleanupService;
import com.taglib.admin.service.StatisticsService;
import com.taglib.common.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpSession;
import java.util.Map;

/**
 * 管理员后台接口（文档 4.5 节）。
 *
 * <p>鉴权由 LoginInterceptor 统一完成：/api/admin/** 要求 role=ADMIN，否则 403 ADMIN_REQUIRED。
 * 因此这里不再重复判断角色，只负责参数绑定与调用服务层。</p>
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;
    private final StatisticsService statisticsService;
    private final AuditLogService auditLogService;
    private final CleanupService cleanupService;

    // ---------------------------------------------------------------- 资源审核

    /** 全部资源（含私有、含 BLOCKED），支持关键字/状态/可见性/类型/上传者过滤 */
    @GetMapping("/resources")
    public Result<Map<String, Object>> listResources(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String visibility,
            @RequestParam(name = "material_type", required = false) String materialType,
            @RequestParam(name = "owner_id", required = false) Long ownerId,
            @RequestParam(required = false) Integer page,
            @RequestParam(name = "page_size", required = false) Integer pageSize) {
        return Result.ok(adminService.listResources(keyword, status, visibility, materialType,
                ownerId, page, pageSize));
    }

    /** 下架违规资源：status → BLOCKED，写审计；body 必须带 reason */
    @DeleteMapping("/resources/{id}")
    public Result<Map<String, Object>> blockResource(@PathVariable("id") Long resourceId,
                                                     @RequestBody(required = false) Map<String, String> body,
                                                     HttpSession session) {
        String reason = body == null ? null : body.get("reason");
        return Result.ok(adminService.blockResource(resourceId, reason, actorId(session)));
    }

    // ---------------------------------------------------------------- 公共标签

    @GetMapping("/tags")
    public Result<Map<String, Object>> listTags(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String dimension,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer page,
            @RequestParam(name = "page_size", required = false) Integer pageSize) {
        return Result.ok(adminService.listTags(keyword, dimension, status, page, pageSize));
    }

    @PostMapping("/tags")
    public Result<Map<String, Object>> createTag(@RequestBody Map<String, String> body, HttpSession session) {
        return Result.ok(adminService.createTag(pick(body, "tagName", "tag_name"),
                pick(body, "dimension", "dimension"), actorId(session)));
    }

    @PutMapping("/tags/{id}")
    public Result<Map<String, Object>> updateTag(@PathVariable("id") Long tagId,
                                                 @RequestBody Map<String, String> body,
                                                 HttpSession session) {
        return Result.ok(adminService.updateTag(tagId, pick(body, "tagName", "tag_name"),
                pick(body, "dimension", "dimension"), actorId(session)));
    }

    @PatchMapping("/tags/{id}/disable")
    public Result<Map<String, Object>> disableTag(@PathVariable("id") Long tagId, HttpSession session) {
        return Result.ok(adminService.disableTag(tagId, actorId(session)));
    }

    /** 文档外补充：误禁用后恢复 */
    @PatchMapping("/tags/{id}/enable")
    public Result<Map<String, Object>> enableTag(@PathVariable("id") Long tagId, HttpSession session) {
        return Result.ok(adminService.enableTag(tagId, actorId(session)));
    }

    // ---------------------------------------------------------------- 统计

    /** 总览卡片：上传数、下载数、资源总数、活跃/下架数、用户数等 */
    @GetMapping("/stats/overview")
    public Result<Map<String, Object>> overview() {
        return Result.ok(statisticsService.overview());
    }

    /** 近 N 天折线图数据（默认 30 天，连续无空洞） */
    @GetMapping("/stats/daily")
    public Result<Map<String, Object>> daily(@RequestParam(required = false) Integer days) {
        return Result.ok(statisticsService.daily(days));
    }

    /** 从明细重算最近 N 天（EXT-06） */
    @PostMapping("/stats/rebuild")
    public Result<Map<String, Object>> rebuild(@RequestParam(required = false) Integer days,
                                               HttpSession session) {
        return Result.ok(statisticsService.rebuild(days, actorId(session)));
    }

    // ---------------------------------------------------------------- 审计与维护

    /** 审计日志检索（EXT-02）：按操作者/操作类型/对象/时间范围 */
    @GetMapping("/audit-logs")
    public Result<Map<String, Object>> auditLogs(
            @RequestParam(name = "actor_id", required = false) Long actorId,
            @RequestParam(required = false) String action,
            @RequestParam(name = "target_type", required = false) String targetType,
            @RequestParam(name = "target_id", required = false) Long targetId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) Integer page,
            @RequestParam(name = "page_size", required = false) Integer pageSize) {
        return Result.ok(auditLogService.query(actorId, action, targetType, targetId,
                from, to, page, pageSize));
    }

    /** 手动清理（EXT-03）：dryRun=true 时只统计影响面，不删除任何文件 */
    @PostMapping("/maintenance/cleanup")
    public Result<Map<String, Object>> cleanup(@RequestParam(name = "dry_run", required = false) Boolean dryRun) {
        return Result.ok(cleanupService.cleanup(Boolean.TRUE.equals(dryRun)));
    }

    private Long actorId(HttpSession session) {
        if (session == null) {
            return null;
        }
        Object value = session.getAttribute("userId");
        return value instanceof Long ? (Long) value : null;
    }

    /** 同时兼容前端 camelCase 与文档中的 snake_case 字段名 */
    private String pick(Map<String, String> body, String camel, String snake) {
        if (body == null) {
            return null;
        }
        String value = body.get(camel);
        return value != null ? value : body.get(snake);
    }
}