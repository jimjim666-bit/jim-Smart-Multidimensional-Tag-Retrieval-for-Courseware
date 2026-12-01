package com.taglib.admin.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/**
 * 管理员后台查询/写入（资源审核、公共标签、统计总览）。
 *
 * <p>资源与标签实体分别由 B/C 维护，这里用 Map 投影，避免在 admin 域重复定义实体与列映射。</p>
 */
@Mapper
public interface AdminMapper {

    List<Map<String, Object>> selectResources(@Param("keyword") String keyword,
                                              @Param("status") String status,
                                              @Param("visibility") String visibility,
                                              @Param("materialType") String materialType,
                                              @Param("ownerId") Long ownerId,
                                              @Param("offset") int offset,
                                              @Param("pageSize") int pageSize);

    Long countResources(@Param("keyword") String keyword,
                        @Param("status") String status,
                        @Param("visibility") String visibility,
                        @Param("materialType") String materialType,
                        @Param("ownerId") Long ownerId);

    /** 行锁读取，保证“校验状态 + 置 BLOCKED + 写审计”在同一事务内串行 */
    Map<String, Object> selectResourceForUpdate(@Param("resourceId") Long resourceId);

    int blockResource(@Param("resourceId") Long resourceId);

    Map<String, Object> selectOverview(@Param("today") String today);

    List<Map<String, Object>> selectPublicTags(@Param("keyword") String keyword,
                                               @Param("dimension") String dimension,
                                               @Param("status") String status,
                                               @Param("offset") int offset,
                                               @Param("pageSize") int pageSize);

    Long countPublicTags(@Param("keyword") String keyword,
                         @Param("dimension") String dimension,
                         @Param("status") String status);

    Map<String, Object> selectTagById(@Param("tagId") Long tagId);

    Map<String, Object> selectPublicTagByUnique(@Param("dimension") String dimension,
                                                @Param("tagName") String tagName,
                                                @Param("excludeTagId") Long excludeTagId);

    int insertPublicTag(Map<String, Object> params);

    int updatePublicTag(@Param("tagId") Long tagId,
                        @Param("tagName") String tagName,
                        @Param("dimension") String dimension);

    int disablePublicTag(@Param("tagId") Long tagId);

    int enablePublicTag(@Param("tagId") Long tagId);

    Long countBoundResources(@Param("tagId") Long tagId);
}