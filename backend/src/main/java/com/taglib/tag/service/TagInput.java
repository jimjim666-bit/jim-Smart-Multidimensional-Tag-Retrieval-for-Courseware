package com.taglib.tag.service;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.taglib.common.exception.BizException;
import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class TagInput {
    private TagInput() {}

    public enum Dimension {
        COURSE, EXAM, MATERIAL, YEAR, OTHER;

        @JsonCreator
        public static Dimension parse(String value) {
            return valueOf(value);
        }
    }

    public enum Scope {
        PUBLIC, PRIVATE;

        @JsonCreator
        public static Scope parse(String value) {
            return valueOf(value);
        }
    }

    public record Create(String tagName, Dimension dimension, Scope scope) {
        public Create {
            if (tagName == null || dimension == null || scope == null) {
                throw invalid("名称、维度和作用域均为必填项");
            }
            tagName = Normalizer.normalize(tagName, Normalizer.Form.NFKC)
                    .replaceAll("(?U)\\s+", " ").strip();
            int length = tagName.codePointCount(0, tagName.length());
            if (length < 1 || length > 50) {
                throw invalid("标签名称应为 1～50 个字符");
            }
        }
    }

    public record Selection(List<String> tagIds) {
        public Set<Long> ids(boolean allowEmpty) {
            if (tagIds == null || (!allowEmpty && tagIds.isEmpty())) {
                throw invalid("请提供要绑定的标签编号");
            }
            Set<Long> ids = new LinkedHashSet<>();
            for (String value : tagIds) {
                ids.add(id(value));
            }
            return ids;
        }
    }

    public static long id(String value) {
        try {
            long parsed = Long.parseLong(value);
            if (parsed > 0) return parsed;
        } catch (NumberFormatException ignored) {
            // 非整数、缺失和溢出使用同一业务提示。
        }
        throw invalid("编号必须为有效的正整数");
    }

    private static BizException invalid(String message) {
        return new BizException("PARAM_ERROR", message);
    }
}
