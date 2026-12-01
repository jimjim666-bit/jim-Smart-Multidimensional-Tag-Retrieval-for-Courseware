package com.taglib.admin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.taglib.admin.entity.AuditLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface AuditLogMapper extends BaseMapper<AuditLog> {

    List<Map<String, Object>> selectPage(@Param("actorId") Long actorId,
                                         @Param("action") String action,
                                         @Param("targetType") String targetType,
                                         @Param("targetId") Long targetId,
                                         @Param("from") String from,
                                         @Param("to") String to,
                                         @Param("offset") int offset,
                                         @Param("pageSize") int pageSize);

    Long countPage(@Param("actorId") Long actorId,
                   @Param("action") String action,
                   @Param("targetType") String targetType,
                   @Param("targetId") Long targetId,
                   @Param("from") String from,
                   @Param("to") String to);
}