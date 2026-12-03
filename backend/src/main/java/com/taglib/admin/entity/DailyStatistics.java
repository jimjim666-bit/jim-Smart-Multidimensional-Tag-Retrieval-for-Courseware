package com.taglib.admin.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;

/**
 * 日聚合统计（SRS EXT-06 / 表 4.1.8）。
 *
 * <p>stat_date 按北京时间自然日聚合，表内只存 DATE；聚合值均可由 resource / download_record
 * 明细重算（见 AdminMapper.aggregateDay），因此聚合表损坏后可通过重建接口恢复。</p>
 */
@Data
@TableName("daily_statistics")
public class DailyStatistics {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 北京时间自然日 */
    private LocalDate statDate;

    /** 当日上传的资源数（含之后被逻辑删除/下架的资源，上传行为已发生） */
    private Integer uploadCount;

    /** 当日 result=SUCCESS 的下载记录数 */
    private Integer downloadCount;

    /** 截至当日结束仍处于 ACTIVE 且未删除的资源存量 */
    private Integer activeResources;
}