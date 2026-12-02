package com.taglib.search.dto;

import lombok.Data;

/** POST /api/resources/{id}/rating 的请求体：rating 取 LIKE / DISLIKE / NONE (SRS 5.1.0) */
@Data
public class RatingRequest {
    private String rating;
}
