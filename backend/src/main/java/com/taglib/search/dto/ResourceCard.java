package com.taglib.search.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 检索结果列表项（SRS 3.6 / 8.2.1(6)）。
 * 只包含列表必需字段：标题、资料类型、上传者昵称、上传时间、下载量、点赞/差评数、标签。
 * createdAt 由 SQL 侧 DATE_FORMAT 转成 UTC ISO 8601 字符串（与 ProfileMapper.xml 保持一致），
 * 避免 Instant/Timestamp 在不同 JVM 时区下序列化成数字或本地时间。
 */
@Data
public class ResourceCard {
    private Long resourceId;
    private String title;
    private String description;
    private String materialType;
    private String visibility;
    private String ownerName;
    private Integer downloadCount;
    private Integer likeCount;
    private Integer dislikeCount;
    private String createdAt;

    /** 由 SearchService 二次查询 resource_tag 后回填，避免在主查询里 GROUP_CONCAT 造成截断 */
    private List<TagView> tags = new ArrayList<>();
}
