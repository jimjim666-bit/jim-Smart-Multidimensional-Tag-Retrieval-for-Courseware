package com.taglib.admin.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.taglib.admin.AuditActions;
import com.taglib.admin.entity.AuditLog;
import com.taglib.admin.mapper.AuditLogMapper;
import com.taglib.common.exception.BizException;
import com.taglib.common.filter.RequestIdFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuditLogServiceTest {

    @Mock
    private AuditLogMapper auditLogMapper;

    private AuditLogService auditLogService;

    @BeforeEach
    void setUp() {
        auditLogService = new AuditLogService(auditLogMapper, new ObjectMapper());
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    // ---------------------------------------------------------------- 写入

    @Test
    void recordBuildsStableAuditIdAndDefaults() {
        auditLogService.record(null, AuditActions.CREATE_TAG, "TAG", 12L, "tagName=Java", null);

        AuditLog entry = captureInserted();
        assertEquals(32, entry.getAuditId().length());
        assertTrue(entry.getAuditId().matches("[0-9a-f]{32}"));
        assertEquals(AuditActions.SYSTEM_ACTOR, entry.getActorId());
        assertEquals("SUCCESS", entry.getResult());
        assertEquals("TAG", entry.getTargetType());
        assertEquals(12L, entry.getTargetId());
        assertEquals("tagName=Java", entry.getDetail());
    }

    @Test
    @SuppressWarnings("unchecked")
    void recordSerializesMapAndAppendsRequestId() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(RequestIdFilter.ATTRIBUTE, "req-abc");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("resourceId", 5L);
        detail.put("reason", "违规");
        auditLogService.record(1L, AuditActions.DELETE_RESOURCE, "RESOURCE", 5L, detail, "SUCCESS");

        String text = captureInserted().getDetail();
        assertTrue(text.contains("\"resourceId\":5"));
        assertTrue(text.contains("\"reason\":\"违规\""));
        assertTrue(text.endsWith("requestId=req-abc"));
    }

    @Test
    void recordTruncatesDetailTo500CodePoints() {
        auditLogService.record(1L, AuditActions.UPDATE_TAG, "TAG", 7L, "x".repeat(600), "SUCCESS");

        String text = captureInserted().getDetail();
        assertEquals(500, text.codePointCount(0, text.length()));
        assertTrue(text.endsWith("…"));
    }

    @Test
    void recordKeepsChineseWhenTruncating() {
        auditLogService.record(1L, AuditActions.UPDATE_TAG, "TAG", 7L, "违规原因".repeat(200), "SUCCESS");

        String text = captureInserted().getDetail();
        assertEquals(500, text.codePointCount(0, text.length()));
        assertTrue(text.startsWith("违规原因"));
    }

    // ---------------------------------------------------------------- 检索时间窗

    @Test
    void queryTreatsDateOnlyAsBeijingDayBoundaries() {
        stubEmptyPage();

        auditLogService.query(null, null, null, null, "2026-11-13", "2026-11-13", 1, 20);

        verify(auditLogMapper).selectPage(isNull(), isNull(), isNull(), isNull(),
                eq("2026-11-12 16:00:00"), eq("2026-11-13 15:59:59"), eq(0), eq(20));
    }

    @Test
    void queryAcceptsIsoWithOffsetAndConvertsToUtc() {
        stubEmptyPage();

        auditLogService.query(3L, "DELETE_RESOURCE", "RESOURCE", 5L,
                "2026-11-13T10:00:00+08:00", "2026-11-13T11:00:00Z", 2, 10);

        verify(auditLogMapper).selectPage(eq(3L), eq("DELETE_RESOURCE"), eq("RESOURCE"), eq(5L),
                eq("2026-11-13 02:00:00"), eq("2026-11-13 11:00:00"), eq(10), eq(10));
    }

    @Test
    void queryRejectsLocalDateTimeWithoutZone() {
        BizException ex = assertThrows(BizException.class,
                () -> auditLogService.query(null, null, null, null, "2026-11-13T10:00:00", null, 1, 20));

        assertEquals("PARAM_ERROR", ex.getCode());
        assertTrue(ex.getMessage().contains("时区"));
    }

    @Test
    void queryRejectsReversedRange() {
        BizException ex = assertThrows(BizException.class,
                () -> auditLogService.query(null, null, null, null,
                        "2026-11-14T00:00:00Z", "2026-11-13T00:00:00Z", 1, 20));

        assertEquals("PARAM_ERROR", ex.getCode());
    }

    @Test
    void queryRejectsMalformedDateAndOverlongAction() {
        assertEquals("PARAM_ERROR", assertThrows(BizException.class,
                () -> auditLogService.query(null, null, null, null, "2026/11/13", null, 1, 20)).getCode());
        assertEquals("PARAM_ERROR", assertThrows(BizException.class,
                () -> auditLogService.query(null, "A".repeat(51), null, null, null, null, 1, 20)).getCode());
        assertEquals("PARAM_ERROR", assertThrows(BizException.class,
                () -> auditLogService.query(null, null, "T".repeat(31), null, null, null, 1, 20)).getCode());
    }

    @Test
    void queryNormalizesPageAndPageSize() {
        stubEmptyPage();

        Map<String, Object> result = auditLogService.query(null, null, null, null, null, null, 0, 15);

        assertEquals(1, result.get("page"));
        assertEquals(20, result.get("pageSize"));
        verify(auditLogMapper).selectPage(isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), eq(0), eq(20));
    }

    private void stubEmptyPage() {
        when(auditLogMapper.selectPage(any(), any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(List.of());
        when(auditLogMapper.countPage(any(), any(), any(), any(), any(), any())).thenReturn(0L);
    }

    private AuditLog captureInserted() {
        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogMapper).insert(captor.capture());
        return captor.getValue();
    }
}