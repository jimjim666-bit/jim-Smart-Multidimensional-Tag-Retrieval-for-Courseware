package com.taglib.tag.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.taglib.tag.entity.Tag;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import java.util.List;
import java.util.Set;

public interface TagMapper extends BaseMapper<Tag> {
    String SELECTABLE = "status='ACTIVE' AND (scope='PUBLIC' OR (scope='PRIVATE' AND creator_id=#{userId}))";

    @Select("SELECT tag_id,tag_name,dimension,scope FROM tag WHERE " + SELECTABLE + " ORDER BY tag_id")
    List<Tag> visible(long userId);

    @Select({"<script>SELECT tag_id FROM tag WHERE " + SELECTABLE + " AND tag_id IN",
             "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>",
             "ORDER BY tag_id FOR SHARE</script>"})
    List<Long> lockSelectable(@Param("userId") long userId, @Param("ids") Set<Long> ids);
}
