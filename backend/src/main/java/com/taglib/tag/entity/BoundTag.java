package com.taglib.tag.entity;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;

public record BoundTag(
        @JsonSerialize(using = ToStringSerializer.class) Long tagId,
        String tagName,
        String status
) {}
