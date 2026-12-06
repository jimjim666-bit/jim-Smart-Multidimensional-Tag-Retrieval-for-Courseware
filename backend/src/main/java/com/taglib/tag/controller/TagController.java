package com.taglib.tag.controller;

import com.taglib.common.result.Result;
import com.taglib.tag.entity.BoundTag;
import com.taglib.tag.entity.Tag;
import com.taglib.tag.service.TagInput;
import com.taglib.tag.service.TagService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class TagController {
    private final TagService service;

    @PostMapping("/tags")
    public Result<?> create(@SessionAttribute("userId") long userId, @RequestBody TagInput.Create input) {
        return Result.ok(Map.of("tagId", service.create(userId, input)));
    }

    @GetMapping("/tags/mine")
    public Result<List<Tag>> visible(@SessionAttribute("userId") long userId) {
        return Result.ok(service.visible(userId));
    }

    @PostMapping("/resources/{id}/tags")
    public Result<?> append(@SessionAttribute("userId") long userId, @PathVariable String id,
                            @RequestBody TagInput.Selection input) {
        service.save(userId, TagInput.id(id), input.ids(false), TagService.Mode.APPEND);
        return Result.ok();
    }

    @GetMapping("/resources/{id}/tags")
    public Result<List<BoundTag>> bound(@SessionAttribute("userId") long userId, @PathVariable String id) {
        return Result.ok(service.bound(userId, TagInput.id(id)));
    }

    @PutMapping("/resources/{id}/tags")
    public Result<?> replace(@SessionAttribute("userId") long userId, @PathVariable String id,
                             @RequestBody TagInput.Selection input) {
        service.save(userId, TagInput.id(id), input.ids(true), TagService.Mode.REPLACE);
        return Result.ok();
    }

    @DeleteMapping("/resources/{id}/tags/{tagId}")
    public Result<?> remove(@SessionAttribute("userId") long userId, @PathVariable String id, @PathVariable String tagId) {
        service.remove(userId, TagInput.id(id), TagInput.id(tagId));
        return Result.ok();
    }
}
