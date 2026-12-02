package com.taglib.search.dto;

import lombok.Data;

import java.util.List;

/**
 * 统一分页响应体，字段名与 A 的 UserService.buildPageResult 一致（total/page/pageSize/list），
 * 前端分页组件只写一套解析逻辑。
 */
@Data
public class PageResult<T> {
    private long total;
    private int page;
    private int pageSize;
    private List<T> list;

    public static <T> PageResult<T> of(long total, int page, int pageSize, List<T> list) {
        PageResult<T> r = new PageResult<>();
        r.total = total;
        r.page = page;
        r.pageSize = pageSize;
        r.list = list;
        return r;
    }
}
