package com.taglib.admin.service;

import com.taglib.admin.AuditActions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class CleanupServiceTest {

    @TempDir
    Path uploadDir;

    @Mock
    private JdbcTemplate jdbcTemplate;
    @Mock
    private AuditLogService auditLogService;

    private CleanupService cleanupService;

    @BeforeEach
    void setUp() {
        cleanupService = spy(new CleanupService(jdbcTemplate, auditLogService));
        ReflectionTestUtils.setField(cleanupService, "uploadDir", uploadDir.toString());
        ReflectionTestUtils.setField(cleanupService, "tempRetentionDays", 3);
        ReflectionTestUtils.setField(cleanupService, "deletedRetentionDays", 30);
        ReflectionTestUtils.setField(cleanupService, "batchSize", 2);

        lenient().doReturn(List.of()).when(cleanupService).storageKeys();
        lenient().doReturn(List.of()).when(cleanupService).findStaleResourceIds(anyInt(), anyLong(), anyInt());
        lenient().doReturn(List.of()).when(cleanupService).findExpiredResourceIds(anyInt(), anyLong(), anyInt());
    }

    @Test
    void dryRunCountsOldOrphanButKeepsFile() throws IOException {
        Path orphan = oldFile("orphan.txt");

        Map<String, Object> result = cleanupService.cleanup(true);

        assertEquals(1, result.get("orphanFiles"));
        assertTrue(Files.exists(orphan), "dryRun 不允许真正删除");
        verify(cleanupService, never()).deleteOrphanFile(any());
        verify(auditLogService).record(eq(AuditActions.SYSTEM_ACTOR),
                eq(AuditActions.CLEANUP_TEMP_FILES), eq("TASK"), any(), any(), eq("SUCCESS"));
    }

    @Test
    void realRunWritesAuditBeforeDeletingOrphan() throws IOException {
        oldFile("orphan.txt");
        List<String> events = new ArrayList<>();
        doAnswer(inv -> {
            events.add("audit");
            return null;
        }).when(auditLogService).record(any(), anyString(), anyString(), any(), any(), anyString());
        doAnswer(inv -> {
            events.add("delete");
            return true;
        }).when(cleanupService).deleteOrphanFile(any());

        cleanupService.cleanup(false);

        assertEquals(List.of("audit", "delete", "audit"), events,
                "必须先写审计（计划删除清单），再删文件，最后写汇总审计");
    }

    @Test
    void auditFailureAbortsOrphanDeletion() throws IOException {
        Path orphan = oldFile("orphan.txt");
        doThrow(new RuntimeException("audit db down"))
                .when(auditLogService).record(any(), anyString(), anyString(), any(), any(), anyString());

        assertThrows(RuntimeException.class, () -> cleanupService.cleanup(false));

        verify(cleanupService, never()).deleteOrphanFile(any());
        assertTrue(Files.exists(orphan), "审计写不进去时不能删除文件");
    }

    @Test
    void referencedFileIsNotTreatedAsOrphan() throws IOException {
        Path referenced = oldFile("keep.txt");
        doReturn(List.of("keep.txt")).when(cleanupService).storageKeys();

        Map<String, Object> result = cleanupService.cleanup(false);

        assertEquals(0, result.get("orphanFiles"));
        assertTrue(Files.exists(referenced));
        verify(cleanupService, never()).deleteOrphanFile(any());
    }

    @Test
    void expiredResourceMarksFileObjectDeleted() {
        doReturn(List.of(5L), List.of()).when(cleanupService)
                .findExpiredResourceIds(anyInt(), anyLong(), anyInt());
        doReturn(List.of(fileRow("f1", "202611/missing.txt"))).when(cleanupService).findAvailableFiles(5L);

        Map<String, Object> result = cleanupService.cleanup(false);

        assertEquals(1, result.get("expiredResources"));
        assertEquals(1, result.get("expiredFiles"));
        verify(cleanupService).markFileDeleted("f1");
    }

    @Test
    void staleUploadsAreBatchedAndMarkedDeleted() {
        doReturn(List.of(3L), List.of()).when(cleanupService)
                .findStaleResourceIds(anyInt(), anyLong(), anyInt());
        doReturn(List.of(fileRow("f2", "202610/a.txt"))).when(cleanupService).findAvailableFiles(3L);

        Map<String, Object> result = cleanupService.cleanup(false);

        assertEquals(1, result.get("staleResources"));
        assertEquals(1, result.get("staleFiles"));
        verify(cleanupService).markFileDeleted("f2");
    }

    @Test
    void failureWritesFailureAuditAndRethrows() {
        doThrow(new RuntimeException("db down"))
                .when(cleanupService).findStaleResourceIds(anyInt(), anyLong(), anyInt());

        assertThrows(RuntimeException.class, () -> cleanupService.cleanup(false));

        verify(auditLogService).record(eq(AuditActions.SYSTEM_ACTOR),
                eq(AuditActions.CLEANUP_TEMP_FILES), eq("TASK"), any(), any(), eq("FAILURE"));
    }

    @Test
    void missingUploadDirectorySkipsFileScan() {
        ReflectionTestUtils.setField(cleanupService, "uploadDir", uploadDir.resolve("nope").toString());

        Map<String, Object> result = cleanupService.cleanup(true);

        assertEquals(0, result.get("orphanFiles"));
        verify(cleanupService, never()).deleteOrphanFile(any());
    }

    private Path oldFile(String name) throws IOException {
        Path file = uploadDir.resolve(name);
        Files.writeString(file, "x");
        Files.setLastModifiedTime(file, FileTime.from(Instant.now().minus(10, ChronoUnit.DAYS)));
        return file;
    }

    private Map<String, Object> fileRow(String fileId, String storageKey) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("fileId", fileId);
        row.put("storageKey", storageKey);
        return row;
    }
}