package com.taglib.search.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 资源列表/详情中展示的标签视图（SRS 8.2.1(6)：列表项需展示标签）。
 * dimension 供前端按维度分组着色，取值见 SRS 4.1.5：COURSE/EXAM/MATERIAL/YEAR/OTHER。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TagView {
    private Long tagId;
    private String tagName;
    private String dimension;
}
