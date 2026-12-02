package com.taglib.resource.controller;

import com.taglib.common.result.Result;
import com.taglib.resource.service.ResourceService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpSession;
import java.util.Map;

/**
 * 资源元数据与上传控制器。
 */
@RestController
@RequestMapping("/api/resources")
@RequiredArgsConstructor
public class ResourceController {

    private final ResourceService resourceService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<?> upload(HttpSession session,
                            @RequestParam("file") MultipartFile file,
                            @RequestParam(value = "title", required = false) String title,
                            @RequestParam(value = "description", required = false) String description,
                            @RequestParam(value = "materialType", required = false) String materialType,
                            @RequestParam(value = "material_type", required = false) String materialTypeSnake,
                            @RequestParam(value = "visibility", required = false) String visibility) {
        Long userId = (Long) session.getAttribute("userId");
        String resolvedType = materialType != null ? materialType : materialTypeSnake;
        return Result.ok(resourceService.upload(userId, file, title, description, resolvedType, visibility));
    }

    @PutMapping("/{id}")
    public Result<?> update(HttpSession session,
                            @PathVariable("id") Long id,
                            @RequestBody Map<String, Object> body) {
        Long userId = (Long) session.getAttribute("userId");
        String title = asString(body.get("title"));
        String description = asString(body.get("description"));
        Object rawType = body.containsKey("materialType") ? body.get("materialType") : body.get("material_type");
        String materialType = asString(rawType);
        String visibility = asString(body.get("visibility"));
        return Result.ok(resourceService.updateMetadata(userId, id, title, description, materialType, visibility));
    }

    @DeleteMapping("/{id}")
    public Result<?> delete(HttpSession session, @PathVariable("id") Long id) {
        Long userId = (Long) session.getAttribute("userId");
        resourceService.logicalDelete(userId, id);
        return Result.ok();
    }

    @PatchMapping("/{id}/visibility")
    public Result<?> updateVisibility(HttpSession session,
                                      @PathVariable("id") Long id,
                                      @RequestBody Map<String, Object> body) {
        Long userId = (Long) session.getAttribute("userId");
        String visibility = asString(body.get("visibility"));
        return Result.ok(resourceService.updateVisibility(userId, id, visibility));
    }

    private String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
