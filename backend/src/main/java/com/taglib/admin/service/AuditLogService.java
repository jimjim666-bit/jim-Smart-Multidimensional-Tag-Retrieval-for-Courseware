package com.taglib.admin.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.taglib.admin.AuditActions;
import com.taglib.admin.entity.AuditLog;
import com.taglib.admin.mapper.AuditLogMapper;
import com.taglib.common.exception.BizException;
import com.taglib.common.filter.RequestIdFilter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import javax.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 审计日志写入与检索（SRS EXT-02 / 4.1.9）。
 *
 * <p>写入是“只追加”的：没有 update/delete 方法。业务操作与审计写入共用同一个事务
 * （默认 REQUIRED 传播），因此审计落库失败时业务变更会一起回滚，避免出现“改了但没留痕”。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private static final DateTimeFormatter UTC_SECONDS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ZoneOffset BEIJING = ZoneOffset.ofHours(8);
    private static final ZoneOffset UTC = ZoneOffset.UTC;

    /** audit_log.detail 列长度 */
    private static final int MAX_DETAIL_LENGTH = 500;
    private static final int MAX_PAGE_SIZE = 50;
    private static final int MAX_KEYWORD_LENGTH = 50;

    private final AuditLogMapper auditLogMapper;
    private final ObjectMapper objectMapper;

    /**
     * 写一条审计日志。
     *
     * @param actorId    操作者；系统任务传 {@link AuditActions#SYSTEM_ACTOR} 或 null
     * @param action     稳定操作码，见 {@link AuditActions}
     * @param targetType 对象类型，如 RESOURCE / TAG
     * @param targetId   对象主键，可为 null
     * @param detail     结构化摘要（Map 会被序列化成 JSON）或纯文本；自动追加 requestId
     * @param result     SUCCESS / FAILURE
     */
    @Transactional
    public void record(Long actorId, String action, String targetType, Long targetId, Object detail, String result) {
        AuditLog entry = new AuditLog();
        entry.setAuditId(UUID.randomUUID().toString().replace("-", ""));
        entry.setActorId(actorId == null ? AuditActions.SYSTEM_ACTOR : actorId);
        entry.setAction(action);
        entry.setTargetType(targetType);
        entry.setTargetId(targetId);
        entry.setDetail(buildDetail(detail));
        entry.setResult(result == null ? "SUCCESS" : result);
        auditLogMapper.insert(entry);
        log.debug("audit action={} target={}/{} result={}", action, targetType, targetId, entry.getResult());
    }

    /**
     * 分页检索审计日志。
     *
     * @param from 起始时间，支持 yyyy-MM-dd（按北京时间当天 00:00:00）或 ISO 8601
     * @param to   结束时间，支持 yyyy-MM-dd（按北京时间当天 23:59:59）或 ISO 8601
     */
    public Map<String, Object> query(Long actorId, String action, String targetType, Long targetId,
                                     String from, String to, Integer page, Integer pageSize) {
        String fromUtc = toUtcBoundary(from, false);
        String toUtc = toUtcBoundary(to, true);
        if (fromUtc != null && toUtc != null && fromUtc.compareTo(toUtc) > 0) {
            throw new BizException("PARAM_ERROR", "开始时间不能晚于结束时间");
        }
        String normalizedAction = trimToNull(action);
        if (normalizedAction != null && normalizedAction.length() > MAX_KEYWORD_LENGTH) {
            throw new BizException("PARAM_ERROR", "操作类型不合法");
        }
        String normalizedTargetType = trimToNull(targetType);
        if (normalizedTargetType != null && normalizedTargetType.length() > 30) {
            throw new BizException("PARAM_ERROR", "对象类型不合法");
        }

        int p = page == null || page < 1 ? 1 : page;
        int size = normalizePageSize(pageSize);
        int offset = (p - 1) * size;

        List<Map<String, Object>> list = auditLogMapper.selectPage(actorId, normalizedAction,
                normalizedTargetType, targetId, fromUtc, toUtc, offset, size);
        Long total = auditLogMapper.countPage(actorId, normalizedAction, normalizedTargetType,
                targetId, fromUtc, toUtc);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", total == null ? 0L : total);
        result.put("page", p);
        result.put("pageSize", size);
        result.put("list", list);
        return result;
    }

    private int normalizePageSize(Integer pageSize) {
        if (pageSize == null) {
            return 20;
        }
        return pageSize == 10 || pageSize == 20 || pageSize == 50 ? pageSize : 20;
    }

    private String buildDetail(Object detail) {
        String text;
        if (detail == null) {
            text = "";
        } else if (detail instanceof String) {
            text = ((String) detail).trim();
        } else {
            try {
                text = objectMapper.writeValueAsString(detail);
            } catch (JsonProcessingException e) {
                log.warn("审计 detail 序列化失败，降级为 toString", e);
                text = String.valueOf(detail);
            }
        }
        String requestId = currentRequestId();
        if (requestId != null && !requestId.isEmpty()) {
            text = text.isEmpty() ? "requestId=" + requestId : text + " requestId=" + requestId;
        }
        return truncate(text, MAX_DETAIL_LENGTH);
    }

    private String currentRequestId() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return null;
        }
        Object value = attributes.getAttribute(RequestIdFilter.ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        if (value == null && attributes instanceof org.springframework.web.context.request.ServletRequestAttributes) {
            HttpServletRequest request = ((org.springframework.web.context.request.ServletRequestAttributes) attributes).getRequest();
            value = request.getAttribute(RequestIdFilter.ATTRIBUTE);
        }
        return value == null ? null : String.valueOf(value);
    }

    private String truncate(String text, int max) {
        if (text == null) {
            return null;
        }
        if (text.codePointCount(0, text.length()) <= max) {
            return text;
        }
        int end = text.offsetByCodePoints(0, max - 1);
        return text.substring(0, end) + "…";
    }

    private String toUtcBoundary(String raw, boolean endOfDay) {
        String value = trimToNull(raw);
        if (value == null) {
            return null;
        }
        try {
            if (value.length() == 10) {
                LocalDate date = LocalDate.parse(value);
                LocalTime time = endOfDay ? LocalTime.of(23, 59, 59) : LocalTime.MIN;
                Instant instant = date.atTime(time).toInstant(BEIJING);
                return instant.atZone(UTC).format(UTC_SECONDS);
            }
            Instant instant = parseInstant(value);
            return instant.atZone(UTC).format(UTC_SECONDS);
        } catch (DateTimeParseException e) {
            throw new BizException("PARAM_ERROR", "时间格式应为 yyyy-MM-dd 或 ISO 8601");
        }
    }

    private Instant parseInstant(String value) {
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException ignored) {
            // fall through
        }
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException ignored) {
            // fall through
        }
        // 不带时区的本地时间在不同部署时区下含义不同，直接拒绝，避免审计检索时间窗漂移。
        throw new BizException("PARAM_ERROR",
                "时间必须带时区，例如 2026-11-13T10:00:00+08:00 或 2026-11-13T02:00:00Z");
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}