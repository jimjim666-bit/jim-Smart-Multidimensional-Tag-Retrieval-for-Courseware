package com.taglib.admin.service;

import com.taglib.admin.AuditActions;
import com.taglib.admin.entity.DailyStatistics;
import com.taglib.admin.mapper.AdminMapper;
import com.taglib.admin.mapper.DailyStatisticsMapper;
import com.taglib.common.exception.BizException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StatisticsServiceTest {

    private static final ZoneOffset BEIJING = ZoneOffset.ofHours(8);
    private static final LocalDate TODAY = LocalDate.now(BEIJING);

    @Mock
    private AdminMapper adminMapper;
    @Mock
    private DailyStatisticsMapper dailyStatisticsMapper;
    @Mock
    private AuditLogService auditLogService;

    private StatisticsService statisticsService;

    @BeforeEach
    void setUp() {
        statisticsService = new StatisticsService(adminMapper, dailyStatisticsMapper, auditLogService);
    }

    @Test
    void overviewUsesBeijingTodayAndNeverReturnsNull() {
        when(adminMapper.selectOverview(TODAY.toString())).thenReturn(null);

        Map<String, Object> empty = statisticsService.overview();
        assertNotNull(empty);
        assertTrue(empty.isEmpty());

        Map<String, Object> row = new LinkedHashMap<>();
        row.put("uploadTotal", 10);
        when(adminMapper.selectOverview(TODAY.toString())).thenReturn(row);
        assertEquals(10, statisticsService.overview().get("uploadTotal"));
    }

    @Test
    void dailyFillsMissingDatesWithoutHoles() {
        LocalDate start = TODAY.minusDays(6);
        Map<String, Object> existing = statRow(TODAY.minusDays(3), 1, 2, 3);
        when(dailyStatisticsMapper.selectRange(start, TODAY)).thenReturn(List.of(existing));
        when(dailyStatisticsMapper.aggregateDay(any())).thenAnswer(inv -> statAggregate(1, 2, 3));
        when(dailyStatisticsMapper.upsert(any())).thenReturn(1);

        Map<String, Object> result = statisticsService.daily(7);

        assertEquals("7", String.valueOf(result.get("days")));
        List<?> list = (List<?>) result.get("list");
        assertEquals(7, list.size());
        List<String> dates = new ArrayList<>();
        for (Object item : list) {
            dates.add(String.valueOf(((Map<?, ?>) item).get("statDate")));
        }
        assertEquals(start.toString(), dates.get(0));
        assertEquals(TODAY.toString(), dates.get(6));
        for (int i = 1; i < dates.size(); i++) {
            assertEquals(LocalDate.parse(dates.get(i - 1)).plusDays(1).toString(), dates.get(i),
                    "日期必须连续：" + dates);
        }
        // 已有且非当天的行直接复用；其余 6 天（含今天）重新聚合
        verify(dailyStatisticsMapper, times(6)).upsert(any());
    }

    @Test
    void dailyRecomputesTodayEvenWhenRowExists() {
        LocalDate start = TODAY.minusDays(1);
        when(dailyStatisticsMapper.selectRange(start, TODAY))
                .thenReturn(List.of(statRow(TODAY, 99, 99, 99)));
        when(dailyStatisticsMapper.aggregateDay(any())).thenAnswer(inv -> statAggregate(4, 5, 6));
        when(dailyStatisticsMapper.upsert(any())).thenReturn(1);

        Map<String, Object> result = statisticsService.daily(2);
        Map<?, ?> today = (Map<?, ?>) ((List<?>) result.get("list")).get(1);

        assertEquals(4, today.get("uploadCount"));
        assertEquals(6, today.get("activeResources"));
    }

    @Test
    void dailyRejectsOutOfRangeWindow() {
        assertEquals("PARAM_ERROR", assertThrows(BizException.class,
                () -> statisticsService.daily(0)).getCode());
        assertEquals("PARAM_ERROR", assertThrows(BizException.class,
                () -> statisticsService.daily(91)).getCode());
    }

    @Test
    void aggregateAndSaveStoresAggregatedCounts() {
        when(dailyStatisticsMapper.aggregateDay(TODAY)).thenAnswer(inv -> statAggregate(7, 8, 9));
        when(dailyStatisticsMapper.upsert(any())).thenReturn(1);

        Map<String, Object> result = statisticsService.aggregateAndSave(TODAY);

        assertEquals("7", String.valueOf(result.get("uploadCount")));
        assertEquals("9", String.valueOf(result.get("activeResources")));

        ArgumentCaptor<DailyStatistics> captor = ArgumentCaptor.forClass(DailyStatistics.class);
        verify(dailyStatisticsMapper).upsert(captor.capture());
        assertEquals(TODAY, captor.getValue().getStatDate());
        assertEquals(8, captor.getValue().getDownloadCount());
    }

    @Test
    void rebuildWritesAuditOnceForWholeRange() {
        when(dailyStatisticsMapper.aggregateDay(any())).thenAnswer(inv -> statAggregate(1, 1, 1));
        when(dailyStatisticsMapper.upsert(any())).thenReturn(1);

        Map<String, Object> result = statisticsService.rebuild(3, 9L);

        assertEquals("3", String.valueOf(result.get("rebuiltRows")));
        verify(dailyStatisticsMapper, times(3)).upsert(any());
        verify(auditLogService).record(eq(9L), eq(AuditActions.REBUILD_STATISTICS), eq("TASK"),
                any(), any(), eq("SUCCESS"));
    }

    @Test
    void deviationIsConsistentWhenCountsMatch() {
        LocalDate day = TODAY.minusDays(1);
        when(dailyStatisticsMapper.selectByDate(day)).thenReturn(statRow(day, 2, 3, 4));
        when(dailyStatisticsMapper.aggregateDay(day)).thenAnswer(inv -> statAggregate(2, 3, 4));

        Map<String, Object> check = statisticsService.checkDeviation(day);

        assertEquals(true, check.get("consistent"));
        assertEquals("0", String.valueOf(check.get("maxDiff")));
    }

    @Test
    void deviationFlagsActiveResourcesMismatch() {
        LocalDate day = TODAY.minusDays(1);
        when(dailyStatisticsMapper.selectByDate(day)).thenReturn(statRow(day, 2, 3, 4));
        when(dailyStatisticsMapper.aggregateDay(day)).thenAnswer(inv -> statAggregate(2, 3, 7));

        Map<String, Object> check = statisticsService.checkDeviation(day);

        assertEquals(false, check.get("consistent"));
        assertEquals("3", String.valueOf(check.get("maxDiff")));
        assertEquals("3", String.valueOf(check.get("activeDiff")));
    }

    @Test
    void missingStoredRowCountsAsInconsistent() {
        LocalDate day = TODAY.minusDays(1);
        when(dailyStatisticsMapper.selectByDate(day)).thenReturn(null);
        when(dailyStatisticsMapper.aggregateDay(day)).thenAnswer(inv -> statAggregate(1, 2, 3));

        Map<String, Object> check = statisticsService.checkDeviation(day);

        assertFalse((Boolean) check.get("consistent"));
        assertEquals("3", String.valueOf(check.get("maxDiff")));
        verify(dailyStatisticsMapper, never()).upsert(any());
    }

    private Map<String, Object> statRow(LocalDate day, int upload, int download, int active) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("statDate", day.toString());
        row.put("uploadCount", upload);
        row.put("downloadCount", download);
        row.put("activeResources", active);
        return row;
    }

    private Map<String, Object> statAggregate(int upload, int download, int active) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("uploadCount", upload);
        row.put("downloadCount", download);
        row.put("activeResources", active);
        return row;
    }
}