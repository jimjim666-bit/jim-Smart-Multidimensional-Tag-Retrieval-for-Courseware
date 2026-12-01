package com.taglib.admin.task;

import com.taglib.admin.AuditActions;
import com.taglib.admin.service.AuditLogService;
import com.taglib.admin.service.CleanupService;
import com.taglib.admin.service.StatisticsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 定时任务（SRS EXT-03 / EXT-06）。
 *
 * <p>cron 由 JVM 时区解释。应用启动时已把默认时区固定为 UTC（TaglibApplication），
 * 因此 yml 中的表达式按 UTC 书写：北京时间 00:10 = UTC 16:10。</p>
 *
 * <p>每个任务自行捕获异常并写审计，避免一次失败中断调度线程；重试由“下次调度 + 幂等”保证。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "taglib.schedule", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ScheduledTasks {

    private static final ZoneOffset BEIJING = ZoneOffset.ofHours(8);

    private final StatisticsService statisticsService;
    private final CleanupService cleanupService;
    private final AuditLogService auditLogService;

    /** 允许的聚合偏差（条）。0 表示任何偏差都告警；生产可按历史波动调大。 */
    @Value("${taglib.stats.deviation-threshold:0}")
    private long deviationThreshold;

    /** 磁盘占用告警阈值（0~1），SRS 5.4 要求 70%。 */
    @Value("${taglib.monitor.disk-usage-threshold:0.7}")
    private double diskUsageThreshold;

    @Value("${taglib.upload-dir:./data/upload/}")
    private String uploadDir;

    @Value("${taglib.log-dir:./data/logs}")
    private String logDir;

    /**
     * 每日聚合“昨天”（北京时间）的上传数、下载数、活跃资源存量，并核对聚合值与明细是否一致。
     */
    @Scheduled(cron = "${taglib.schedule.stats-cron:0 10 16 * * ?}")
    public void aggregateDailyStatistics() {
        LocalDate target = LocalDate.now(BEIJING).minusDays(1);
        try {
            Map<String, Object> row = statisticsService.aggregateAndSave(target);
            Map<String, Object> deviation = statisticsService.checkDeviation(target);
            long maxDiff = number(deviation.get("maxDiff"));

            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("statDate", target.toString());
            detail.put("row", row);
            detail.put("maxDiff", maxDiff);
            detail.put("threshold", deviationThreshold);

            if (maxDiff > deviationThreshold) {
                detail.put("deviation", deviation);
                auditLogService.record(AuditActions.SYSTEM_ACTOR, AuditActions.STATS_DEVIATION,
                        "TASK", null, detail, "FAILURE");
                log.error("日统计与明细偏差超阈值 date={} maxDiff={} threshold={}",
                        target, maxDiff, deviationThreshold);
            } else {
                auditLogService.record(AuditActions.SYSTEM_ACTOR, AuditActions.AGGREGATE_STATISTICS,
                        "TASK", null, detail, "SUCCESS");
                log.info("日统计聚合完成 date={} upload={} download={} active={}",
                        target, row.get("uploadCount"), row.get("downloadCount"), row.get("activeResources"));
            }
        } catch (RuntimeException e) {
            log.error("日统计聚合失败 date={}", target, e);
            recordFailure(AuditActions.AGGREGATE_STATISTICS, target.toString(), e);
        }
    }

    /**
     * 低峰期清理临时文件与到期文件。dryRun=false；任务本身幂等，失败后下次调度自动续跑。
     */
    @Scheduled(cron = "${taglib.schedule.cleanup-cron:0 30 19 * * ?}")
    public void cleanupTempFiles() {
        try {
            Map<String, Object> summary = cleanupService.cleanup(false);
            log.info("清理任务完成 影响文件={} 资源={} 批次={}",
                    summary.get("affectedTotal"), summary.get("staleResources"), summary.get("batches"));
        } catch (RuntimeException e) {
            // CleanupService 已写 FAILURE 审计，这里只记录调度日志
            log.error("清理任务失败，等待下次调度重试", e);
        }
    }

    /**
     * 检查上传目录与日志目录所在磁盘的占用率，超过阈值（默认 70%）写审计并打 ERROR 日志，
     * 供运维告警采集（SRS 5.4）。目录不存在时静默跳过，不阻塞启动。
     */
    @Scheduled(cron = "${taglib.schedule.disk-cron:0 0 18 * * ?}")
    public void checkDiskUsage() {
        checkDiskUsageOf(uploadDir);
        checkDiskUsageOf(logDir);
    }

    private void checkDiskUsageOf(String dir) {
        Path path;
        try {
            path = Paths.get(dir).toAbsolutePath().normalize();
            if (!Files.isDirectory(path)) {
                return;
            }
            FileStore store = Files.getFileStore(path);
            long total = store.getTotalSpace();
            long usable = store.getUsableSpace();
            if (total <= 0) {
                return;
            }
            double usedRatio = (double) (total - usable) / total;
            if (usedRatio < diskUsageThreshold) {
                log.debug("磁盘占用正常 dir={} usage={}%", path, Math.round(usedRatio * 100));
                return;
            }

            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("path", path.toString());
            detail.put("totalBytes", total);
            detail.put("usableBytes", usable);
            detail.put("usagePercent", Math.round(usedRatio * 1000) / 10.0);
            detail.put("threshold", diskUsageThreshold);
            auditLogService.record(AuditActions.SYSTEM_ACTOR, AuditActions.DISK_USAGE_ALERT,
                    "SYSTEM", null, detail, "FAILURE");
            log.error("磁盘占用超过阈值 dir={} usage={}% threshold={}%",
                    path, Math.round(usedRatio * 100), Math.round(diskUsageThreshold * 100));
        } catch (IOException | RuntimeException e) {
            log.warn("磁盘占用检查失败 dir={}", dir, e);
        }
    }

    private void recordFailure(String action, String statDate, RuntimeException cause) {
        try {
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("statDate", statDate);
            detail.put("error", cause.getMessage());
            auditLogService.record(AuditActions.SYSTEM_ACTOR, action, "TASK", null, detail, "FAILURE");
        } catch (RuntimeException auditError) {
            log.error("写任务失败审计失败", auditError);
        }
    }

    private long number(Object value) {
        return value instanceof Number ? ((Number) value).longValue() : 0L;
    }
}