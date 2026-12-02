package com.taglib.resource.service;

import com.taglib.common.exception.BizException;
import com.taglib.resource.entity.FileObject;
import com.taglib.resource.mapper.FileObjectMapper;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 本地文件存储服务：负责上传文件的大小/白名单/魔数/MIME 校验、SHA-256 计算、磁盘落盘，
 * 并向下载模块暴露安全的文件读取接口。
 */
@Slf4j
@Service
public class FileStorageService {

    public static final long MAX_FILE_SIZE = 100L * 1024 * 1024;
    public static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            "pdf", "doc", "docx", "ppt", "pptx", "xls", "xlsx", "txt", "zip", "jpg", "png", "mp4"
    );

    private static final Set<String> FORBIDDEN_MIME_TYPES = Set.of(
            "application/x-msdownload",
            "application/x-dosexec",
            "application/x-executable",
            "application/x-sharedlib",
            "application/x-sh",
            "application/x-csh",
            "application/x-bat",
            "text/x-shellscript",
            "application/vnd.microsoft.portable-executable"
    );

    private static final int HEADER_PROBE_SIZE = 4096;
    private static final int STREAM_BUFFER_SIZE = 8192;
    private static final int MAX_ORIGINAL_NAME_LENGTH = 255;
    private static final DateTimeFormatter UTC_MONTH_FORMATTER =
            DateTimeFormatter.ofPattern("yyyyMM").withZone(ZoneOffset.UTC);

    private final FileObjectMapper fileObjectMapper;
    private final Path uploadRoot;

    @Autowired
    public FileStorageService(FileObjectMapper fileObjectMapper,
                              @Value("${taglib.upload-dir:./data/upload/}") String uploadDir) {
        this.fileObjectMapper = fileObjectMapper;
        this.uploadRoot = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    /**
     * 校验上传文件并流式落盘至 {uploadDir}/{yyyyMM}/{fileId}，返回落盘元数据。
     */
    public StoredFile store(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() <= 0) {
            throw new BizException("PARAM_ERROR", "上传文件不能为空");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new BizException("RESOURCE_FILE_TOO_LARGE", "文件大小不能超过 100MB");
        }

        String originalName = sanitizeOriginalFilename(file.getOriginalFilename());
        String extension = extractExtension(originalName);
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new BizException("RESOURCE_EXTENSION_NOT_ALLOWED", "不支持的文件格式: " + extension);
        }

        String mimeType = normalizeMimeType(file.getContentType());
        validateMimeType(extension, mimeType);

        String fileId = UUID.randomUUID().toString();
        String monthDir = UTC_MONTH_FORMATTER.format(Instant.now());
        String storageKey = monthDir + "/" + fileId;
        Path targetPath = resolveSafePath(storageKey);

        byte[] headerBuffer = new byte[HEADER_PROBE_SIZE];
        int headerLength;
        long totalBytes = 0;
        MessageDigest sha256 = newSha256();

        try (InputStream in = file.getInputStream()) {
            headerLength = readUpTo(in, headerBuffer);
            if (headerLength <= 0) {
                throw new BizException("PARAM_ERROR", "上传文件不能为空");
            }
            if (!matchesMagicAndContent(extension, headerBuffer, headerLength)) {
                throw new BizException("RESOURCE_EXTENSION_NOT_ALLOWED", "文件内容与扩展名不匹配");
            }

            Files.createDirectories(targetPath.getParent());
            try (OutputStream out = Files.newOutputStream(targetPath)) {
                out.write(headerBuffer, 0, headerLength);
                sha256.update(headerBuffer, 0, headerLength);
                totalBytes += headerLength;

                byte[] buf = new byte[STREAM_BUFFER_SIZE];
                int read;
                while ((read = in.read(buf)) != -1) {
                    totalBytes += read;
                    if (totalBytes > MAX_FILE_SIZE) {
                        throw new BizException("RESOURCE_FILE_TOO_LARGE", "文件大小不能超过 100MB");
                    }
                    out.write(buf, 0, read);
                    sha256.update(buf, 0, read);
                }
            }
        } catch (BizException e) {
            deleteQuietly(storageKey);
            throw e;
        } catch (IOException e) {
            deleteQuietly(storageKey);
            log.error("文件写入失败: storageKey={}", storageKey, e);
            throw new BizException("SYSTEM_ERROR", "文件存储失败，请稍后重试");
        }

        String checksum = HexFormat.of().formatHex(sha256.digest());
        return new StoredFile(fileId, originalName, storageKey, extension, mimeType, totalBytes, checksum);
    }

    /**
     * 安全清理已写入磁盘的文件（用于上传异常回滚）。
     */
    public void deleteQuietly(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            return;
        }
        try {
            Path targetPath = resolveSafePath(storageKey);
            Files.deleteIfExists(targetPath);
        } catch (Exception e) {
            log.warn("清理临时/残留文件失败: storageKey={}", storageKey, e);
        }
    }

    /**
     * 供下载模块（D）调用：根据 resourceId 获取当前可用文件元数据及安全读取流。
     */
    public DownloadableFile loadForDownload(Long resourceId) {
        if (resourceId == null) {
            throw new BizException("PARAM_ERROR", "资源ID不能为空");
        }
        FileObject fileObject = fileObjectMapper.selectLatestAvailableByResourceId(resourceId);
        if (fileObject == null) {
            throw new BizException("RESOURCE_NOT_FOUND", "资源文件不存在");
        }
        Path filePath = resolveSafePath(fileObject.getStorageKey());
        if (!Files.exists(filePath) || !Files.isRegularFile(filePath) || !Files.isReadable(filePath)) {
            log.warn("磁盘文件缺失或不可读: resourceId={}, storageKey={}", resourceId, fileObject.getStorageKey());
            throw new BizException("RESOURCE_NOT_FOUND", "文件不存在或已丢失");
        }
        return new DownloadableFile(
                fileObject.getFileId(),
                fileObject.getResourceId(),
                fileObject.getOriginalName(),
                encodeFilename(fileObject.getOriginalName()),
                fileObject.getMimeType(),
                fileObject.getSizeBytes(),
                filePath
        );
    }

    /**
     * 按 RFC 5987 对文件名进行 UTF-8 URL 编码，供 Content-Disposition 响应头使用。
     */
    public static String encodeFilename(String originalName) {
        String safe = (originalName == null || originalName.isBlank()) ? "download" : originalName;
        return URLEncoder.encode(safe, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private Path resolveSafePath(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            throw new BizException("PARAM_ERROR", "非法文件路径");
        }
        Path resolved = uploadRoot.resolve(storageKey).normalize();
        if (!resolved.startsWith(uploadRoot) || resolved.equals(uploadRoot)) {
            throw new BizException("PARAM_ERROR", "非法文件路径");
        }
        return resolved;
    }

    private String sanitizeOriginalFilename(String rawName) {
        if (rawName == null) {
            throw new BizException("PARAM_ERROR", "文件名不能为空");
        }
        String normalized = rawName.replace('\\', '/');
        int lastSlash = normalized.lastIndexOf('/');
        String baseName = lastSlash >= 0 ? normalized.substring(lastSlash + 1) : normalized;
        baseName = baseName.trim();
        if (baseName.isEmpty() || ".".equals(baseName) || "..".equals(baseName)) {
            throw new BizException("PARAM_ERROR", "文件名不合法");
        }
        if (baseName.length() > MAX_ORIGINAL_NAME_LENGTH) {
            int dotIdx = baseName.lastIndexOf('.');
            if (dotIdx > 0) {
                String extPart = baseName.substring(dotIdx);
                int maxPrefix = MAX_ORIGINAL_NAME_LENGTH - extPart.length();
                if (maxPrefix > 0) {
                    baseName = baseName.substring(0, maxPrefix) + extPart;
                } else {
                    baseName = baseName.substring(0, MAX_ORIGINAL_NAME_LENGTH);
                }
            } else {
                baseName = baseName.substring(0, MAX_ORIGINAL_NAME_LENGTH);
            }
        }
        return baseName;
    }

    private String extractExtension(String filename) {
        int dotIdx = filename.lastIndexOf('.');
        if (dotIdx <= 0 || dotIdx == filename.length() - 1) {
            throw new BizException("RESOURCE_EXTENSION_NOT_ALLOWED", "文件缺少有效扩展名");
        }
        return filename.substring(dotIdx + 1).toLowerCase(Locale.ROOT);
    }

    private String normalizeMimeType(String contentType) {
        if (contentType == null) {
            return "";
        }
        int semicolon = contentType.indexOf(';');
        String base = semicolon >= 0 ? contentType.substring(0, semicolon) : contentType;
        return base.trim().toLowerCase(Locale.ROOT);
    }

    private void validateMimeType(String extension, String mimeType) {
        if (mimeType.isEmpty() || "application/octet-stream".equals(mimeType)) {
            return;
        }
        if (FORBIDDEN_MIME_TYPES.contains(mimeType)) {
            throw new BizException("RESOURCE_EXTENSION_NOT_ALLOWED", "不允许的可执行文件类型");
        }
        boolean valid = switch (extension) {
            case "pdf" -> "application/pdf".equals(mimeType);
            case "jpg" -> "image/jpeg".equals(mimeType) || "image/jpg".equals(mimeType) || "image/pjpeg".equals(mimeType);
            case "png" -> "image/png".equals(mimeType);
            case "mp4" -> "video/mp4".equals(mimeType);
            case "txt" -> mimeType.startsWith("text/");
            case "zip" -> "application/zip".equals(mimeType)
                    || "application/x-zip-compressed".equals(mimeType)
                    || "multipart/x-zip".equals(mimeType);
            case "doc" -> "application/msword".equals(mimeType);
            case "xls" -> "application/vnd.ms-excel".equals(mimeType);
            case "ppt" -> "application/vnd.ms-powerpoint".equals(mimeType);
            case "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document".equals(mimeType)
                    || "application/zip".equals(mimeType);
            case "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet".equals(mimeType)
                    || "application/zip".equals(mimeType);
            case "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation".equals(mimeType)
                    || "application/zip".equals(mimeType);
            default -> false;
        };
        if (!valid) {
            throw new BizException("RESOURCE_EXTENSION_NOT_ALLOWED", "文件 Content-Type 与扩展名不匹配");
        }
    }

    private boolean matchesMagicAndContent(String extension, byte[] buf, int len) {
        return switch (extension) {
            case "pdf" -> startsWith(buf, len, 0x25, 0x50, 0x44, 0x46, 0x2D); // %PDF-
            case "doc", "ppt", "xls" -> startsWith(buf, len, 0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1); // OLE2
            case "docx", "pptx", "xlsx", "zip" -> isZipHeader(buf, len);
            case "jpg" -> startsWith(buf, len, 0xFF, 0xD8, 0xFF);
            case "png" -> startsWith(buf, len, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A);
            case "mp4" -> len >= 8
                    && buf[4] == 0x66 && buf[5] == 0x74 && buf[6] == 0x79 && buf[7] == 0x70; // ftyp
            case "txt" -> isSafePlainText(buf, len);
            default -> false;
        };
    }

    private boolean isZipHeader(byte[] buf, int len) {
        return startsWith(buf, len, 0x50, 0x4B, 0x03, 0x04)
                || startsWith(buf, len, 0x50, 0x4B, 0x05, 0x06)
                || startsWith(buf, len, 0x50, 0x4B, 0x07, 0x08);
    }

    private boolean isSafePlainText(byte[] buf, int len) {
        if (startsWith(buf, len, 0x4D, 0x5A)                      // MZ (Windows PE/EXE)
                || startsWith(buf, len, 0x7F, 0x45, 0x4C, 0x46)   // ELF
                || startsWith(buf, len, 0xFE, 0xED, 0xFA, 0xCE)   // Mach-O 32 BE
                || startsWith(buf, len, 0xFE, 0xED, 0xFA, 0xCF)   // Mach-O 64 BE
                || startsWith(buf, len, 0xCE, 0xFA, 0xED, 0xFE)   // Mach-O 32 LE
                || startsWith(buf, len, 0xCF, 0xFA, 0xED, 0xFE)) { // Mach-O 64 LE
            return false;
        }
        for (int i = 0; i < len; i++) {
            if (buf[i] == 0x00) {
                return false;
            }
        }
        return true;
    }

    private boolean startsWith(byte[] buf, int len, int... signature) {
        if (len < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if ((buf[i] & 0xFF) != signature[i]) {
                return false;
            }
        }
        return true;
    }

    private int readUpTo(InputStream in, byte[] buffer) throws IOException {
        int offset = 0;
        while (offset < buffer.length) {
            int n = in.read(buffer, offset, buffer.length - offset);
            if (n == -1) {
                break;
            }
            offset += n;
        }
        return offset;
    }

    private MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }

    @Getter
    @AllArgsConstructor
    public static class StoredFile {
        private final String fileId;
        private final String originalName;
        private final String storageKey;
        private final String extension;
        private final String mimeType;
        private final long sizeBytes;
        private final String checksum;
    }

    @Getter
    @AllArgsConstructor
    public static class DownloadableFile {
        private final String fileId;
        private final Long resourceId;
        private final String originalName;
        private final String encodedFilename;
        private final String mimeType;
        private final long sizeBytes;
        private final Path filePath;

        public InputStream openStream() throws IOException {
            return Files.newInputStream(filePath);
        }
    }
}
