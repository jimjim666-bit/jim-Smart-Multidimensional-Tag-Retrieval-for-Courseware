package com.taglib.admin.service;

import com.taglib.admin.AuditActions;
import com.taglib.admin.mapper.AdminMapper;
import com.taglib.common.exception.BizException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 管理员后台业务：资源审核（下架）与公共标签管理（SRS 7.1.0 / 3.3.7.1 / 3.3.7.2）。
 *
 * <p>所有枚举过滤参数在服务层校验，非法值返回 PARAM_ERROR，避免把空结果误当成“没有数据”。
 * 写操作统一“先校验、再落库、最后写审计”，审计与业务同事务。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminService {

    private static final Set<String> RESOURCE_STATUSES =
            Set.of("UPLOADING", "PROCESSING", "ACTIVE", "FAILED", "DELETED", "BLOCKED");
    private static final Set<String> VISIBILITIES = Set.of("PUBLIC", "PRIVATE");
    private static final Set<String> MATERIAL_TYPES = Set.of("COURSEWARE", "EXAM", "EXERCISE", "NOTE");
    private static final Set<String> TAG_DIMENSIONS = Set.of("COURSE", "EXAM", "MATERIAL", "YEAR", "OTHER");
    private static final Set<String> TAG_STATUSES = Set.of("ACTIVE", "DISABLED", "MERGED");

    private static final int MAX_KEYWORD_LENGTH = 100;
    private static final int MAX_TAG_NAME_LENGTH = 50;
    private static final int MAX_BLOCK_REASON_LENGTH = 200;
    private static final Pattern CONTROL_CHARS = Pattern.compile("\\p{Cntrl}");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private final AdminMapper adminMapper;
    private final AuditLogService auditLogService;

    // ---------------------------------------------------------------- 资源审核

    public Map<String, Object> listResources(String keyword, String status, String visibility,
                                             String materialType, Long ownerId,
                                             Integer page, Integer pageSize) {
        String kw = normalizeKeyword(keyword, MAX_KEYWORD_LENGTH);
        String st = normalizeEnum(status, RESOURCE_STATUSES, "status");
        String vis = normalizeEnum(visibility, VISIBILITIES, "visibility");
        String type = normalizeEnum(materialType, MATERIAL_TYPES, "material_type");
        int p = page == null || page < 1 ? 1 : page;
        int size = normalizePageSize(pageSize);
        int offset = (p - 1) * size;

        List<Map<String, Object>> list = adminMapper.selectResources(kw, st, vis, type, ownerId, offset, size);
        Long total = adminMapper.countResources(kw, st, vis, type, ownerId);
        return pageResult(total, p, size, list);
    }

    /**
     * 下架违规资源：只把 status 置为 BLOCKED，保留文件与下载记录，便于申诉与审计追溯。
     * 幂等——已处于 BLOCKED 时返回 changed=false，不重复写审计。
     */
    @Transactional
    public Map<String, Object> blockResource(Long resourceId, String reason, Long actorId) {
        requireActor(actorId);
        if (resourceId == null) {
            throw new BizException("PARAM_ERROR", "资源 ID 不能为空");
        }
        String normalizedReason = reason == null ? "" : reason.trim();
        if (normalizedReason.isEmpty()) {
            throw new BizException("PARAM_ERROR", "请填写下架原因");
        }
        if (normalizedReason.codePointCount(0, normalizedReason.length()) > MAX_BLOCK_REASON_LENGTH) {
            throw new BizException("PARAM_ERROR", "下架原因不能超过 " + MAX_BLOCK_REASON_LENGTH + " 个字符");
        }

        Map<String, Object> resource = adminMapper.selectResourceForUpdate(resourceId);
        if (resource == null) {
            throw new BizException("RESOURCE_NOT_FOUND", "资源不存在或已删除");
        }
        String previousStatus = String.valueOf(resource.get("status"));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("resourceId", resourceId);
        result.put("previousStatus", previousStatus);
        result.put("status", "BLOCKED");
        if ("BLOCKED".equals(previousStatus)) {
            result.put("changed", false);
            return result;
        }

        adminMapper.blockResource(resourceId);

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("title", resource.get("title"));
        detail.put("ownerId", resource.get("ownerId"));
        detail.put("previousStatus", previousStatus);
        detail.put("reason", normalizedReason);
        auditLogService.record(actorId, AuditActions.DELETE_RESOURCE, "RESOURCE", resourceId, detail, "SUCCESS");

        result.put("changed", true);
        log.info("管理员 {} 下架资源 {}（原状态 {}）", actorId, resourceId, previousStatus);
        return result;
    }

    // ---------------------------------------------------------------- 公共标签

    public Map<String, Object> listTags(String keyword, String dimension, String status,
                                        Integer page, Integer pageSize) {
        String kw = normalizeKeyword(keyword, MAX_TAG_NAME_LENGTH);
        String dim = normalizeEnum(dimension, TAG_DIMENSIONS, "dimension");
        String st = normalizeEnum(status, TAG_STATUSES, "status");
        int p = page == null || page < 1 ? 1 : page;
        int size = normalizePageSize(pageSize);
        int offset = (p - 1) * size;

        List<Map<String, Object>> list = adminMapper.selectPublicTags(kw, dim, st, offset, size);
        Long total = adminMapper.countPublicTags(kw, dim, st);
        return pageResult(total, p, size, list);
    }

    @Transactional
    public Map<String, Object> createTag(String rawName, String rawDimension, Long actorId) {
        requireActor(actorId);
        String tagName = normalizeTagName(rawName);
        String dimension = normalizeTagDimension(rawDimension);

        Map<String, Object> duplicate = adminMapper.selectPublicTagByUnique(dimension, tagName, null);
        if (duplicate != null && !duplicate.isEmpty()) {
            throw new BizException("TAG_INVALID", "该分类下已存在同名公共标签");
        }

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("tagName", tagName);
        params.put("dimension", dimension);
        try {
            adminMapper.insertPublicTag(params);
        } catch (DuplicateKeyException e) {
            // 并发创建时由 uk_scope_dim_name_creator 兜底
            throw new BizException("TAG_INVALID", "该分类下已存在同名公共标签");
        }
        Long tagId = toLong(params.get("tagId"));

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("tagName", tagName);
        detail.put("dimension", dimension);
        auditLogService.record(actorId, AuditActions.CREATE_TAG, "TAG", tagId, detail, "SUCCESS");

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tagId", tagId);
        result.put("tagName", tagName);
        result.put("dimension", dimension);
        result.put("status", "ACTIVE");
        return result;
    }

    /** 修改公共标签的名称/分类；不做物理删除，避免破坏已有 resource_tag 关联。 */
    @Transactional
    public Map<String, Object> updateTag(Long tagId, String rawName, String rawDimension, Long actorId) {
        requireActor(actorId);
        Map<String, Object> tag = requirePublicTag(tagId);
        String oldStatus = String.valueOf(tag.get("status"));
        if ("MERGED".equals(oldStatus)) {
            throw new BizException("TAG_INVALID", "已合并的标签不可修改");
        }
        if (rawName == null && rawDimension == null) {
            throw new BizException("PARAM_ERROR", "没有需要修改的内容");
        }

        String oldName = String.valueOf(tag.get("tagName"));
        String oldDimension = String.valueOf(tag.get("dimension"));
        String newName = rawName == null ? oldName : normalizeTagName(rawName);
        String newDimension = rawDimension == null ? oldDimension : normalizeTagDimension(rawDimension);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tagId", tagId);
        result.put("tagName", newName);
        result.put("dimension", newDimension);
        result.put("status", oldStatus);
        if (newName.equals(oldName) && newDimension.equals(oldDimension)) {
            result.put("changed", false);
            return result;
        }

        Map<String, Object> duplicate = adminMapper.selectPublicTagByUnique(newDimension, newName, tagId);
        if (duplicate != null && !duplicate.isEmpty()) {
            throw new BizException("TAG_INVALID", "该分类下已存在同名公共标签");
        }
        try {
            adminMapper.updatePublicTag(tagId, newName, newDimension);
        } catch (DuplicateKeyException e) {
            throw new BizException("TAG_INVALID", "该分类下已存在同名公共标签");
        }

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("before", Map.of("tagName", oldName, "dimension", oldDimension));
        detail.put("after", Map.of("tagName", newName, "dimension", newDimension));
        auditLogService.record(actorId, AuditActions.UPDATE_TAG, "TAG", tagId, detail, "SUCCESS");

        result.put("changed", true);
        return result;
    }

    /**
     * 禁用公共标签：标签保留，仅从检索候选中移除；已有 resource_tag 关联不动，
     * 返回绑定的资源数供前端提示影响面。
     */
    @Transactional
    public Map<String, Object> disableTag(Long tagId, Long actorId) {
        requireActor(actorId);
        Map<String, Object> tag = requirePublicTag(tagId);
        String status = String.valueOf(tag.get("status"));
        if ("MERGED".equals(status)) {
            throw new BizException("TAG_INVALID", "已合并的标签不可禁用");
        }
        Long bindCount = adminMapper.countBoundResources(tagId);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tagId", tagId);
        result.put("status", "DISABLED");
        result.put("bindCount", bindCount == null ? 0L : bindCount);
        if ("DISABLED".equals(status)) {
            result.put("changed", false);
            return result;
        }

        adminMapper.disablePublicTag(tagId);
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("tagName", tag.get("tagName"));
        detail.put("dimension", tag.get("dimension"));
        detail.put("bindCount", result.get("bindCount"));
        auditLogService.record(actorId, AuditActions.DISABLE_TAG, "TAG", tagId, detail, "SUCCESS");

        result.put("changed", true);
        return result;
    }

    /** 重新启用公共标签（文档 API 表外补充，用于纠正误禁用）。 */
    @Transactional
    public Map<String, Object> enableTag(Long tagId, Long actorId) {
        requireActor(actorId);
        Map<String, Object> tag = requirePublicTag(tagId);
        String status = String.valueOf(tag.get("status"));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tagId", tagId);
        result.put("status", "ACTIVE");
        if ("ACTIVE".equals(status)) {
            result.put("changed", false);
            return result;
        }
        if (!"DISABLED".equals(status)) {
            throw new BizException("TAG_INVALID", "只有已禁用的标签才能启用");
        }

        adminMapper.enablePublicTag(tagId);
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("tagName", tag.get("tagName"));
        detail.put("dimension", tag.get("dimension"));
        auditLogService.record(actorId, AuditActions.ENABLE_TAG, "TAG", tagId, detail, "SUCCESS");

        result.put("changed", true);
        return result;
    }

    private Map<String, Object> requirePublicTag(Long tagId) {
        if (tagId == null) {
            throw new BizException("PARAM_ERROR", "标签 ID 不能为空");
        }
        Map<String, Object> tag = adminMapper.selectTagById(tagId);
        if (tag == null || !"PUBLIC".equals(tag.get("scope"))) {
            throw new BizException("TAG_INVALID", "公共标签不存在");
        }
        return tag;
    }

    // ---------------------------------------------------------------- 校验与工具

    /**
     * 服务层兜底：管理写操作必须带操作者。拦截器已经校验过 role=ADMIN，
     * 这里再拦一次 null，避免被其他入口（定时任务、内部调用）绕过鉴权直接调用。
     */
    private void requireActor(Long actorId) {
        if (actorId == null) {
            throw new BizException("ADMIN_REQUIRED", "需要管理员权限");
        }
    }

    private String normalizeTagName(String rawName) {
        if (rawName == null) {
            throw new BizException("PARAM_ERROR", "标签名称不能为空");
        }
        String name = Normalizer.normalize(rawName, Normalizer.Form.NFKC);
        // 控制字符必须在 trim 之前检查：String.trim() 会吞掉 \u0000-\u0020，包括 \u0007。
        if (CONTROL_CHARS.matcher(name).find()) {
            throw new BizException("PARAM_ERROR", "标签名称包含不可见控制字符");
        }
        name = name.trim();
        name = WHITESPACE.matcher(name).replaceAll(" ");
        if (name.isEmpty()) {
            throw new BizException("PARAM_ERROR", "标签名称不能为空");
        }
        if (name.codePointCount(0, name.length()) > MAX_TAG_NAME_LENGTH) {
            throw new BizException("PARAM_ERROR", "标签名称不能超过 " + MAX_TAG_NAME_LENGTH + " 个字符");
        }
        return name;
    }

    private String normalizeTagDimension(String rawDimension) {
        String dimension = normalizeEnum(rawDimension, TAG_DIMENSIONS, "dimension");
        if (dimension == null) {
            throw new BizException("PARAM_ERROR", "请选择标签分类");
        }
        return dimension;
    }

    private String normalizeKeyword(String keyword, int maxLength) {
        if (keyword == null) {
            return null;
        }
        String trimmed = keyword.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.codePointCount(0, trimmed.length()) > maxLength) {
            throw new BizException("PARAM_ERROR", "搜索关键字不能超过 " + maxLength + " 个字符");
        }
        return trimmed;
    }

    private String normalizeEnum(String value, Set<String> allowed, String field) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (!allowed.contains(trimmed)) {
            throw new BizException("PARAM_ERROR", field + " 取值不合法");
        }
        return trimmed;
    }

    private int normalizePageSize(Integer pageSize) {
        if (pageSize == null) {
            return 20;
        }
        return pageSize == 10 || pageSize == 20 || pageSize == 50 ? pageSize : 20;
    }

    private Map<String, Object> pageResult(Long total, int page, int pageSize, List<Map<String, Object>> list) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", total == null ? 0L : total);
        result.put("page", page);
        result.put("pageSize", pageSize);
        result.put("list", list);
        return result;
    }

    private Long toLong(Object value) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        return value == null ? null : Long.valueOf(String.valueOf(value));
    }
}