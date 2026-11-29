package com.taglib.resource;

import com.taglib.common.exception.BizException;
import com.taglib.resource.entity.FileObject;
import com.taglib.resource.mapper.FileObjectMapper;
import com.taglib.resource.service.FileStorageService;
import com.taglib.resource.service.FileStorageService.DownloadableFile;
import com.taglib.resource.service.FileStorageService.StoredFile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FileStorageServiceTest {

    @Mock
    private FileObjectMapper fileObjectMapper;

    @TempDir
    Path tempDir;

    private FileStorageService fileStorageService;

    @BeforeEach
    void setUp() {
        fileStorageService = new FileStorageService(fileObjectMapper, tempDir.toString());
    }

    @Test
    void storePdfSuccessAndComputeSha256() throws Exception {
        byte[] pdfBytes = "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile(
                "file", "../../操作系统期末试卷.pdf", "application/pdf", pdfBytes);

        StoredFile stored = fileStorageService.store(file);

        assertEquals("操作系统期末试卷.pdf", stored.getOriginalName());
        assertEquals("pdf", stored.getExtension());
        assertEquals("application/pdf", stored.getMimeType());
        assertEquals(pdfBytes.length, stored.getSizeBytes());

        String expectedSha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pdfBytes));
        assertEquals(expectedSha, stored.getChecksum());

        Path savedFile = tempDir.resolve(stored.getStorageKey());
        assertTrue(Files.exists(savedFile));
        assertArrayEquals(pdfBytes, Files.readAllBytes(savedFile));
    }

    @Test
    void storePngAndZipAndTxtSuccess() {
        byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00};
        StoredFile png = fileStorageService.store(
                new MockMultipartFile("file", "diagram.PNG", "image/png", pngBytes));
        assertEquals("png", png.getExtension());

        byte[] zipBytes = new byte[]{0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00};
        StoredFile zip = fileStorageService.store(
                new MockMultipartFile("file", "notes.zip", "application/zip", zipBytes));
        assertEquals("zip", zip.getExtension());

        byte[] txtBytes = "操作系统复习笔记\n第1章 进程管理\n".getBytes(StandardCharsets.UTF_8);
        StoredFile txt = fileStorageService.store(
                new MockMultipartFile("file", "notes.txt", "text/plain", txtBytes));
        assertEquals("txt", txt.getExtension());
    }

    @Test
    void storeRejectsFileOver100Mb() {
        MultipartFile oversized = mock(MultipartFile.class);
        when(oversized.isEmpty()).thenReturn(false);
        when(oversized.getSize()).thenReturn(FileStorageService.MAX_FILE_SIZE + 1);

        BizException ex = assertThrows(BizException.class, () -> fileStorageService.store(oversized));
        assertEquals("RESOURCE_FILE_TOO_LARGE", ex.getCode());
    }

    @Test
    void storeRejectsDisallowedExtension() {
        MockMultipartFile exe = new MockMultipartFile(
                "file", "malware.exe", "application/x-msdownload", new byte[]{0x4D, 0x5A, 0x01, 0x02});

        BizException ex = assertThrows(BizException.class, () -> fileStorageService.store(exe));
        assertEquals("RESOURCE_EXTENSION_NOT_ALLOWED", ex.getCode());
    }

    @Test
    void storeRejectsSpoofedExecutableRenamedToPdfOrTxt() {
        byte[] mzHeader = new byte[]{0x4D, 0x5A, (byte) 0x90, 0x00, 0x03, 0x00};

        MockMultipartFile fakePdf = new MockMultipartFile(
                "file", "fake.pdf", "application/pdf", mzHeader);
        BizException pdfEx = assertThrows(BizException.class, () -> fileStorageService.store(fakePdf));
        assertEquals("RESOURCE_EXTENSION_NOT_ALLOWED", pdfEx.getCode());

        MockMultipartFile fakeTxt = new MockMultipartFile(
                "file", "fake.txt", "text/plain", mzHeader);
        BizException txtEx = assertThrows(BizException.class, () -> fileStorageService.store(fakeTxt));
        assertEquals("RESOURCE_EXTENSION_NOT_ALLOWED", txtEx.getCode());
    }

    @Test
    void storeRejectsMismatchedContentType() {
        byte[] pdfBytes = "%PDF-1.7\ncontent".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile wrongMime = new MockMultipartFile(
                "file", "test.pdf", "image/png", pdfBytes);

        BizException ex = assertThrows(BizException.class, () -> fileStorageService.store(wrongMime));
        assertEquals("RESOURCE_EXTENSION_NOT_ALLOWED", ex.getCode());
    }

    @Test
    void loadForDownloadReadsFileStreamAndEncodesChineseFilename() throws Exception {
        byte[] pdfBytes = "%PDF-1.4\nhello taglib\n".getBytes(StandardCharsets.UTF_8);
        StoredFile stored = fileStorageService.store(
                new MockMultipartFile("file", "2024 操作系统试卷.pdf", "application/pdf", pdfBytes));

        FileObject dbObj = new FileObject();
        dbObj.setFileId(stored.getFileId());
        dbObj.setResourceId(101L);
        dbObj.setOriginalName(stored.getOriginalName());
        dbObj.setStorageKey(stored.getStorageKey());
        dbObj.setMimeType(stored.getMimeType());
        dbObj.setSizeBytes(stored.getSizeBytes());
        dbObj.setStorageStatus("AVAILABLE");
        when(fileObjectMapper.selectLatestAvailableByResourceId(101L)).thenReturn(dbObj);

        DownloadableFile downloadable = fileStorageService.loadForDownload(101L);
        assertEquals("2024 操作系统试卷.pdf", downloadable.getOriginalName());
        assertFalse(downloadable.getEncodedFilename().contains("+"));
        assertTrue(downloadable.getEncodedFilename().contains("%20"));

        try (InputStream in = downloadable.openStream()) {
            assertArrayEquals(pdfBytes, in.readAllBytes());
        }
    }

    @Test
    void loadForDownloadThrowsNotFoundWhenMissing() {
        when(fileObjectMapper.selectLatestAvailableByResourceId(999L)).thenReturn(null);
        BizException ex = assertThrows(BizException.class, () -> fileStorageService.loadForDownload(999L));
        assertEquals("RESOURCE_NOT_FOUND", ex.getCode());
    }
}
