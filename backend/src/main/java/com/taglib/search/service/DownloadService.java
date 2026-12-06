package com.taglib.search.service;

import com.taglib.resource.service.FileStorageService;
import com.taglib.resource.service.FileStorageService.DownloadableFile;
import com.taglib.search.mapper.DownloadRecordMapper;
import com.taglib.search.mapper.ResourceStatMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 资源下载（SRS 5.3.0）。
 *
 * <p>权限校验不在这里重复实现：GET /api/resources/{id}/download 已由 LoginInterceptor 统一判断
 * “公开且 ACTIVE / 作者本人 / 管理员”，与详情接口共用同一套规则（SRS 6.1.0）。
 *
 * <p>文件本体读取按《联调约定》第 3 条交给 B 的 {@link FileStorageService}：
 * 本类不再自行解析磁盘路径，由 B 的 {@code loadForDownload(resourceId)} 负责
 * 查询最新 AVAILABLE 文件记录、路径安全校验与磁盘可读性校验。
 * 这样上传与下载共用同一套存储约定，避免两侧实现漂移。
 */
@Service
@RequiredArgsConstructor
public class DownloadService {

    private final ResourceStatMapper resourceStatMapper;
    private final DownloadRecordMapper downloadRecordMapper;
    private final FileStorageService fileStorageService;

    /**
     * 取得可下载文件，并在同一事务内累加下载量、写入下载明细。
     * 计数放在真正开始传输之前，避免大文件传输中断后统计丢失。
     *
     * @throws com.taglib.common.exception.BizException 文件记录不存在或磁盘文件缺失时抛 RESOURCE_NOT_FOUND
     */
    @Transactional
    public DownloadableFile prepare(Long userId, Long resourceId) {
        DownloadableFile file = fileStorageService.loadForDownload(resourceId);
        resourceStatMapper.incrementDownloadCount(resourceId);
        downloadRecordMapper.insertSuccess(resourceId, userId);
        return file;
    }

    /**
     * 在线预览取文件：只读取文件流，不累加下载量、不写下载明细（预览不计入下载统计）。
     * 可见性权限由 LoginInterceptor 按资源规则统一校验。
     */
    public DownloadableFile loadForPreview(Long resourceId) {
        return fileStorageService.loadForDownload(resourceId);
    }
}
