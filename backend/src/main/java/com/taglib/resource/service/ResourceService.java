package com.taglib.resource.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.taglib.common.exception.BizException;
import com.taglib.resource.entity.FileObject;
import com.taglib.resource.entity.Resource;
import com.taglib.resource.mapper.FileObjectMapper;
import com.taglib.resource.mapper.ResourceMapper;
import com.taglib.resource.service.FileStorageService.StoredFile;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 资源元数据业务服务：负责资源上传、元数据编辑、逻辑删除与可见性切换。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ResourceService {

    public static final Set<String> ALLOWED_MATERIAL_TYPES =
            Set.of("COURSEWARE", "EXAM", "EXERCISE", "NOTE");
    public static final Set<String> ALLOWED_VISIBILITIES =
            Set.of("PUBLIC", "PRIVATE");

    private static final int MAX_TITLE_LENGTH = 120;
    private static final int MAX_DESCRIPTION_LENGTH = 2000;

    private final ResourceMapper resourceMapper;
    private final FileObjectMapper fileObjectMapper;
    private final FileStorageService fileStorageService;

    /**
     * 上传资源：先写入 UPLOADING 状态记录，文件落盘并写入 file_object 后置为 ACTIVE；
     * 中途失败则清理落盘文件并将资源状态置为 FAILED。
     */
    public Map<String, Object> upload(Long ownerId,
                                      MultipartFile file,
                                      String title,
                                      String description,
                                      String materialType,
                                      String visibility) {
        if (ownerId == null) {
            throw new BizException("UNAUTHORIZED", "未登录或登录已过期");
        }
        String cleanTitle = normalizeAndValidateTitle(title);
        String cleanDesc = normalizeAndValidateDescription(description == null ? "" : description);
        String cleanType = normalizeAndValidateMaterialType(materialType);
        String cleanVisibility = normalizeAndValidateVisibility(
                (visibility == null || visibility.isBlank()) ? "PRIVATE" : visibility);

        if (file == null || file.isEmpty() || file.getSize() <= 0) {
            throw new BizException("PARAM_ERROR", "上传文件不能为空");
        }

        Instant now = nowSeconds();
        Resource resource = new Resource();
        resource.setOwnerId(ownerId);
        resource.setTitle(cleanTitle);
        resource.setDescription(cleanDesc);
        resource.setMaterialType(cleanType);
        resource.setVisibility(cleanVisibility);
        resource.setStatus("UPLOADING");
        resource.setDownloadCount(0);
        resource.setLikeCount(0);
        resource.setDislikeCount(0);
        resource.setCreatedAt(now);
        resource.setUpdatedAt(now);
        resourceMapper.insert(resource);

        StoredFile stored = null;
        try {
            stored = fileStorageService.store(file);

            FileObject fileObject = new FileObject();
            fileObject.setFileId(stored.getFileId());
            fileObject.setResourceId(resource.getResourceId());
            fileObject.setOriginalName(stored.getOriginalName());
            fileObject.setStorageKey(stored.getStorageKey());
            fileObject.setExtension(stored.getExtension());
            fileObject.setMimeType(stored.getMimeType());
            fileObject.setSizeBytes(stored.getSizeBytes());
            fileObject.setChecksum(stored.getChecksum());
            fileObject.setScanStatus("PASSED");
            fileObject.setStorageStatus("AVAILABLE");
            fileObject.setCreatedAt(nowSeconds());
            fileObjectMapper.insert(fileObject);

            resource.setStatus("ACTIVE");
            resource.setUpdatedAt(nowSeconds());
            resourceMapper.updateById(resource);

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("resourceId", String.valueOf(resource.getResourceId()));
            data.put("title", resource.getTitle());
            data.put("description", resource.getDescription());
            data.put("materialType", resource.getMaterialType());
            data.put("visibility", resource.getVisibility());
            data.put("status", resource.getStatus());
            data.put("fileId", fileObject.getFileId());
            data.put("originalName", fileObject.getOriginalName());
            data.put("sizeBytes", fileObject.getSizeBytes());
            data.put("checksum", fileObject.getChecksum());
            data.put("createdAt", resource.getCreatedAt());
            return data;
        } catch (RuntimeException e) {
            if (stored != null) {
                fileStorageService.deleteQuietly(stored.getStorageKey());
            }
            markFailedQuietly(resource.getResourceId());
            throw e;
        }
    }

    /**
     * 编辑资源元数据（仅资源 owner 可操作，不可替换文件本身）。
     */
    public Map<String, Object> updateMetadata(Long currentUserId,
                                              Long resourceId,
                                              String title,
                                              String description,
                                              String materialType,
                                              String visibility) {
        if (currentUserId == null) {
            throw new BizException("UNAUTHORIZED", "未登录或登录已过期");
        }
        if (title == null && description == null && materialType == null && visibility == null) {
            throw new BizException("PARAM_ERROR", "至少提供一个需要修改的字段");
        }

        Resource resource = requireActiveNotDeletedOwner(currentUserId, resourceId, "无权修改该资源");

        if (title != null) {
            resource.setTitle(normalizeAndValidateTitle(title));
        }
        if (description != null) {
            resource.setDescription(normalizeAndValidateDescription(description));
        }
        if (materialType != null) {
            resource.setMaterialType(normalizeAndValidateMaterialType(materialType));
        }
        if (visibility != null) {
            resource.setVisibility(normalizeAndValidateVisibility(visibility));
        }
        resource.setUpdatedAt(nowSeconds());
        resourceMapper.updateById(resource);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("resourceId", String.valueOf(resource.getResourceId()));
        data.put("title", resource.getTitle());
        data.put("description", resource.getDescription());
        data.put("materialType", resource.getMaterialType());
        data.put("visibility", resource.getVisibility());
        data.put("status", resource.getStatus());
        data.put("updatedAt", resource.getUpdatedAt());
        return data;
    }

    /**
     * 逻辑删除资源（仅资源 owner 可操作，不物理删表记录与磁盘文件）。
     */
    public void logicalDelete(Long currentUserId, Long resourceId) {
        if (currentUserId == null) {
            throw new BizException("UNAUTHORIZED", "未登录或登录已过期");
        }
        Resource resource = requireActiveNotDeletedOwner(currentUserId, resourceId, "无权删除该资源");
        Instant now = nowSeconds();
        resource.setStatus("DELETED");
        resource.setDeletedAt(now);
        resource.setUpdatedAt(now);
        resourceMapper.updateById(resource);
    }

    /**
     * 切换资源可见性（PUBLIC / PRIVATE，仅资源 owner 可操作）。
     */
    public Map<String, Object> updateVisibility(Long currentUserId, Long resourceId, String visibility) {
        if (currentUserId == null) {
            throw new BizException("UNAUTHORIZED", "未登录或登录已过期");
        }
        String cleanVisibility = normalizeAndValidateVisibility(visibility);
        Resource resource = requireActiveNotDeletedOwner(currentUserId, resourceId, "无权修改该资源可见性");
        resource.setVisibility(cleanVisibility);
        resource.setUpdatedAt(nowSeconds());
        resourceMapper.updateById(resource);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("resourceId", String.valueOf(resource.getResourceId()));
        data.put("visibility", resource.getVisibility());
        data.put("updatedAt", resource.getUpdatedAt());
        return data;
    }

    private Resource requireActiveNotDeletedOwner(Long currentUserId, Long resourceId, String forbiddenMsg) {
        if (resourceId == null) {
            throw new BizException("PARAM_ERROR", "资源ID不能为空");
        }
        Resource resource = resourceMapper.selectOne(new LambdaQueryWrapper<Resource>()
                .eq(Resource::getResourceId, resourceId)
                .isNull(Resource::getDeletedAt));
        if (resource == null) {
            throw new BizException("RESOURCE_NOT_FOUND", "资源不存在");
        }
        if (!currentUserId.equals(resource.getOwnerId())) {
            throw new BizException("RESOURCE_FORBIDDEN", forbiddenMsg);
        }
        return resource;
    }

    private void markFailedQuietly(Long resourceId) {
        if (resourceId == null) {
            return;
        }
        try {
            Resource failed = new Resource();
            failed.setResourceId(resourceId);
            failed.setStatus("FAILED");
            failed.setUpdatedAt(nowSeconds());
            resourceMapper.updateById(failed);
        } catch (Exception ex) {
            log.error("更新资源失败状态异常: resourceId={}", resourceId, ex);
        }
    }

    private String normalizeAndValidateTitle(String title) {
        if (title == null) {
            throw new BizException("PARAM_ERROR", "资源标题不能为空");
        }
        String trimmed = title.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_TITLE_LENGTH) {
            throw new BizException("PARAM_ERROR", "资源标题长度需在 1~120 字符之间");
        }
        return trimmed;
    }

    private String normalizeAndValidateDescription(String description) {
        String trimmed = description.trim();
        if (trimmed.length() > MAX_DESCRIPTION_LENGTH) {
            throw new BizException("PARAM_ERROR", "资源描述不能超过 2000 字符");
        }
        return trimmed;
    }

    private String normalizeAndValidateMaterialType(String materialType) {
        if (materialType == null || materialType.isBlank()) {
            throw new BizException("PARAM_ERROR", "资料类型不能为空");
        }
        String upper = materialType.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_MATERIAL_TYPES.contains(upper)) {
            throw new BizException("PARAM_ERROR", "不支持的资料类型: " + materialType);
        }
        return upper;
    }

    private String normalizeAndValidateVisibility(String visibility) {
        if (visibility == null || visibility.isBlank()) {
            throw new BizException("PARAM_ERROR", "可见性不能为空");
        }
        String upper = visibility.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_VISIBILITIES.contains(upper)) {
            throw new BizException("PARAM_ERROR", "不支持的可见性取值: " + visibility);
        }
        return upper;
    }

    private Instant nowSeconds() {
        return Instant.now().truncatedTo(ChronoUnit.SECONDS);
    }
}
