package com.taglib.search.controller;

import com.taglib.common.result.Result;
import com.taglib.search.dto.ResourceDetail;
import com.taglib.search.service.ResourceDetailService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpSession;

/**
 * 资源详情接口（SRS 3.7 / 4.4 检索与互动域）。
 * 方法与 B 的资源管理接口同属 /api/resources，但占用的是 GET /{id}，
 * 与 PUT /{id}、DELETE /{id} 不冲突。
 */
@RestController
@RequestMapping("/api/resources")
@RequiredArgsConstructor
public class ResourceDetailController {

    private final ResourceDetailService resourceDetailService;

    @GetMapping("/{id}")
    public Result<ResourceDetail> detail(@PathVariable("id") Long resourceId, HttpSession session) {
        Long userId = (Long) session.getAttribute("userId");
        return Result.ok(resourceDetailService.detail(userId, resourceId));
    }
}
