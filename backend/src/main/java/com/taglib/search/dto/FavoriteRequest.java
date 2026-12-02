package com.taglib.search.dto;

import lombok.Data;

/** POST /api/resources/{id}/favorite 的请求体：favorite 为 true 收藏 / false 取消 (SRS 5.2.0) */
@Data
public class FavoriteRequest {
    private Boolean favorite;
}
