package com.taglib.resource;

import com.taglib.common.exception.BizException;
import com.taglib.resource.entity.FileObject;
import com.taglib.resource.entity.Resource;
import com.taglib.resource.mapper.FileObjectMapper;
import com.taglib.resource.mapper.ResourceMapper;
import com.taglib.resource.service.FileStorageService;
import com.taglib.resource.service.FileStorageService.StoredFile;
import com.taglib.resource.service.ResourceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ResourceServiceTest {

    @Mock
    private ResourceMapper resourceMapper;
    @Mock
    private FileObjectMapper fileObjectMapper;
    @Mock
    private FileStorageService fileStorageService;

    private ResourceService resourceService;

    @BeforeEach
    void setUp() {
        resourceService = new ResourceService(resourceMapper, fileObjectMapper, fileStorageService);
    }

    @Test
    void uploadTransitionsUploadingToActive() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "os.pdf", "application/pdf", "%PDF-1.7\n".getBytes(StandardCharsets.UTF_8));
        doAnswer(inv -> {
            Resource r = inv.getArgument(0);
            r.setResourceId(2001L);
            return 1;
        }).when(resourceMapper).insert(any(Resource.class));

        when(fileStorageService.store(file)).thenReturn(
                new StoredFile("uuid-1", "os.pdf", "202611/uuid-1", "pdf", "application/pdf", 9L, "abc123"));

        Map<String, Object> result = resourceService.upload(
                10L, file, "操作系统复习资料", "期末重点", "COURSEWARE", "PUBLIC");

        assertEquals("2001", result.get("resourceId"));
        assertEquals("ACTIVE", result.get("status"));
        assertEquals("PUBLIC", result.get("visibility"));
        assertEquals("uuid-1", result.get("fileId"));

        verify(fileObjectMapper).insert(any(FileObject.class));
        ArgumentCaptor<Resource> updateCaptor = ArgumentCaptor.forClass(Resource.class);
        verify(resourceMapper).updateById(updateCaptor.capture());
        assertEquals("ACTIVE", updateCaptor.getValue().getStatus());
    }

    @Test
    void uploadMarksFailedAndCleansFileOnStorageException() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "bad.pdf", "application/pdf", new byte[]{0x4D, 0x5A});
        doAnswer(inv -> {
            Resource r = inv.getArgument(0);
            r.setResourceId(2002L);
            return 1;
        }).when(resourceMapper).insert(any(Resource.class));

        when(fileStorageService.store(file))
                .thenThrow(new BizException("RESOURCE_EXTENSION_NOT_ALLOWED", "文件内容与扩展名不匹配"));

        BizException ex = assertThrows(BizException.class, () ->
                resourceService.upload(10L, file, "伪造文件", "", "EXAM", null));
        assertEquals("RESOURCE_EXTENSION_NOT_ALLOWED", ex.getCode());

        ArgumentCaptor<Resource> updateCaptor = ArgumentCaptor.forClass(Resource.class);
        verify(resourceMapper).updateById(updateCaptor.capture());
        assertEquals("FAILED", updateCaptor.getValue().getStatus());
        assertEquals(2002L, updateCaptor.getValue().getResourceId());
    }

    @Test
    void uploadCleansStoredFileWhenFileObjectInsertFails() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "os.pdf", "application/pdf", "%PDF-1.7\n".getBytes(StandardCharsets.UTF_8));
        doAnswer(inv -> {
            Resource r = inv.getArgument(0);
            r.setResourceId(2003L);
            return 1;
        }).when(resourceMapper).insert(any(Resource.class));

        when(fileStorageService.store(file)).thenReturn(
                new StoredFile("uuid-3", "os.pdf", "202611/uuid-3", "pdf", "application/pdf", 9L, "abc123"));
        when(fileObjectMapper.insert(any(FileObject.class))).thenThrow(new RuntimeException("DB error"));

        assertThrows(RuntimeException.class, () ->
                resourceService.upload(10L, file, "测试", "", "NOTE", "PRIVATE"));

        verify(fileStorageService).deleteQuietly("202611/uuid-3");
        ArgumentCaptor<Resource> updateCaptor = ArgumentCaptor.forClass(Resource.class);
        verify(resourceMapper).updateById(updateCaptor.capture());
        assertEquals("FAILED", updateCaptor.getValue().getStatus());
    }

    @Test
    void updateMetadataAndVisibilityAndLogicalDeleteCheckOwnership() {
        Resource existing = new Resource();
        existing.setResourceId(3001L);
        existing.setOwnerId(10L);
        existing.setTitle("原标题");
        existing.setDescription("原描述");
        existing.setMaterialType("NOTE");
        existing.setVisibility("PRIVATE");
        existing.setStatus("ACTIVE");
        when(resourceMapper.selectOne(any())).thenReturn(existing);

        BizException editForbidden = assertThrows(BizException.class, () ->
                resourceService.updateMetadata(99L, 3001L, "新标题", null, null, null));
        assertEquals("RESOURCE_FORBIDDEN", editForbidden.getCode());

        BizException visForbidden = assertThrows(BizException.class, () ->
                resourceService.updateVisibility(99L, 3001L, "PUBLIC"));
        assertEquals("RESOURCE_FORBIDDEN", visForbidden.getCode());

        BizException delForbidden = assertThrows(BizException.class, () ->
                resourceService.logicalDelete(99L, 3001L));
        assertEquals("RESOURCE_FORBIDDEN", delForbidden.getCode());

        Map<String, Object> updated = resourceService.updateMetadata(
                10L, 3001L, "新标题", "新描述", "EXAM", "PUBLIC");
        assertEquals("新标题", updated.get("title"));
        assertEquals("EXAM", updated.get("materialType"));
        assertEquals("PUBLIC", updated.get("visibility"));

        Map<String, Object> visUpdated = resourceService.updateVisibility(10L, 3001L, "PRIVATE");
        assertEquals("PRIVATE", visUpdated.get("visibility"));

        resourceService.logicalDelete(10L, 3001L);
        ArgumentCaptor<Resource> captor = ArgumentCaptor.forClass(Resource.class);
        verify(resourceMapper, times(3)).updateById(captor.capture());
        List<Resource> updates = captor.getAllValues();
        Resource deletedState = updates.get(updates.size() - 1);
        assertEquals("DELETED", deletedState.getStatus());
        assertNotNull(deletedState.getDeletedAt());
    }

    @Test
    void updateThrowsNotFoundWhenResourceMissing() {
        when(resourceMapper.selectOne(any())).thenReturn(null);
        BizException ex = assertThrows(BizException.class, () ->
                resourceService.updateMetadata(10L, 404L, "标题", null, null, null));
        assertEquals("RESOURCE_NOT_FOUND", ex.getCode());
    }
}
