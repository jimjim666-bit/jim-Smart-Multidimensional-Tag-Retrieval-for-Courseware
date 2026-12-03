package com.taglib.admin.task;

import com.taglib.admin.AuditActions;
import com.taglib.admin.service.AuditLogService;
import com.taglib.admin.service.CleanupService;
import com.taglib.admin.service.StatisticsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScheduledTasksTest {

    private static final ZoneOffset BEIJING = ZoneOffset.ofHours(8);
    private static final LocalDate YESTERDAY = LocalDate.now(BEIJING).minusDays(1);

    @TempDir
    Path tempDir;

    @Mock
    private StatisticsService statisticsService;
    @Mock
    private CleanupService cleanupService;
    @Mock
    private AuditLogService auditLogService;

    private ScheduledTasks tasks;

    @BeforeEach
    void setUp() {
        tasks = new ScheduledTasks(statisticsService, cleanupService, auditLogService);
        ReflectionTestUtils.setField(tasks, "deviationThreshold", 0L);
        ReflectionTestUtils.setField(tasks, "diskUsageThreshold", 0.0d);
        ReflectionTestUtils.setField(tasks, "uploadDir", tempDir.toString());
        ReflectionTestUtils.setField(tasks, "logDir", tempDir.toString());
    }

    @Test
    void aggregateTaskWritesSuccessAuditForYesterday() {
        when(statisticsService.aggregateAndSave(YESTERDAY)).thenReturn(row(1, 2, 3));
        when(statisticsService.checkDeviation(YESTERDAY)).thenReturn(deviation(0));

        tasks.aggregateDailyStatistics();

        verify(auditLogService).record(eq(AuditActions.SYSTEM_ACTOR),
                eq(AuditActions.AGGREGATE_STATISTICS), eq("TASK"), isNull(), any(), eq("SUCCESS"));
    }

    @Test
    void aggregateTaskAlertsWhenDeviationExceedsThreshold() {
        when(statisticsService.aggregateAndSave(any())).thenReturn(row(1, 2, 3));
        when(statisticsService.checkDeviation(any())).thenReturn(deviation(5));

        tasks.aggregateDailyStatistics();

        verify(auditLogService).record(eq(AuditActions.SYSTEM_ACTOR),
                eq(AuditActions.STATS_DEVIATION), eq("TASK"), isNull(), any(), eq("FAILURE"));
    }

    @Test
    void aggregateTaskSwallowsExceptionsAndRecordsFailure() {
        when(statisticsService.aggregateAndSave(any())).thenThrow(new RuntimeException("db down"));

        assertDoesNotThrow(() -> tasks.aggregateDailyStatistics());

        verify(auditLogService).record(eq(AuditActions.SYSTEM_ACTOR),
                eq(AuditActions.AGGREGATE_STATISTICS), eq("TASK"), isNull(), any(), eq("FAILURE"));
    }

    @Test
    void cleanupTaskSwallowsExceptions() {
        when(cleanupService.cleanup(false)).thenThrow(new RuntimeException("disk error"));

        assertDoesNotThrow(() -> tasks.cleanupTempFiles());
    }

    @Test
    void diskCheckAlertsAboveThreshold() {
        tasks.checkDiskUsage();

        verify(auditLogService, atLeastOnce()).record(eq(AuditActions.SYSTEM_ACTOR),
                eq(AuditActions.DISK_USAGE_ALERT), eq("SYSTEM"), isNull(), any(), eq("FAILURE"));
    }

    @Test
    void diskCheckSkipsMissingDirectories() {
        ReflectionTestUtils.setField(tasks, "uploadDir", tempDir.resolve("missing").toString());
        ReflectionTestUtils.setField(tasks, "logDir", tempDir.resolve("missing").toString());

        tasks.checkDiskUsage();

        verify(auditLogService, never()).record(any(), anyString(), anyString(), any(), any(), anyString());
    }

    private Map<String, Object> row(int upload, int download, int active) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("uploadCount", upload);
        row.put("downloadCount", download);
        row.put("activeResources", active);
        return row;
    }

    private Map<String, Object> deviation(long maxDiff) {
        Map<String, Object> deviation = new LinkedHashMap<>();
        deviation.put("maxDiff", maxDiff);
        deviation.put("consistent", maxDiff == 0);
        return deviation;
    }
}