package com.taglib.admin.service;

import com.taglib.admin.AuditActions;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 维护任务（SRS EXT-03）：清理上传失败/中断留下的临时文件，以及逻辑删除资源的到期文件。
 *
 * <p>设计要点：</p>
 * <ul>
 *   <li>dryRun 只统计不删除，用于上线前评估影响面；</li>
 *   <li>按 resource_id 游标分批处理，单批可重试，失败后下一次从断点继续；</li>
 *   <li>只删除文件与 file_object 行，保留 resource / download_record / audit_log，
 *       避免破坏下载历史与外键关系（SRS 5.5 要求明细至少保留 6 个月）；</li>
 *   <li>每批之间不持有长事务，降低对线上读写的影响。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CleanupService {

    private static final int MAX_BATCHES = 20;

    private final JdbcTemplate jdbcTemplate;
    private final AuditLogService auditLogService;

    @Value("${taglib.upload-dir:./data/upload/}")
    private String uploadDir;

    @Value("${taglib.maintenance.temp-retention-days:3}")
    private int tempRetentionDays;

    @Value("${taglib.maintenance.deleted-retention-days:30}")
    private int deletedRetentionDays;

    @Value("${taglib.maintenance.batch-size:200}")
    private int batchSize;

    /**
     * 执行一次清理。任何异常都会写一条 FAILURE 审计后继续抛出，交给调用方（定时任务）记录日志。
     */
    public Map<String, Object> cleanup(boolean dryRun) {
        long startedAt = System.currentTimeMillis();
        int orphanFiles = 0;
        int staleFiles = 0;
        int staleResources = 0;
        int expiredFiles = 0;
        int expiredResources = 0;
        int batches = 0;

        try {
            Path root = uploadRoot();
            if (root != null) {
                orphanFiles = cleanOrphanFiles(root, dryRun);
            }

            int[] stale = cleanStaleUploads(dryRun);
            staleResources = stale[0];
            staleFiles = stale[1];
            batches += stale[2];

            int[] expired = cleanExpiredDeletedResources(dryRun);
            expiredResources = expired[0];
            expiredFiles = expired[1];
            batches += expired[2];
        } catch (RuntimeException e) {
            Map<String, Object> failure = new LinkedHashMap<>();
            failure.put("dryRun", dryRun);
            failure.put("error", e.getMessage());
            failure.put("durationMs", System.currentTimeMillis() - startedAt);
            recordQuietly(failure, "FAILURE");
            throw e;
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("dryRun", dryRun);
        summary.put("orphanFiles", orphanFiles);
        summary.put("staleResources", staleResources);
        summary.put("staleFiles", staleFiles);
        summary.put("expiredResources", expiredResources);
        summary.put("expiredFiles", expiredFiles);
        summary.put("batches", batches);
        summary.put("affectedTotal", orphanFiles + staleFiles + expiredFiles);
        summary.put("tempRetentionDays", tempRetentionDays);
        summary.put("deletedRetentionDays", deletedRetentionDays);
        summary.put("batchSize", batchSize);
        summary.put("durationMs", System.currentTimeMillis() - startedAt);

        recordQuietly(summary, "SUCCESS");
        log.info("清理任务完成 dryRun={} 孤儿文件={} 失败上传文件={} 到期文件={} 批次={} 耗时={}ms",
                dryRun, orphanFiles, staleFiles, expiredFiles, batches, summary.get("durationMs"));
        return summary;
    }

    /**
     * 扫描上传目录中不被 file_object 引用、且超过保留期的孤儿文件。
     * storage_key 可能是相对路径或纯文件名，两种形式都参与比对。
     */
    private int cleanOrphanFiles(Path root, boolean dryRun) {
        Set<String> known = new HashSet<>();
        for (String key : storageKeys()) {
            String normalized = normalizeKey(key);
            if (normalized.isEmpty()) {
                continue;
            }
            known.add(normalized);
            int slash = normalized.lastIndexOf('/');
            known.add(slash >= 0 ? normalized.substring(slash + 1) : normalized);
        }

        Instant cutoff = Instant.now().minus(tempRetentionDays, ChronoUnit.DAYS);
        Set<String> candidates = new HashSet<>();
        try (Stream<Path> stream = Files.walk(root)) {
            stream.filter(Files::isRegularFile).forEach(path -> {
                String relative = normalizeKey(root.relativize(path).toString());
                if (known.contains(relative) || known.contains(path.getFileName().toString())) {
                    return;
                }
                try {
                    if (Files.getLastModifiedTime(path).toInstant().isBefore(cutoff)) {
                        candidates.add(path.toString());
                    }
                } catch (IOException e) {
                    log.warn("读取文件修改时间失败，跳过 {}", path, e);
                }
            });
        } catch (IOException e) {
            log.warn("扫描上传目录失败：{}", root, e);
            return 0;
        }

        int deleted = 0;
        if (!dryRun && !candidates.isEmpty()) {
            // 先留痕再删除：即使删除过程中进程中断，审计里也能查到原本计划删掉哪些文件。
            recordOrphanDeletionPlan(root, candidates);
        }
        for (String candidate : candidates) {
            if (dryRun) {
                deleted++;
                continue;
            }
            if (deleteOrphanFile(Paths.get(candidate))) {
                deleted++;
            }
        }
        return deleted;
    }

    /** 删除单个孤儿文件；包级可见，便于测试替换为可观测实现。 */
    boolean deleteOrphanFile(Path path) {
        try {
            return Files.deleteIfExists(path);
        } catch (IOException e) {
            log.warn("删除孤儿文件失败 {}", path, e);
            return false;
        }
    }

    private void recordOrphanDeletionPlan(Path root, Set<String> candidates) {
        List<String> sample = candidates.stream()
                .map(path -> normalizeKey(root.relativize(Paths.get(path)).toString()))
                .sorted()
                .limit(20)
                .toList();
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("phase", "ORPHAN_DELETE_PLAN");
        detail.put("plannedFiles", candidates.size());
        detail.put("sample", sample);
        detail.put("tempRetentionDays", tempRetentionDays);
        // 审计写失败时直接抛出，宁可不删也不能删得没有记录。
        auditLogService.record(AuditActions.SYSTEM_ACTOR, AuditActions.CLEANUP_TEMP_FILES,
                "TASK", null, detail, "SUCCESS");
    }

    /**
     * 处理长期停留在 UPLOADING / FAILED 的资源：删除其残留文件并把 file_object 标记为 DELETED。
     * 资源行保留为 FAILED，用户端可看到失败原因；本方法幂等，可重复执行。
     *
     * @return [处理的资源数, 删除的文件数, 批次]
     */
    private int[] cleanStaleUploads(boolean dryRun) {
        long cursor = 0L;
        int resources = 0;
        int files = 0;
        int batches = 0;

        while (batches < MAX_BATCHES) {
            List<Long> ids = findStaleResourceIds(tempRetentionDays, cursor, batchSize);
            if (ids.isEmpty()) {
                break;
            }
            for (Long resourceId : ids) {
                int[] result = deleteResourceFiles(resourceId, dryRun);
                files += result[0];
                resources++;
                cursor = resourceId;
            }
            batches++;
            if (ids.size() < batchSize) {
                break;
            }
        }
        return new int[]{resources, files, batches};
    }

    /**
     * 逻辑删除超过保留期的资源：物理删除文件与 file_object 行。
     * 保留 resource / download_record / rating / favorite，保证历史与审计可追溯。
     *
     * @return [处理的资源数, 删除的文件数, 批次]
     */
    private int[] cleanExpiredDeletedResources(boolean dryRun) {
        long cursor = 0L;
        int resources = 0;
        int files = 0;
        int batches = 0;

        while (batches < MAX_BATCHES) {
            List<Long> ids = findExpiredResourceIds(deletedRetentionDays, cursor, batchSize);
            if (ids.isEmpty()) {
                break;
            }
            for (Long resourceId : ids) {
                int[] result = deleteResourceFiles(resourceId, dryRun);
                files += result[0];
                resources++;
                cursor = resourceId;
            }
            batches++;
            if (ids.size() < batchSize) {
                break;
            }
        }
        return new int[]{resources, files, batches};
    }

    /**
     * 删除某个资源的可用文件：先删磁盘文件，再删 file_object 行。
     * dryRun 时只统计可删除数量。
     *
     * @return [删除的文件数, 处理的行数]
     */
    private int[] deleteResourceFiles(Long resourceId, boolean dryRun) {
        List<Map<String, Object>> rows = findAvailableFiles(resourceId);
        int deletedFiles = 0;
        for (Map<String, Object> row : rows) {
            String fileId = String.valueOf(row.get("fileId"));
            String storageKey = (String) row.get("storageKey");
            if (dryRun) {
                deletedFiles++;
                continue;
            }
            deleteStoredFile(storageKey);
            markFileDeleted(fileId);
            deletedFiles++;
        }
        return new int[]{deletedFiles, rows.size()};
    }

    // ---------------------------------------------------------------- 数据访问（包级可见，便于单测替换）

    List<String> storageKeys() {
        return jdbcTemplate.queryForList("SELECT storage_key FROM file_object", String.class);
    }

    List<Long> findStaleResourceIds(int retentionDays, long cursor, int limit) {
        String sql = "SELECT resource_id FROM resource"
                + " WHERE status IN ('UPLOADING', 'FAILED')"
                + "   AND updated_at < DATE_SUB(UTC_TIMESTAMP(), INTERVAL ? DAY)"
                + "   AND resource_id > ?"
                + " ORDER BY resource_id LIMIT ?";
        return jdbcTemplate.queryForList(sql, Long.class, retentionDays, cursor, limit);
    }

    List<Long> findExpiredResourceIds(int retentionDays, long cursor, int limit) {
        String sql = "SELECT resource_id FROM resource"
                + " WHERE deleted_at IS NOT NULL"
                + "   AND deleted_at < DATE_SUB(UTC_TIMESTAMP(), INTERVAL ? DAY)"
                + "   AND resource_id > ?"
                + " ORDER BY resource_id LIMIT ?";
        return jdbcTemplate.queryForList(sql, Long.class, retentionDays, cursor, limit);
    }

    List<Map<String, Object>> findAvailableFiles(long resourceId) {
        return jdbcTemplate.queryForList(
                "SELECT file_id AS fileId, storage_key AS storageKey FROM file_object"
                        + " WHERE resource_id = ? AND storage_status = 'AVAILABLE'", resourceId);
    }

    void markFileDeleted(String fileId) {
        jdbcTemplate.update("UPDATE file_object SET storage_status = 'DELETED' WHERE file_id = ?", fileId);
    }

    private boolean deleteStoredFile(String storageKey) {
        String key = normalizeKey(storageKey);
        if (key.isEmpty()) {
            return false;
        }
        Path root = uploadRoot();
        if (root == null) {
            return false;
        }
        Path path = root.resolve(key).normalize();
        if (!path.startsWith(root)) {
            log.warn("storage_key 越界，拒绝删除：{}", storageKey);
            return false;
        }
        try {
            return Files.deleteIfExists(path);
        } catch (IOException e) {
            log.warn("删除文件失败 {}", path, e);
            return false;
        }
    }

    private Path uploadRoot() {
        Path root = Paths.get(uploadDir).toAbsolutePath().normalize();
        if (!Files.isDirectory(root)) {
            log.debug("上传目录不存在，跳过文件清理：{}", root);
            return null;
        }
        return root;
    }

    private String normalizeKey(String key) {
        if (key == null) {
            return "";
        }
        String value = key.trim().replace('\\', '/');
        while (value.startsWith("./")) {
            value = value.substring(2);
        }
        while (value.startsWith("/")) {
            value = value.substring(1);
        }
        return value;
    }

    private void recordQuietly(Map<String, Object> detail, String result) {
        try {
            auditLogService.record(AuditActions.SYSTEM_ACTOR, AuditActions.CLEANUP_TEMP_FILES,
                    "TASK", null, detail, result);
        } catch (RuntimeException e) {
            // 允许 MySQL 未启动时手动跑清理；审计失败不应掩盖清理结果
            log.warn("写清理任务审计失败", e);
        }
    }
}