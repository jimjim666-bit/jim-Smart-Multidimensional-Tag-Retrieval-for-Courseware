package com.taglib.admin.service;

import com.taglib.admin.AuditActions;
import com.taglib.admin.entity.DailyStatistics;
import com.taglib.admin.mapper.AdminMapper;
import com.taglib.admin.mapper.DailyStatisticsMapper;
import com.taglib.common.exception.BizException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 统计聚合（SRS EXT-06 / 3.3.7.3）。
 *
 * <p>聚合值完全来自明细表，可按任意日期重算；daily_statistics 只是物化缓存。
 * 读取近 N 天数据时，缺失日期与“今天”会实时补算并回写，这样新部署或任务漏跑也能自愈。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StatisticsService {

    /** 统计业务日按北京时间（UTC+8）划分，与 MySQL 会话时区（UTC）解耦 */
    private static final ZoneOffset BEIJING = ZoneOffset.ofHours(8);
    private static final int MAX_DAYS = 90;

    private final AdminMapper adminMapper;
    private final DailyStatisticsMapper dailyStatisticsMapper;
    private final AuditLogService auditLogService;

    public Map<String, Object> overview() {
        String today = LocalDate.now(BEIJING).toString();
        Map<String, Object> data = adminMapper.selectOverview(today);
        return data == null ? new LinkedHashMap<>() : data;
    }

    /**
     * 近 N 天折线图数据（按日期升序、连续无空洞）。
     * 今天的数据始终重算：当日下载量随时增长，不能依赖尚未执行的定时任务。
     */
    public Map<String, Object> daily(Integer daysParam) {
        int days = normalizeDays(daysParam);
        LocalDate end = LocalDate.now(BEIJING);
        LocalDate start = end.minusDays(days - 1L);

        Map<String, Map<String, Object>> stored = new HashMap<>();
        for (Map<String, Object> row : dailyStatisticsMapper.selectRange(start, end)) {
            stored.put(String.valueOf(row.get("statDate")), row);
        }

        List<Map<String, Object>> list = new ArrayList<>(days);
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            Map<String, Object> row = stored.get(date.toString());
            if (row == null || date.equals(end)) {
                row = aggregateAndSave(date);
            }
            list.add(row);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("days", days);
        result.put("startDate", start.toString());
        result.put("endDate", end.toString());
        result.put("list", list);
        return result;
    }

    /** 从明细重算并写入某一天，返回与接口一致的行结构。 */
    public Map<String, Object> aggregateAndSave(LocalDate date) {
        DailyStatistics statistics = aggregate(date);
        dailyStatisticsMapper.upsert(statistics);

        Map<String, Object> row = new LinkedHashMap<>();
        row.put("statDate", date.toString());
        row.put("uploadCount", statistics.getUploadCount());
        row.put("downloadCount", statistics.getDownloadCount());
        row.put("activeResources", statistics.getActiveResources());
        return row;
    }

    /** 从 resource / download_record 明细实时聚合，不落库。 */
    public DailyStatistics aggregate(LocalDate date) {
        Map<String, Object> raw = dailyStatisticsMapper.aggregateDay(date);
        DailyStatistics statistics = new DailyStatistics();
        statistics.setStatDate(date);
        statistics.setUploadCount(intValue(raw, "uploadCount"));
        statistics.setDownloadCount(intValue(raw, "downloadCount"));
        statistics.setActiveResources(intValue(raw, "activeResources"));
        return statistics;
    }

    /**
     * 手动重算最近 N 天（SRS EXT-06“可从明细重算”）。逐日 upsert，可重复执行。
     */
    public Map<String, Object> rebuild(Integer daysParam, Long actorId) {
        int days = normalizeDays(daysParam);
        LocalDate end = LocalDate.now(BEIJING);
        LocalDate start = end.minusDays(days - 1L);

        int rows = 0;
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            aggregateAndSave(date);
            rows++;
        }

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("days", days);
        detail.put("startDate", start.toString());
        detail.put("endDate", end.toString());
        detail.put("rows", rows);
        auditLogService.record(actorId, AuditActions.REBUILD_STATISTICS, "TASK", null, detail, "SUCCESS");

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("days", days);
        result.put("startDate", start.toString());
        result.put("endDate", end.toString());
        result.put("rebuiltRows", rows);
        return result;
    }

    /**
     * 比对某日已落库聚合值与明细实时值（EXT-06 偏差告警）。
     * maxDiff 为三项指标的绝对偏差最大值；无历史行时视为不一致。
     */
    public Map<String, Object> checkDeviation(LocalDate date) {
        Map<String, Object> stored = dailyStatisticsMapper.selectByDate(date);
        DailyStatistics actual = aggregate(date);

        int uploadDiff;
        int downloadDiff;
        int activeDiff;
        boolean consistent;
        if (stored == null) {
            uploadDiff = actual.getUploadCount();
            downloadDiff = actual.getDownloadCount();
            activeDiff = actual.getActiveResources();
            consistent = false;
        } else {
            uploadDiff = Math.abs(intValue(stored, "uploadCount") - actual.getUploadCount());
            downloadDiff = Math.abs(intValue(stored, "downloadCount") - actual.getDownloadCount());
            activeDiff = Math.abs(intValue(stored, "activeResources") - actual.getActiveResources());
            consistent = uploadDiff == 0 && downloadDiff == 0 && activeDiff == 0;
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("statDate", date.toString());
        result.put("stored", stored);
        result.put("actual", aggregateMap(actual));
        result.put("uploadDiff", uploadDiff);
        result.put("downloadDiff", downloadDiff);
        result.put("activeDiff", activeDiff);
        result.put("maxDiff", Math.max(uploadDiff, Math.max(downloadDiff, activeDiff)));
        result.put("consistent", consistent);
        return result;
    }

    private Map<String, Object> aggregateMap(DailyStatistics statistics) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("statDate", statistics.getStatDate().toString());
        map.put("uploadCount", statistics.getUploadCount());
        map.put("downloadCount", statistics.getDownloadCount());
        map.put("activeResources", statistics.getActiveResources());
        return map;
    }

    private int normalizeDays(Integer daysParam) {
        int days = daysParam == null ? 30 : daysParam;
        if (days < 1 || days > MAX_DAYS) {
            throw new BizException("PARAM_ERROR", "days 需在 1~" + MAX_DAYS + " 之间");
        }
        return days;
    }

    private int intValue(Map<String, Object> row, String key) {
        Object value = row == null ? null : row.get(key);
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }
}