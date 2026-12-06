package com.taglib.search.controller;

import com.taglib.common.result.Result;
import com.taglib.search.dto.PageResult;
import com.taglib.search.dto.ResourceCard;
import com.taglib.search.service.SearchService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpSession;
import java.util.List;

/**
 * 资源检索接口（SRS 4.1.0～4.4.0）。
 * 路径与参数名以《TAGLIB技术实现与五人分工》4.4 为准：
 * GET /api/search?tag_ids=1,2&keyword=计组&sort_by=UPLOAD_TIME&page=1&page_size=20
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class SearchController {

    private final SearchService searchService;

    /**
     * tag_ids 同时兼容两种写法：?tag_ids=1,2,3 与 ?tag_ids=1&tag_ids=2（Spring 自动拆逗号）。
     * 登录态由 LoginInterceptor 统一校验，这里直接取 userId 用于判断私有标签可见性。
     */
    @GetMapping("/search")
    public Result<PageResult<ResourceCard>> search(
            @RequestParam(value = "tag_ids", required = false) List<Long> tagIds,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "sort_by", required = false) String sortBy,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "page_size", required = false) Integer pageSize,
            HttpSession session) {
        Long userId = (Long) session.getAttribute("userId");
        return Result.ok(searchService.search(userId, tagIds, keyword, sortBy, page, pageSize));
    }
}
