package com.taglib.search.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;

/**
 * 下载记录写入 (SRS 5.3.0)，供 E 的统计与排查使用。
 * 本期只记成功下载；DENIED / NOT_FOUND / ERROR 的记录待统计端确有需要时再加，
 * 避免为每一次越权探测都写一行日志放大攻击面。
 */
public interface DownloadRecordMapper {

    @Insert("INSERT INTO download_record (resource_id, user_id, result) VALUES (#{resourceId}, #{userId}, 'SUCCESS')")
    int insertSuccess(@Param("resourceId") Long resourceId, @Param("userId") Long userId);
}
