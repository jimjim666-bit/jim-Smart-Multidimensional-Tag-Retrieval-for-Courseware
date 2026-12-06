package com.taglib.admin.service;

import com.taglib.admin.AuditActions;
import com.taglib.admin.mapper.AdminMapper;
import com.taglib.common.exception.BizException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminServiceTest {

    private static final Long ACTOR = 1L;

    @Mock
    private AdminMapper adminMapper;
    @Mock
    private AuditLogService auditLogService;

    private AdminService adminService;

    @BeforeEach
    void setUp() {
        adminService = new AdminService(adminMapper, auditLogService);
    }

    // ---------------------------------------------------------------- 资源下架

    @Test
    void blockResourceRejectsMissingActor() {
        BizException ex = assertThrows(BizException.class,
                () -> adminService.blockResource(5L, "违规", null));
        assertEquals("ADMIN_REQUIRED", ex.getCode());
        verify(adminMapper, never()).selectResourceForUpdate(anyLong());
    }

    @Test
    void blockResourceRejectsBlankReasonBeforeLookup() {
        BizException ex = assertThrows(BizException.class,
                () -> adminService.blockResource(5L, "   ", ACTOR));
        assertEquals("PARAM_ERROR", ex.getCode());
        verify(adminMapper, never()).selectResourceForUpdate(anyLong());
    }

    @Test
    void blockResourceRejectsOverlongReason() {
        BizException ex = assertThrows(BizException.class,
                () -> adminService.blockResource(5L, "x".repeat(201), ACTOR));
        assertEquals("PARAM_ERROR", ex.getCode());
    }

    @Test
    void blockResourceRejectsMissingResource() {
        when(adminMapper.selectResourceForUpdate(5L)).thenReturn(null);
        BizException ex = assertThrows(BizException.class,
                () -> adminService.blockResource(5L, "违规", ACTOR));
        assertEquals("RESOURCE_NOT_FOUND", ex.getCode());
    }

    @Test
    void blockResourceIsIdempotentWhenAlreadyBlocked() {
        when(adminMapper.selectResourceForUpdate(5L)).thenReturn(resource("BLOCKED"));

        Map<String, Object> result = adminService.blockResource(5L, "重复操作", ACTOR);

        assertEquals(false, result.get("changed"));
        verify(adminMapper, never()).blockResource(anyLong());
        verify(auditLogService, never()).record(any(), anyString(), anyString(), any(), any(), anyString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void blockResourceWritesAuditWithReasonAndPreviousStatus() {
        when(adminMapper.selectResourceForUpdate(5L)).thenReturn(resource("ACTIVE"));

        Map<String, Object> result = adminService.blockResource(5L, "  含违规内容  ", ACTOR);

        assertEquals(true, result.get("changed"));
        assertEquals("BLOCKED", result.get("status"));
        verify(adminMapper).blockResource(5L);
        ArgumentCaptor<Map<String, Object>> detail = ArgumentCaptor.forClass(Map.class);
        verify(auditLogService).record(eq(ACTOR), eq(AuditActions.DELETE_RESOURCE), eq("RESOURCE"),
                eq(5L), detail.capture(), eq("SUCCESS"));
        assertEquals("含违规内容", detail.getValue().get("reason"));
        assertEquals("ACTIVE", detail.getValue().get("previousStatus"));
        assertEquals(9L, detail.getValue().get("ownerId"));
    }

    // ---------------------------------------------------------------- 标签新增

    @Test
    void createTagNormalizesNameAndDimensionAndWritesAudit() {
        when(adminMapper.selectPublicTagByUnique("COURSE", "Java 基础", null)).thenReturn(null);
        when(adminMapper.insertPublicTag(any())).thenAnswer(inv -> {
            Map<String, Object> params = inv.getArgument(0);
            params.put("tagId", 42L);
            return 1;
        });

        Map<String, Object> result = adminService.createTag("  Java　基础  ", "COURSE", ACTOR);

        assertEquals(42L, result.get("tagId"));
        assertEquals("Java 基础", result.get("tagName"));
        assertEquals("COURSE", result.get("dimension"));
        verify(auditLogService).record(eq(ACTOR), eq(AuditActions.CREATE_TAG), eq("TAG"),
                eq(42L), any(), eq("SUCCESS"));
    }

    @Test
    void createTagRejectsDuplicate() {
        when(adminMapper.selectPublicTagByUnique("COURSE", "Java", null))
                .thenReturn(Map.of("tagId", 1L));

        BizException ex = assertThrows(BizException.class,
                () -> adminService.createTag("Java", "COURSE", ACTOR));

        assertEquals("TAG_INVALID", ex.getCode());
        verify(adminMapper, never()).insertPublicTag(any());
    }

    @Test
    void createTagTranslatesConcurrentDuplicateKey() {
        when(adminMapper.selectPublicTagByUnique("COURSE", "Java", null)).thenReturn(null);
        when(adminMapper.insertPublicTag(any())).thenThrow(new DuplicateKeyException("uk"));

        BizException ex = assertThrows(BizException.class,
                () -> adminService.createTag("Java", "COURSE", ACTOR));

        assertEquals("TAG_INVALID", ex.getCode());
    }

    @Test
    void createTagRejectsBlankName() {
        assertEquals("PARAM_ERROR", assertThrows(BizException.class,
                () -> adminService.createTag("   ", "COURSE", ACTOR)).getCode());
    }

    @Test
    void createTagRejectsInvalidDimension() {
        assertEquals("PARAM_ERROR", assertThrows(BizException.class,
                () -> adminService.createTag("Java", "UNKNOWN", ACTOR)).getCode());
    }

    @Test
    void createTagRejectsOverlongName() {
        assertEquals("PARAM_ERROR", assertThrows(BizException.class,
                () -> adminService.createTag("x".repeat(51), "COURSE", ACTOR)).getCode());
    }

    @Test
    void createTagRejectsControlCharacters() {
        assertEquals("PARAM_ERROR", assertThrows(BizException.class,
                () -> adminService.createTag("Java\u0007", "COURSE", ACTOR)).getCode());
    }

    // ---------------------------------------------------------------- 标签状态机

    @Test
    void updateTagRejectsMergedTag() {
        when(adminMapper.selectTagById(7L)).thenReturn(tag("MERGED"));

        BizException ex = assertThrows(BizException.class,
                () -> adminService.updateTag(7L, "新名字", null, ACTOR));

        assertEquals("TAG_INVALID", ex.getCode());
        verify(adminMapper, never()).updatePublicTag(anyLong(), anyString(), anyString());
    }

    @Test
    void updateTagWithoutChangesIsNoOp() {
        when(adminMapper.selectTagById(7L)).thenReturn(tag("ACTIVE"));

        Map<String, Object> result = adminService.updateTag(7L, "Java", "COURSE", ACTOR);

        assertEquals(false, result.get("changed"));
        verify(adminMapper, never()).updatePublicTag(anyLong(), anyString(), anyString());
        verify(auditLogService, never()).record(any(), anyString(), anyString(), any(), any(), anyString());
    }

    @Test
    void updateTagRejectsRenameCollision() {
        when(adminMapper.selectTagById(7L)).thenReturn(tag("ACTIVE"));
        when(adminMapper.selectPublicTagByUnique("COURSE", "Spring", 7L)).thenReturn(Map.of("tagId", 8L));

        BizException ex = assertThrows(BizException.class,
                () -> adminService.updateTag(7L, "Spring", null, ACTOR));

        assertEquals("TAG_INVALID", ex.getCode());
    }

    @Test
    void updateTagWritesBeforeAfterAudit() {
        when(adminMapper.selectTagById(7L)).thenReturn(tag("ACTIVE"));
        when(adminMapper.selectPublicTagByUnique("EXAM", "Java", 7L)).thenReturn(null);

        Map<String, Object> result = adminService.updateTag(7L, null, "EXAM", ACTOR);

        assertEquals(true, result.get("changed"));
        verify(adminMapper).updatePublicTag(7L, "Java", "EXAM");
        verify(auditLogService).record(eq(ACTOR), eq(AuditActions.UPDATE_TAG), eq("TAG"),
                eq(7L), any(), eq("SUCCESS"));
    }

    @Test
    void disableTagReturnsBindCountAndIsIdempotent() {
        when(adminMapper.selectTagById(7L)).thenReturn(tag("DISABLED"));
        when(adminMapper.countBoundResources(7L)).thenReturn(12L);

        Map<String, Object> result = adminService.disableTag(7L, ACTOR);

        assertEquals(false, result.get("changed"));
        assertEquals(12L, result.get("bindCount"));
        verify(adminMapper, never()).disablePublicTag(anyLong());
        verify(auditLogService, never()).record(any(), anyString(), anyString(), any(), any(), anyString());
    }

    @Test
    void disableTagWritesAuditWithImpact() {
        when(adminMapper.selectTagById(7L)).thenReturn(tag("ACTIVE"));
        when(adminMapper.countBoundResources(7L)).thenReturn(3L);

        Map<String, Object> result = adminService.disableTag(7L, ACTOR);

        assertEquals(true, result.get("changed"));
        verify(adminMapper).disablePublicTag(7L);
        verify(auditLogService).record(eq(ACTOR), eq(AuditActions.DISABLE_TAG), eq("TAG"),
                eq(7L), any(), eq("SUCCESS"));
    }

    @Test
    void disableTagRejectsMergedTag() {
        when(adminMapper.selectTagById(7L)).thenReturn(tag("MERGED"));
        assertEquals("TAG_INVALID", assertThrows(BizException.class,
                () -> adminService.disableTag(7L, ACTOR)).getCode());
    }

    @Test
    void enableTagOnlyAcceptsDisabledState() {
        when(adminMapper.selectTagById(7L)).thenReturn(tag("ACTIVE"));
        assertEquals(false, adminService.enableTag(7L, ACTOR).get("changed"));

        when(adminMapper.selectTagById(8L)).thenReturn(tag("MERGED"));
        assertEquals("TAG_INVALID", assertThrows(BizException.class,
                () -> adminService.enableTag(8L, ACTOR)).getCode());

        when(adminMapper.selectTagById(9L)).thenReturn(tag("DISABLED"));
        assertEquals(true, adminService.enableTag(9L, ACTOR).get("changed"));
        verify(adminMapper).enablePublicTag(9L);
    }

    @Test
    void tagOperationsRejectPrivateOrMissingTag() {
        when(adminMapper.selectTagById(7L)).thenReturn(null);
        assertEquals("TAG_INVALID", assertThrows(BizException.class,
                () -> adminService.disableTag(7L, ACTOR)).getCode());

        Map<String, Object> privateTag = tag("ACTIVE");
        privateTag.put("scope", "PRIVATE");
        when(adminMapper.selectTagById(8L)).thenReturn(privateTag);
        assertEquals("TAG_INVALID", assertThrows(BizException.class,
                () -> adminService.disableTag(8L, ACTOR)).getCode());
    }

    // ---------------------------------------------------------------- 列表与分页

    @Test
    void listResourcesRejectsInvalidEnumAndNormalizesPaging() {
        assertEquals("PARAM_ERROR", assertThrows(BizException.class,
                () -> adminService.listResources(null, "WHATEVER", null, null, null, 1, 20)).getCode());

        when(adminMapper.selectResources(any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(List.of());
        when(adminMapper.countResources(any(), any(), any(), any(), any())).thenReturn(0L);

        Map<String, Object> result = adminService.listResources(null, null, null, null, null, 0, 15);

        assertEquals(1, result.get("page"));
        assertEquals(20, result.get("pageSize"));
        verify(adminMapper).selectResources(isNull(), isNull(), isNull(), isNull(), isNull(), eq(0), eq(20));
    }

    @Test
    void listTagsRejectsOverlongKeyword() {
        assertEquals("PARAM_ERROR", assertThrows(BizException.class,
                () -> adminService.listTags("x".repeat(51), null, null, 1, 20)).getCode());
    }

    // ---------------------------------------------------------------- fixtures

    private Map<String, Object> resource(String status) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("resourceId", 5L);
        row.put("title", "线性代数");
        row.put("status", status);
        row.put("ownerId", 9L);
        return row;
    }

    private Map<String, Object> tag(String status) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("tagId", 7L);
        row.put("tagName", "Java");
        row.put("dimension", "COURSE");
        row.put("status", status);
        row.put("scope", "PUBLIC");
        return row;
    }
}