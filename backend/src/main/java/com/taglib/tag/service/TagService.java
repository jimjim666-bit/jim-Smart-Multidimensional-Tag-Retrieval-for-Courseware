package com.taglib.tag.service;

import com.taglib.common.exception.BizException;
import com.taglib.tag.entity.BoundTag;
import com.taglib.tag.entity.ResourceTag;
import com.taglib.tag.entity.Tag;
import com.taglib.tag.mapper.ResourceTagMapper;
import com.taglib.tag.mapper.TagMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class TagService {
    private final TagMapper tags;
    private final ResourceTagMapper bindings;

    // 单实例部署。所有新增入口共用此方法，insert 自动提交后才释放容量锁。
    public synchronized String create(long userId, TagInput.Create input) {
        if (tags.selectCount(null) >= 5000) {
            throw new BizException("TAG_INVALID", "标签总数已达 5000");
        }
        Tag tag = new Tag();
        tag.setTagName(input.tagName());
        tag.setDimension(input.dimension().name());
        tag.setScope(input.scope().name());
        tag.setCreatorId(input.scope() == TagInput.Scope.PUBLIC ? 0L : userId);
        tag.setStatus("ACTIVE");
        try {
            tags.insert(tag);
        } catch (DuplicateKeyException e) {
            throw new BizException("TAG_INVALID", "该维度下已存在同名标签");
        }
        return tag.getTagId().toString();
    }

    public List<Tag> visible(long userId) {
        return tags.visible(userId);
    }

    @Transactional(readOnly = true)
    public List<BoundTag> bound(long userId, long resourceId) {
        requireOwned(bindings.findOwned(resourceId, userId));
        return bindings.listBound(resourceId, userId);
    }

    public enum Mode { APPEND, REPLACE }

    @Transactional
    public void save(long userId, long resourceId, Set<Long> selected, Mode mode) {
        lockOwned(userId, resourceId);
        Set<Long> current = bindings.current(resourceId);
        Set<Long> target = new HashSet<>(selected);
        if (mode == Mode.APPEND) target.addAll(current);
        if (target.size() > 20) {
            throw new BizException("TAG_INVALID", "每份资源最多绑定 20 个标签");
        }
        Set<Long> additions = new HashSet<>(target);
        additions.removeAll(current);
        // 在替换时可以保留历史关联，只有新增的关系需要标签仍可使用。
        Set<Long> toValidate = mode == Mode.APPEND ? selected : additions;
        if (!toValidate.isEmpty() && tags.lockSelectable(userId, toValidate).size() != toValidate.size()) {
            throw new BizException("TAG_INVALID", "标签不存在、未启用或无权使用");
        }
        for (long id : current) {
            if (!target.contains(id)) bindings.remove(resourceId, id);
        }
        if (!additions.isEmpty()) {
            bindings.insertAll(additions.stream().map(id -> new ResourceTag(resourceId, id)).toList());
        }
    }

    @Transactional
    public void remove(long userId, long resourceId, long tagId) {
        lockOwned(userId, resourceId);
        bindings.remove(resourceId, tagId);
    }

    private void lockOwned(long userId, long resourceId) {
        requireOwned(bindings.lockOwned(resourceId, userId));
    }

    private void requireOwned(Long resourceId) {
        if (resourceId == null) {
            throw new BizException("RESOURCE_FORBIDDEN", "资源不存在或无权修改");
        }
    }
}
