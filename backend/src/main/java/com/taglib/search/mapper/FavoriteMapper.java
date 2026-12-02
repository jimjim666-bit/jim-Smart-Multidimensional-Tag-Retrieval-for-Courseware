package com.taglib.search.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 收藏表操作 (SRS 5.2.0)。收藏/取消收藏必须幂等（SRS 4.1.7）：
 * 重复收藏不报错、不产生第二行；重复取消不报错。
 */
public interface FavoriteMapper {

    /** INSERT IGNORE 依赖 uk_user_resource 唯一键，重复收藏变成 0 行影响，天然幂等 */
    @Insert("INSERT IGNORE INTO favorite (user_id, resource_id) VALUES (#{userId}, #{resourceId})")
    int insertIgnore(@Param("userId") Long userId, @Param("resourceId") Long resourceId);

    @Delete("DELETE FROM favorite WHERE user_id = #{userId} AND resource_id = #{resourceId}")
    int deleteFavorite(@Param("userId") Long userId, @Param("resourceId") Long resourceId);

    /** 详情页展示“我是否已收藏”，也可用于回显操作后的最终状态 */
    @Select("SELECT COUNT(*) FROM favorite WHERE user_id = #{userId} AND resource_id = #{resourceId}")
    int countFavorite(@Param("userId") Long userId, @Param("resourceId") Long resourceId);
}
