package com.taglib.tag.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.Instant;

@Data
public class Tag {
    @TableId(type = IdType.AUTO)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long tagId;
    private String tagName;
    private String dimension;
    private String scope;
    @JsonIgnore private Long creatorId;
    @JsonIgnore private String status;
    @JsonIgnore private Long mergedToTagId;
    @JsonIgnore private Instant createdAt;
    @JsonIgnore private Instant updatedAt;
}
