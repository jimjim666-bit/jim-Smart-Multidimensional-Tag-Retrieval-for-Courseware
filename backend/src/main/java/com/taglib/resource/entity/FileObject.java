package com.taglib.resource.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

/**
 * 文件对象实体，对应 file_object 表。
 */
@Data
@TableName("file_object")
public class FileObject {
    @TableId(type = IdType.INPUT)
    private String fileId;
    private Long resourceId;
    private String originalName;
    private String storageKey;
    private String extension;
    private String mimeType;
    private Long sizeBytes;
    private String checksum;
    private String scanStatus;
    private String storageStatus;
    @TableField(fill = FieldFill.INSERT)
    private Instant createdAt;
}
