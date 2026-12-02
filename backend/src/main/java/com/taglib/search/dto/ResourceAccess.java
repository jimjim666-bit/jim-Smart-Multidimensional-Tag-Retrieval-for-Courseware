package com.taglib.search.dto;

import lombok.Data;

/**
 * 互动（评价/收藏/下载）前的资源状态快照，仅用于服务端权限判断，不对外输出。
 * 与 LoginInterceptor 的可见性判断保持同一口径：PUBLIC + ACTIVE 才允许他人互动 (SRS 6.1.0)。
 */
@Data
public class ResourceAccess {
    private Long resourceId;
    private Long ownerId;
    private String visibility;
    private String status;
}
