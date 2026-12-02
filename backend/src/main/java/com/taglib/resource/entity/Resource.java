package com.taglib.resource.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

/**
 * 资源元数据实体，对应 resource 表。
 * 资源与文件的关联以 file_object.resource_id 为权威方向，此处不冗余保存 file_id。
 */
@Data
@TableName("resource")
public class Resource {
    @TableId(type = IdType.AUTO)
    private Long resourceId;
    private Long ownerId;
    private String title;
    private String description;
    private String materialType;
    private String visibility;
    private String status;
    private Integer downloadCount;
    private Integer likeCount;
    private Integer dislikeCount;
    @TableField(fill = FieldFill.INSERT)
    private Instant createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Instant updatedAt;
    private Instant deletedAt;
}
