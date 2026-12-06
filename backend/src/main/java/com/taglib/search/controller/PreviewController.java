package com.taglib.search.controller;

import com.taglib.resource.service.FileStorageService.DownloadableFile;
import com.taglib.search.service.DownloadService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.util.StreamUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Set;

/**
 * 资源在线预览（SRS 5.3.0 的内联展示补充）。
 *
 * <p>与下载接口的区别：预览只读取文件流，不累加下载量、不写下载明细；
 * 浏览器可原生内联渲染的类型（PDF / 图片 / mp4 / 文本）返回 {@code inline}，
 * 其余类型回落为附件下载。可见性权限由 LoginInterceptor 统一校验。</p>
 */
@RestController
@RequestMapping("/api/resources")
@RequiredArgsConstructor
public class PreviewController {

    private static final Set<String> PREVIEW_EXTENSIONS = Set.of("pdf", "jpg", "jpeg", "png", "mp4", "txt");
    private static final Set<String> PREVIEW_MIME_TYPES = Set.of(
            "application/pdf", "image/jpeg", "image/png", "video/mp4", "text/plain");

    private static String contentTypeByExtension(String ext) {
        switch (ext) {
            case "pdf": return "application/pdf";
            case "jpg": case "jpeg": return "image/jpeg";
            case "png": return "image/png";
            case "mp4": return "video/mp4";
            case "txt": return "text/plain;charset=UTF-8";
            default: return MediaType.APPLICATION_OCTET_STREAM_VALUE;
        }
    }

    private final DownloadService downloadService;

    @GetMapping("/{id}/preview")
    public void preview(@PathVariable("id") Long resourceId,
                        HttpServletResponse response) throws IOException {
        DownloadableFile file = downloadService.loadForPreview(resourceId);

        String mime = file.getMimeType();
        String ext = extensionOf(file.getOriginalName());
        boolean previewable = PREVIEW_MIME_TYPES.contains(normalize(mime))
                || PREVIEW_EXTENSIONS.contains(ext);

        response.reset();
        // 存储 MIME 可能兜底为 octet-stream；可内联类型按扩展名补齐 Content-Type，避免 <img>/<video>/<iframe> 不识别
        String resolvedMime = (blank(mime) || MediaType.APPLICATION_OCTET_STREAM_VALUE.equalsIgnoreCase(mime))
                ? contentTypeByExtension(ext) : mime;
        response.setContentType(resolvedMime);
        response.setContentLengthLong(file.getSizeBytes());
        String disposition = previewable ? "inline" : "attachment";
        response.setHeader("Content-Disposition",
                disposition + "; filename*=UTF-8''" + file.getEncodedFilename());

        try (InputStream in = file.openStream()) {
            StreamUtils.copy(in, response.getOutputStream());
        }
        response.flushBuffer();
    }

    private static String extensionOf(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String normalize(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
