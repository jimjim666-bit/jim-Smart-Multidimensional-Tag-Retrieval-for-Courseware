package com.taglib.search.controller;

import com.taglib.resource.service.FileStorageService.DownloadableFile;
import com.taglib.search.service.DownloadService;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StreamUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.io.IOException;
import java.io.InputStream;

/**
 * 资源下载接口（SRS 5.3.0）：文件流 + Content-Disposition。
 *
 * <p>文件元数据与读取流来自 B 的 FileStorageService（联调约定第 3 条），
 * 本类只负责设置响应头并输出字节流。
 * 不返回 JSON，异常仍由 GlobalExceptionHandler 转成统一错误体
 * （此时响应头还没提交，浏览器能正确读到错误码）。
 */
@RestController
@RequestMapping("/api/resources")
@RequiredArgsConstructor
public class DownloadController {

    private final DownloadService downloadService;

    @GetMapping("/{id}/download")
    public void download(@PathVariable("id") Long resourceId,
                         HttpSession session,
                         HttpServletResponse response) throws IOException {
        Long userId = (Long) session.getAttribute("userId");
        DownloadableFile file = downloadService.prepare(userId, resourceId);

        // 中文文件名按 RFC 5987 编码，B 的 DownloadableFile 已提供 encodedFilename
        String contentType = (file.getMimeType() == null || file.getMimeType().isBlank())
                ? "application/octet-stream"
                : file.getMimeType();

        response.reset();
        response.setContentType(contentType);
        response.setContentLengthLong(file.getSizeBytes());
        response.setHeader("Content-Disposition",
                "attachment; filename*=UTF-8''" + file.getEncodedFilename());

        try (InputStream in = file.openStream()) {
            StreamUtils.copy(in, response.getOutputStream());
        }
        response.flushBuffer();
    }
}
