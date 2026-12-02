package com.taglib.search.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 评价（点赞/差评）表操作 (SRS 5.1.0)。
 * SQL 较短，按项目既有风格使用注解（与 UserMapper 一致）；多标签检索等复杂 SQL 才用 XML。
 */
public interface RatingMapper {

    /** 普通读取，用于详情页展示“我的评价”，不加锁 */
    @Select("SELECT rating FROM rating WHERE user_id = #{userId} AND resource_id = #{resourceId}")
    String selectRating(@Param("userId") Long userId, @Param("resourceId") Long resourceId);

    /**
     * 加行锁读取旧值，用于评价切换。同一用户对同一资源的并发请求在这里串行化，
     * 避免两个请求都读到旧值、各自按旧值算增量导致计数重复加减。
     */
    @Select("SELECT rating FROM rating WHERE user_id = #{userId} AND resource_id = #{resourceId} FOR UPDATE")
    String selectRatingForUpdate(@Param("userId") Long userId, @Param("resourceId") Long resourceId);

    /** 一条 SQL 完成“有则改、无则插”，依赖 uk_user_resource 唯一键 */
    @Insert("INSERT INTO rating (user_id, resource_id, rating) VALUES (#{userId}, #{resourceId}, #{rating}) "
            + "ON DUPLICATE KEY UPDATE rating = VALUES(rating), updated_at = NOW()")
    int upsertRating(@Param("userId") Long userId,
                     @Param("resourceId") Long resourceId,
                     @Param("rating") String rating);

    /** 取消评价时直接删行，避免 rating='NONE' 与“没有记录”两种状态并存 */
    @Delete("DELETE FROM rating WHERE user_id = #{userId} AND resource_id = #{resourceId}")
    int deleteRating(@Param("userId") Long userId, @Param("resourceId") Long resourceId);
}
