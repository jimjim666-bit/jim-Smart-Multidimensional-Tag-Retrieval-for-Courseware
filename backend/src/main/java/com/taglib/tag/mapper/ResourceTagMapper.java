package com.taglib.tag.mapper;

import com.taglib.tag.entity.BoundTag;
import com.taglib.tag.entity.ResourceTag;
import org.apache.ibatis.annotations.*;
import java.util.List;
import java.util.Set;

public interface ResourceTagMapper {
    @Select("SELECT resource_id FROM resource WHERE resource_id=#{resourceId} AND owner_id=#{userId} AND deleted_at IS NULL")
    Long findOwned(@Param("resourceId") long resourceId, @Param("userId") long userId);

    @Select("""
            SELECT rt.tag_id, t.tag_name, t.status
            FROM resource_tag rt
            LEFT JOIN tag t ON t.tag_id=rt.tag_id
                AND (t.scope='PUBLIC' OR (t.scope='PRIVATE' AND t.creator_id=#{userId}))
            WHERE rt.resource_id=#{resourceId}
            ORDER BY rt.tag_id
            """)
    List<BoundTag> listBound(@Param("resourceId") long resourceId, @Param("userId") long userId);

    @Select("SELECT resource_id FROM resource WHERE resource_id=#{resourceId} AND owner_id=#{userId} AND deleted_at IS NULL FOR UPDATE")
    Long lockOwned(@Param("resourceId") long resourceId, @Param("userId") long userId);

    @Select("SELECT tag_id FROM resource_tag WHERE resource_id=#{resourceId} FOR UPDATE")
    Set<Long> current(long resourceId);

    @Insert({"<script>INSERT INTO resource_tag(resource_id,tag_id) VALUES",
             "<foreach collection='rows' item='row' separator=','>(#{row.resourceId},#{row.tagId})</foreach></script>"})
    void insertAll(@Param("rows") List<ResourceTag> rows);

    @Delete("DELETE FROM resource_tag WHERE resource_id=#{resourceId} AND tag_id=#{tagId}")
    void remove(@Param("resourceId") long resourceId, @Param("tagId") long tagId);
}
