package com.taglib.search.mapper;

import com.taglib.search.dto.ResourceAccess;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Map;

/**
 * 互动功能需要读取的资源状态与计数读写。
 *
 * <p>说明：resource 表的主人是 B（资源文件域），按联调约定“不直接调用他人模块的 Service”，
 * 这里只放 D 需要的最小操作（读状态、读计数、原子加减计数、下载量累加），不做资源增删改。
 * 文件读取已改由 B 的 FileStorageService 提供，本类不再查询 file_object。
 */
public interface ResourceStatMapper {

    /** 权限判断用：一次取出所有者、可见性、状态；已逻辑删除的资源查不到 */
    @Select("SELECT resource_id AS resourceId, owner_id AS ownerId, visibility, status "
            + "FROM resource WHERE resource_id = #{resourceId} AND deleted_at IS NULL")
    ResourceAccess selectAccess(@Param("resourceId") Long resourceId);

    @Select("SELECT like_count AS likeCount, dislike_count AS dislikeCount "
            + "FROM resource WHERE resource_id = #{resourceId}")
    Map<String, Object> selectCounts(@Param("resourceId") Long resourceId);

    /**
     * 原子加减计数，避免“先 SELECT 再 UPDATE”在并发下丢失更新 (SRS 5.1.0)。
     * GREATEST(...,0) 兜底防止出现负数；不显式改 updated_at（该列有 ON UPDATE CURRENT_TIMESTAMP）。
     */
    @Update("UPDATE resource SET like_count = GREATEST(like_count + #{likeDelta}, 0), "
            + "dislike_count = GREATEST(dislike_count + #{dislikeDelta}, 0) "
            + "WHERE resource_id = #{resourceId}")
    int adjustCounts(@Param("resourceId") Long resourceId,
                     @Param("likeDelta") int likeDelta,
                     @Param("dislikeDelta") int dislikeDelta);

    /** 下载量原子加一 (SRS 5.3.0)，不先查后写，避免并发丢失更新 */
    @Update("UPDATE resource SET download_count = download_count + 1 WHERE resource_id = #{resourceId}")
    int incrementDownloadCount(@Param("resourceId") Long resourceId);
}
