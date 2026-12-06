package com.taglib.search.dto;

import lombok.Data;

/**
 * resource_tag 联表 tag 的中间行，仅用于把标签批量挂到列表项上。
 * 独立于 TagView 是因为它多一个 resourceId，且不对外输出。
 */
@Data
public class ResourceTagRow {
    private Long resourceId;
    private Long tagId;
    private String tagName;
    private String dimension;
}
