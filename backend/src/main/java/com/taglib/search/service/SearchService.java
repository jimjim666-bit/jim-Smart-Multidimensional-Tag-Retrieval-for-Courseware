package com.taglib.search.service;

import com.taglib.common.exception.BizException;
import com.taglib.search.dto.PageResult;
import com.taglib.search.dto.ResourceCard;
import com.taglib.search.dto.ResourceTagRow;
import com.taglib.search.dto.TagView;
import com.taglib.search.mapper.SearchMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 资源检索服务，对应 SRS 4.1.0 单标签检索、4.2.0 多标签检索、4.3.0 关键词搜索、4.4.0 结果排序。
 *
 * <p>入参约束集中在本类，Controller 不做校验（SRS 4.1.6）：
 * 关键词去首尾空格后不超过 100 字符；tag_ids 去重后不超过 20 个且必须全部可用；
 * sort_by 只允许 UPLOAD_TIME/DOWNLOAD_COUNT，非法值报 PARAM_ERROR；
 * page / page_size 非法时静默回落（与 A 的 UserService 口径一致，全组统一），页码超出最大页返回空列表。
 */
@Service
@RequiredArgsConstructor
public class SearchService {

    private static final int MAX_KEYWORD_LENGTH = 100;
    private static final int MAX_TAG_COUNT = 20;
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final String SORT_UPLOAD_TIME = "UPLOAD_TIME";
    private static final String SORT_DOWNLOAD_COUNT = "DOWNLOAD_COUNT";
    private static final Set<String> SORT_WHITELIST = new HashSet<>(Arrays.asList(SORT_UPLOAD_TIME, SORT_DOWNLOAD_COUNT));
    private static final Set<Integer> PAGE_SIZE_WHITELIST = new HashSet<>(Arrays.asList(10, 20, 50));

    private final SearchMapper searchMapper;

    // TODO(SRS 4.1.6)：数据字典里还有“资料类型过滤（material_type 数组）”，本期不做——
    // 分工文档给 /api/search 的契约未纳入该参数，前端也不传。后续要补时：
    // Service 增加 List<String> materialTypes 入参并校验白名单，SearchMapper.xml 的 publicFilter 里
    // 加 <if test="materialTypes != null and materialTypes.size() > 0"> AND r.material_type IN (...) </if>。
    public PageResult<ResourceCard> search(Long userId,
                                           List<Long> rawTagIds,
                                           String rawKeyword,
                                           String rawSortBy,
                                           Integer rawPage,
                                           Integer rawPageSize) {
        String keyword = normalizeKeyword(rawKeyword);
        String sortBy = normalizeSortBy(rawSortBy);
        int page = normalizePage(rawPage);
        int pageSize = normalizePageSize(rawPageSize);
        List<Long> tagIds = normalizeTagIds(rawTagIds);

        // 标签可用性先于查询校验：非法标签直接报 TAG_INVALID，避免把越权标签当成“无结果”
        if (!tagIds.isEmpty() && searchMapper.countUsableTags(tagIds, userId) < tagIds.size()) {
            throw new BizException("TAG_INVALID", "所选标签不存在、已禁用或无权使用");
        }

        int tagCount = tagIds.size();
        long total = searchMapper.countPublicResources(keyword, tagIds, tagCount);
        if (total == 0) {
            return PageResult.of(0L, page, pageSize, Collections.<ResourceCard>emptyList());
        }

        long offset = (long) (page - 1) * pageSize;
        if (offset >= total) {
            // 页码超出最大页：返回空列表而非报错（SRS 4.1.6）
            return PageResult.of(total, page, pageSize, Collections.<ResourceCard>emptyList());
        }

        List<ResourceCard> list = searchMapper.selectPublicResources(
                keyword, tagIds, tagCount, sortBy, (int) offset, pageSize);
        attachTags(list);
        return PageResult.of(total, page, pageSize, list);
    }

    /** 批量补标签，避免 N+1 查询；单资源标签上限 20（SRS 4.1.5），这里不做截断 */
    private void attachTags(List<ResourceCard> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        List<Long> resourceIds = list.stream()
                .map(ResourceCard::getResourceId)
                .collect(Collectors.toList());
        Map<Long, List<TagView>> grouped = new HashMap<>();
        for (ResourceTagRow row : searchMapper.selectTagsByResourceIds(resourceIds)) {
            grouped.computeIfAbsent(row.getResourceId(), k -> new ArrayList<>())
                    .add(new TagView(row.getTagId(), row.getTagName(), row.getDimension()));
        }
        for (ResourceCard card : list) {
            List<TagView> tags = grouped.get(card.getResourceId());
            card.setTags(tags == null ? new ArrayList<>() : tags);
        }
    }

    /**
     * 关键词：去首尾空格，空串视为不过滤；超过 100 字符报 PARAM_ERROR。
     * 转义 LIKE 通配符，防止用户输入 "%" 或 "_" 把全表捞出来（参数仍由 #{} 绑定，无注入风险）。
     */
    private String normalizeKeyword(String rawKeyword) {
        if (rawKeyword == null) {
            return null;
        }
        String keyword = rawKeyword.trim();
        if (keyword.isEmpty()) {
            return null;
        }
        if (keyword.codePointCount(0, keyword.length()) > MAX_KEYWORD_LENGTH) {
            throw new BizException("PARAM_ERROR", "关键词不能超过 " + MAX_KEYWORD_LENGTH + " 个字符");
        }
        return keyword.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /** 标签 ID：去空、去重（保持前端勾选顺序），去重后超过 20 个报 PARAM_ERROR */
    private List<Long> normalizeTagIds(List<Long> rawTagIds) {
        if (rawTagIds == null || rawTagIds.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Long> distinct = new LinkedHashSet<>();
        for (Long tagId : rawTagIds) {
            if (tagId != null) {
                distinct.add(tagId);
            }
        }
        if (distinct.size() > MAX_TAG_COUNT) {
            throw new BizException("PARAM_ERROR", "一次最多选择 " + MAX_TAG_COUNT + " 个标签");
        }
        return new ArrayList<>(distinct);
    }

    /** 排序字段白名单校验，缺省按上传时间（SRS 4.4.0） */
    private String normalizeSortBy(String rawSortBy) {
        if (rawSortBy == null || rawSortBy.trim().isEmpty()) {
            return SORT_UPLOAD_TIME;
        }
        String sortBy = rawSortBy.trim().toUpperCase();
        if (!SORT_WHITELIST.contains(sortBy)) {
            throw new BizException("PARAM_ERROR", "排序方式只支持 " + SORT_UPLOAD_TIME + " 或 " + SORT_DOWNLOAD_COUNT);
        }
        return sortBy;
    }

    /**
     * 页码非法（null 或小于 1）按第 1 页处理，不报错。
     * 与 A 的 UserService.normalizePage 保持同一口径：分页参数只是展示参数，不值得让整个请求失败。
     */
    private int normalizePage(Integer rawPage) {
        if (rawPage == null || rawPage < 1) {
            return 1;
        }
        return rawPage;
    }

    /**
     * 每页数量只允许 10/20/50，非法值（含 null）静默回落为 20。
     * 与 A 的 UserService.normalizePageSize 保持一致，避免前端传错值时一个页面报错、一个页面正常。
     */
    private int normalizePageSize(Integer rawPageSize) {
        if (rawPageSize == null || !PAGE_SIZE_WHITELIST.contains(rawPageSize)) {
            return DEFAULT_PAGE_SIZE;
        }
        return rawPageSize;
    }
}
