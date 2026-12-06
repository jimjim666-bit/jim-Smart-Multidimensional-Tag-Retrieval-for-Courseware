package com.taglib.search.service;

import com.taglib.common.exception.BizException;
import com.taglib.search.dto.ResourceDetail;
import com.taglib.search.dto.ResourceTagRow;
import com.taglib.search.dto.TagView;
import com.taglib.search.mapper.FavoriteMapper;
import com.taglib.search.mapper.RatingMapper;
import com.taglib.search.mapper.SearchMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 资源详情（SRS 3.7）。
 *
 * <p>可见性校验不在这里做：GET /api/resources/{id} 已被 LoginInterceptor 统一拦截
 * （公开+ACTIVE、作者本人、管理员三者之一才放行，见 SRS 6.1.0 与联调约定“权限校验收敛到统一逻辑”）。
 * 这里只负责把详情页需要的四块数据拼齐。
 */
@Service
@RequiredArgsConstructor
public class ResourceDetailService {

    private final SearchMapper searchMapper;
    private final RatingMapper ratingMapper;
    private final FavoriteMapper favoriteMapper;

    public ResourceDetail detail(Long userId, Long resourceId) {
        ResourceDetail detail = searchMapper.selectResourceDetail(resourceId);
        if (detail == null) {
            throw new BizException("RESOURCE_NOT_FOUND", "资源不存在或已删除");
        }

        // 前端据此显示编辑/删除按钮；后端写操作仍会独立校验 owner，见联调约定
        detail.setOwner(userId != null && userId.equals(detail.getOwnerId()));

        List<TagView> tags = new ArrayList<>();
        for (ResourceTagRow row : searchMapper.selectTagsByResourceIds(Collections.singletonList(resourceId))) {
            tags.add(new TagView(row.getTagId(), row.getTagName(), row.getDimension()));
        }
        detail.setTags(tags);

        String myRating = ratingMapper.selectRating(userId, resourceId);
        detail.setMyRating(myRating == null ? "NONE" : myRating);
        detail.setFavorited(favoriteMapper.countFavorite(userId, resourceId) > 0);
        return detail;
    }
}
