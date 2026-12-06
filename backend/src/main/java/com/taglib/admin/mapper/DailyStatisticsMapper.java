package com.taglib.admin.mapper;

import com.taglib.admin.entity.DailyStatistics;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Mapper
public interface DailyStatisticsMapper {

    /** 读取 [start, end] 区间已聚合的数据，statDate 为 yyyy-MM-dd 字符串 */
    List<Map<String, Object>> selectRange(@Param("start") LocalDate start, @Param("end") LocalDate end);

    Map<String, Object> selectByDate(@Param("date") LocalDate date);

    /** 从 resource / download_record 明细实时聚合某一天（北京时间自然日） */
    Map<String, Object> aggregateDay(@Param("date") LocalDate date);

    /** 幂等写入：uk_date 冲突时覆盖，保证重算/补跑不产生重复行 */
    int upsert(DailyStatistics statistics);
}