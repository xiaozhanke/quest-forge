package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.enums.FileStorageType;
import com.xiaozhanke.questforge.enums.FileBizType;
import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.exception.InvalidOperationException;
import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.entity.FileRecord;
import com.xiaozhanke.questforge.repository.FileRecordRepository;
import com.xiaozhanke.questforge.service.storage.FileStorage;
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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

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
     * 存储上传文件（默认业务用途为试卷原文件）
     *
     * @param file 文件
     * @return 文件记录 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public Long storeFile(MultipartFile file) {
        return storeFile(file, FileBizType.PAPER_SOURCE);
    }

    /**
     * 存储上传文件并指定业务用途
     *
     * @param file    文件
     * @param bizType 业务用途分类
     * @return 文件记录 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public Long storeFile(MultipartFile file, FileBizType bizType) {
        String originalFilename = file.getOriginalFilename();
        long fileSize = file.getSize();
        String fileContentType = file.getContentType();
        log.info("开始处理文件上传: [filename={}, size={} bytes, contentType={}, bizType={}]",
                originalFilename, fileSize, fileContentType, bizType);

        try (InputStream inputStream = file.getInputStream()) {
            return storeStream(inputStream, originalFilename, fileSize, fileContentType, bizType);
        } catch (InvalidOperationException e) {
            throw e;
        } catch (IOException e) {
            log.error("读取上传文件流失败: [filename={}]", originalFilename, e);
            throw new BusinessException("无法存储文件", e);
        }
    }

    /**
     * 存储字节数组文件（用于解压 Doc Worker ZIP 图片等内部场景）
     *
     * @param content          字节内容
     * @param originalFilename 原始文件名
     * @param contentType      MIME 类型
     * @param bizType          业务用途分类
     * @return 文件记录 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public Long storeBytes(byte[] content, String originalFilename, String contentType, FileBizType bizType) {
        if (content == null) {
            throw new InvalidOperationException("文件存储失败：文件内容不能为空");
        }
        try (InputStream inputStream = new ByteArrayInputStream(content)) {
            return storeStream(inputStream, originalFilename, content.length, contentType, bizType);
        } catch (InvalidOperationException e) {
            throw e;
        } catch (IOException e) {
            log.error("写入字节文件流失败: [filename={}]", originalFilename, e);
            throw new BusinessException("无法存储文件", e);
        }
    }

    /**
     * 校验文件名安全性后流式写入本地存储，单次遍历同步计算 MD5/SHA-256 并持久化文件记录；
     * 若写库或中间环节异常，主动删除已落盘物理文件以防产生孤儿文件。
     */
    private Long storeStream(InputStream sourceStream,
                             String originalFilename,
                             long fileSize,
                             String contentType,
                             FileBizType bizType) {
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
            // 单次流式读取同时计算 MD5 与 SHA-256，避免重复缓冲大文件
            MessageDigest md5Digest = MessageDigest.getInstance("MD5");
            MessageDigest sha256Digest = MessageDigest.getInstance("SHA-256");
            try (DigestInputStream md5Stream = new DigestInputStream(sourceStream, md5Digest);
                 DigestInputStream sha256Stream = new DigestInputStream(md5Stream, sha256Digest)) {
                relativePath = fileStorage.put(sha256Stream, cleanFileName);
            }

            String fileMd5 = DigestUtils.md5DigestAsHex(md5Digest.digest());
            String sha256 = HexFormat.of().formatHex(sha256Digest.digest());
            String storedName = extractFileName(relativePath);
            long duration = System.currentTimeMillis() - startTime;

            FileRecord fileRecord = new FileRecord();
            fileRecord.setOriginalName(cleanFileName);
            fileRecord.setStoredName(storedName);
            fileRecord.setRelativePath(relativePath);
            fileRecord.setStorageKey(relativePath);
            fileRecord.setExtension(extension);
            fileRecord.setFileSize(fileSize);
            fileRecord.setContentType(contentType);
            fileRecord.setFileMd5(fileMd5);
            fileRecord.setSha256(sha256);
            fileRecord.setStorageType(FileStorageType.LOCAL);
            fileRecord.setBizType(bizType != null ? bizType : FileBizType.PAPER_SOURCE);
            FileRecord saved = fileRecordRepository.save(fileRecord);
            log.info("文件存储成功: [id={}, storedName={}, storageKey={}, bizType={}, duration={}ms]",
                    saved.getId(), storedName, relativePath, fileRecord.getBizType(), duration);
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
        String storageKey = resolveStorageKey(fileRecord);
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
     * 获取文件资源用于内部读取（如向 Doc Worker 提交文件流）
     *
     * @param fileRecord 文件记录
     * @return 文件资源
     */
    public Resource getFileResource(FileRecord fileRecord) {
        return fileStorage.get(resolveStorageKey(fileRecord));
    }

    private String resolveStorageKey(FileRecord fileRecord) {
        if (StringUtils.hasText(fileRecord.getStorageKey())) {
            return fileRecord.getStorageKey();
        }
        return StringUtils.hasText(fileRecord.getRelativePath())
                ? fileRecord.getRelativePath()
                : fileRecord.getStoredName();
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
