package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.constant.FileStorageType;
import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.exception.InvalidOperationException;
import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.entity.FileRecord;
import com.xiaozhanke.questforge.repository.FileRecordRepository;
import com.xiaozhanke.questforge.storage.FileStorage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.DigestUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * 文件存储服务
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileStorageService {

    private final FileRecordRepository fileRecordRepository;
    private final FileStorage fileStorage;

    /**
     * 获取本地文件存储根目录
     *
     * @return 存储根目录路径
     */
    public Path getFileStorageLocation() {
        return fileStorage.getRootLocation();
    }

    /**
     * 存储文件
     *
     * @param file 文件
     * @return 文件记录 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public Long storeFile(MultipartFile file) {
        String originalFilename = file.getOriginalFilename();
        long fileSize = file.getSize();
        String fileContentType = file.getContentType();
        log.info("开始处理文件上传: [filename={}, size={} bytes, fileContentType={}]",
                originalFilename, fileSize, fileContentType);

        if (!StringUtils.hasText(originalFilename)) {
            throw new InvalidOperationException("文件上传失败：文件名不能为空");
        }

        String cleanFileName = StringUtils.cleanPath(originalFilename);
        if (cleanFileName.contains("..")) {
            log.warn("文件上传检测到非法路径: [filename={}]", cleanFileName);
            throw new InvalidOperationException("文件上传失败：文件名包含非法字符 " + cleanFileName);
        }

        String extension = StringUtils.getFilenameExtension(cleanFileName);
        String relativePath = null;

        try {
            long startTime = System.currentTimeMillis();
            // 一边写入存储抽象一边计算 MD5，避免重复读取流
            MessageDigest messageDigest = MessageDigest.getInstance("MD5");
            try (DigestInputStream digestInputStream = new DigestInputStream(file.getInputStream(), messageDigest)) {
                relativePath = fileStorage.put(digestInputStream, cleanFileName);
            }

            String fileMd5 = DigestUtils.md5DigestAsHex(messageDigest.digest());
            String storedName = extractFileName(relativePath);
            long duration = System.currentTimeMillis() - startTime;

            FileRecord fileRecord = new FileRecord();
            fileRecord.setOriginalName(cleanFileName);
            fileRecord.setStoredName(storedName);
            fileRecord.setRelativePath(relativePath);
            fileRecord.setExtension(extension);
            fileRecord.setFileSize(fileSize);
            fileRecord.setContentType(fileContentType);
            fileRecord.setFileMd5(fileMd5);
            fileRecord.setStorageType(FileStorageType.LOCAL);
            FileRecord saved = fileRecordRepository.save(fileRecord);
            log.info("文件上传成功: [id={}, storedName={}, relativePath={}, md5={}, duration={}ms]",
                    saved.getId(), storedName, relativePath, fileMd5, duration);
            return saved.getId();
        } catch (InvalidOperationException e) {
            cleanupStoredFile(relativePath);
            throw e;
        } catch (IOException | NoSuchAlgorithmException e) {
            log.error("文件存储IO异常，正在回滚清理: [relativePath={}]", relativePath, e);
            cleanupStoredFile(relativePath);
            throw new BusinessException("无法存储文件", e);
        } catch (Exception e) {
            log.error("文件记录保存失败，正在回滚清理: [relativePath={}]", relativePath, e);
            cleanupStoredFile(relativePath);
            throw new BusinessException("无法存储文件", e);
        }
    }

    private void cleanupStoredFile(String relativePath) {
        if (StringUtils.hasText(relativePath)) {
            fileStorage.delete(relativePath);
        }
    }

    private String extractFileName(String relativePath) {
        String filename = StringUtils.getFilename(relativePath);
        return StringUtils.hasText(filename) ? filename : relativePath;
    }

    /**
     * 加载文件
     *
     * @param id 文件 ID
     * @return 文件资源
     */
    public ResponseEntity<Resource> loadFile(Long id) {
        FileRecord fileRecord = getFileRecord(id);
        String storageKey = StringUtils.hasText(fileRecord.getRelativePath())
                ? fileRecord.getRelativePath()
                : fileRecord.getStoredName();
        Resource resource = fileStorage.get(storageKey);

        if (!resource.exists()) {
            log.warn("文件资源丢失: [id={}, storageKey={}]", id, storageKey);
            throw new BusinessException("文件资源丢失");
        }
        if (!resource.isReadable()) {
            log.warn("文件不可读: [id={}, storageKey={}]", id, storageKey);
            throw new BusinessException("文件资源不可读");
        }

        String contentType = fileRecord.getContentType();
        if (contentType == null) {
            contentType = MediaType.APPLICATION_OCTET_STREAM_VALUE;
        }

        ContentDisposition contentDisposition = ContentDisposition.attachment()
                .filename(fileRecord.getOriginalName(), StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(contentType))
                .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition.toString())
                .body(resource);
    }

    /**
     * 获取文件记录
     *
     * @param id 文件 ID
     * @return 文件记录
     */
    @Transactional(readOnly = true)
    public FileRecord getFileRecord(Long id) {
        return fileRecordRepository.findById(id)
                .orElseThrow(() -> {
                    log.warn("查询文件记录失败，ID 不存在: [id={}]", id);
                    return new ResourceNotFoundException("文件不存在或已被移除");
                });
    }

}
