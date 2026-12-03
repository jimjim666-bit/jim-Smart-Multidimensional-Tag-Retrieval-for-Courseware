package com.taglib.admin;

/**
 * 审计日志操作码字典（SRS EXT-02 要求使用稳定代码，禁止只记录自然语言）。
 *
 * <p>新增操作码时同步更新 docs/E-管理员后台实现说明.md 与前端 Audit 页的筛选下拉。</p>
 */
public final class AuditActions {

    /** 管理员下架（软删除）违规资源 */
    public static final String DELETE_RESOURCE = "DELETE_RESOURCE";
    /** 新增公共标签 */
    public static final String CREATE_TAG = "CREATE_TAG";
    /** 修改公共标签名称/分类 */
    public static final String UPDATE_TAG = "UPDATE_TAG";
    /** 禁用公共标签 */
    public static final String DISABLE_TAG = "DISABLE_TAG";
    /** 重新启用公共标签 */
    public static final String ENABLE_TAG = "ENABLE_TAG";
    /** 定时任务清理临时文件 / 物理清理到期资源 */
    public static final String CLEANUP_TEMP_FILES = "CLEANUP_TEMP_FILES";
    /** 管理端手动重算日统计 */
    public static final String REBUILD_STATISTICS = "REBUILD_STATISTICS";
    /** 定时任务每日聚合 */
    public static final String AGGREGATE_STATISTICS = "AGGREGATE_STATISTICS";
    /** 聚合值与明细偏差超阈值告警 */
    public static final String STATS_DEVIATION = "STATS_DEVIATION";
    /** 磁盘占用超过阈值告警（SRS 5.4，70%） */
    public static final String DISK_USAGE_ALERT = "DISK_USAGE_ALERT";

    /** 系统账号（定时任务）actor_id */
    public static final long SYSTEM_ACTOR = 0L;

    private AuditActions() {
    }
}