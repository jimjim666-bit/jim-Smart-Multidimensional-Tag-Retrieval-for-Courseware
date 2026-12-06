package com.taglib.search.controller;

import com.taglib.common.result.Result;
import com.taglib.search.dto.FavoriteRequest;
import com.taglib.search.dto.RatingRequest;
import com.taglib.search.service.InteractionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpSession;

/**
 * 资源互动接口（SRS 5.1.0 点赞/差评、5.2.0 收藏）。
 * 这两个接口都是写操作，登录拦截器不做可见性判断（它只拦 GET/HEAD），
 * 资源权限一律在 InteractionService 里复核，不依赖前端。
 */
@RestController
@RequestMapping("/api/resources")
@RequiredArgsConstructor
public class InteractionController {

    private final InteractionService interactionService;

    /** POST /api/resources/{id}/rating  body: {"rating":"LIKE"} */
    @PostMapping("/{id}/rating")
    public Result<Object> rate(@PathVariable("id") Long resourceId,
                               @RequestBody(required = false) RatingRequest body,
                               HttpSession session) {
        Long userId = (Long) session.getAttribute("userId");
        String rating = body == null ? null : body.getRating();
        return Result.ok(interactionService.rate(userId, resourceId, rating));
    }

    /** POST /api/resources/{id}/favorite  body: {"favorite":true} */
    @PostMapping("/{id}/favorite")
    public Result<Object> favorite(@PathVariable("id") Long resourceId,
                                   @RequestBody(required = false) FavoriteRequest body,
                                   HttpSession session) {
        Long userId = (Long) session.getAttribute("userId");
        Boolean favorite = body == null ? null : body.getFavorite();
        return Result.ok(interactionService.favorite(userId, resourceId, favorite));
    }
}
