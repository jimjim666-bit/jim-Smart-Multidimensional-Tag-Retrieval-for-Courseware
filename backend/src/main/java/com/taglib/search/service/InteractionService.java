package com.taglib.search.service;

import com.taglib.common.exception.BizException;
import com.taglib.search.dto.ResourceAccess;
import com.taglib.search.mapper.FavoriteMapper;
import com.taglib.search.mapper.RatingMapper;
import com.taglib.search.mapper.ResourceStatMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 资源互动服务：点赞/差评 (SRS 5.1.0)、收藏/取消收藏 (SRS 5.2.0)。
 *
 * <p>两条贯穿全局的规则：
 * <ul>
 *   <li>只能对“公开且状态为 ACTIVE”的资源互动，私有与他人的未上架资源一律拒绝（SRS 5.1.0/5.2.0 前置条件）；</li>
 *   <li>评价切换与计数更新必须在同一事务里，计数用原子加减而不是先查后写（SRS 5.1.0）。</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class InteractionService {

    private static final String RATING_LIKE = "LIKE";
    private static final String RATING_DISLIKE = "DISLIKE";
    private static final String RATING_NONE = "NONE";
    private static final Set<String> RATING_VALUES =
            new HashSet<>(Arrays.asList(RATING_LIKE, RATING_DISLIKE, RATING_NONE));

    private final ResourceStatMapper resourceStatMapper;
    private final RatingMapper ratingMapper;
    private final FavoriteMapper favoriteMapper;

    /**
     * 点赞/差评。规则：再次提交与当前相同的评价视为取消（置 NONE），
     * 由 LIKE 直接切到 DISLIKE 时同步把 like_count -1、dislike_count +1。
     *
     * @return 最新计数与“我的评价”，前端回显无需再查详情
     */
    @Transactional
    public Map<String, Object> rate(Long userId, Long resourceId, String rawRating) {
        String requested = normalizeRating(rawRating);
        requirePublicActive(resourceId);

        // 加行锁读旧值：同一用户并发点两次不会各自按旧值算增量
        String old = ratingMapper.selectRatingForUpdate(userId, resourceId);
        String target = (old != null && old.equals(requested)) ? RATING_NONE : requested;

        if (RATING_NONE.equals(target)) {
            if (old != null) {
                ratingMapper.deleteRating(userId, resourceId);
            }
        } else {
            ratingMapper.upsertRating(userId, resourceId, target);
        }

        int likeDelta = delta(old, target, RATING_LIKE);
        int dislikeDelta = delta(old, target, RATING_DISLIKE);
        if (likeDelta != 0 || dislikeDelta != 0) {
            resourceStatMapper.adjustCounts(resourceId, likeDelta, dislikeDelta);
        }
        return buildRatingState(resourceId, target);
    }

    /**
     * 收藏/取消收藏。收藏是幂等设置：重复收藏、重复取消都不报错（SRS 4.1.7）。
     * 取消收藏不校验可见性——资源被下架或删除后，用户仍应能把它从收藏夹里清掉。
     */
    @Transactional
    public Map<String, Object> favorite(Long userId, Long resourceId, Boolean favorite) {
        if (favorite == null) {
            throw new BizException("PARAM_ERROR", "缺少收藏状态 favorite");
        }
        if (Boolean.TRUE.equals(favorite)) {
            requirePublicActive(resourceId);
            favoriteMapper.insertIgnore(userId, resourceId);
        } else {
            favoriteMapper.deleteFavorite(userId, resourceId);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("favorited", favoriteMapper.countFavorite(userId, resourceId) > 0);
        return result;
    }

    /** 只能对公开且 ACTIVE 的资源互动；不存在与无权访问使用同一句提示，避免枚举探测 */
    private void requirePublicActive(Long resourceId) {
        ResourceAccess access = resourceStatMapper.selectAccess(resourceId);
        if (access == null) {
            throw new BizException("RESOURCE_NOT_FOUND", "资源不存在或不可操作");
        }
        if (!"PUBLIC".equals(access.getVisibility()) || !"ACTIVE".equals(access.getStatus())) {
            throw new BizException("RESOURCE_FORBIDDEN", "资源不存在或不可操作");
        }
    }

    private String normalizeRating(String rawRating) {
        if (rawRating == null) {
            throw new BizException("PARAM_ERROR", "缺少评价类型 rating");
        }
        String rating = rawRating.trim().toUpperCase();
        if (!RATING_VALUES.contains(rating)) {
            throw new BizException("PARAM_ERROR", "评价类型只支持 LIKE、DISLIKE、NONE");
        }
        return rating;
    }

    /** 某类评价的数量变化：由 1→0 为 -1，0→1 为 +1，不变为 0；null 视为 0 */
    private static int delta(String oldValue, String newValue, String kind) {
        int before = kind.equals(oldValue) ? 1 : 0;
        int after = kind.equals(newValue) ? 1 : 0;
        return after - before;
    }

    private Map<String, Object> buildRatingState(Long resourceId, String myRating) {
        Map<String, Object> counts = resourceStatMapper.selectCounts(resourceId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("likeCount", intOrZero(counts, "likeCount"));
        result.put("dislikeCount", intOrZero(counts, "dislikeCount"));
        result.put("myRating", myRating);
        return result;
    }

    private static int intOrZero(Map<String, Object> row, String key) {
        if (row == null) {
            return 0;
        }
        Object value = row.get(key);
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }
}
