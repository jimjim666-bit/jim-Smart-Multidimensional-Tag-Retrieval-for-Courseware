package com.taglib.search.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 资源详情（SRS 3.7 资源详情页需求）。
 * 一次性返回页面所需的全部数据：基本信息、标签、文件信息、我的评价与收藏状态、是否作者本人。
 * 外键与统计字段全部只读，前端不据此做权限判断，只用于按钮显隐。
 */
@Data
public class ResourceDetail {
    private Long resourceId;
    private String title;
    private String description;
    private String materialType;
    private String visibility;
    /** UPLOADING/PROCESSING/ACTIVE/FAILED/DELETED/BLOCKED，前端对非 ACTIVE 显示状态标识 */
    private String status;
    private Long ownerId;
    private String ownerName;
    /** 当前登录用户是否作者本人：决定是否显示编辑/删除按钮（后端仍会独立校验，SRS 6.1.0） */
    private boolean owner;
    private Integer downloadCount;
    private Integer likeCount;
    private Integer dislikeCount;
    private String createdAt;
    private String updatedAt;

    private List<TagView> tags = new ArrayList<>();
    /** LIKE / DISLIKE / NONE，来自 rating 表 */
    private String myRating = "NONE";
    private boolean favorited;

    /** 以下来自 file_object 中该资源最新的可用文件；无文件时为 null */
    private String fileName;
    private Long fileSize;
    private String fileExtension;
    private String mimeType;
}
