package com.taglib.search.mapper;

import com.taglib.search.dto.ResourceCard;
import com.taglib.search.dto.ResourceDetail;
import com.taglib.search.dto.ResourceTagRow;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 检索专用 Mapper（多标签 AND 交集、关键词模糊、排序分页），
 * SQL 全部写在 resources/mapper/SearchMapper.xml，便于对照 SRS 4.2.0 检查。
 */
public interface SearchMapper {

    /** 公开资源分页查询；tagIds 为空时退化为只按关键词过滤（SRS 4.1/4.2/4.3/4.4） */
    List<ResourceCard> selectPublicResources(@Param("keyword") String keyword,
                                             @Param("tagIds") List<Long> tagIds,
                                             @Param("tagCount") int tagCount,
                                             @Param("sortBy") String sortBy,
                                             @Param("offset") int offset,
                                             @Param("pageSize") int pageSize);

    /** 与列表同条件的总数，用于分页（SRS 4.1.6 total） */
    long countPublicResources(@Param("keyword") String keyword,
                              @Param("tagIds") List<Long> tagIds,
                              @Param("tagCount") int tagCount);

    /**
     * 校验 tagIds 是否全部可用：存在、ACTIVE、且对当前用户可见（公共标签或本人私有标签）。
     * 返回值等于 tagIds.size() 才算通过，否则抛 TAG_INVALID（SRS 4.1.6）。
     */
    int countUsableTags(@Param("tagIds") List<Long> tagIds,
                        @Param("userId") Long userId);

    /** 批量取这批资源的标签，供列表项展示（SRS 8.2.1(6)） */
    List<ResourceTagRow> selectTagsByResourceIds(@Param("resourceIds") List<Long> resourceIds);

    /**
     * 资源详情主体（含所有者昵称与最新可用文件），不含标签/我的评价/收藏状态，
     * 那三项由 Service 分别补齐（SRS 3.7）。已逻辑删除的资源查不到。
     */
    ResourceDetail selectResourceDetail(@Param("resourceId") Long resourceId);
}
