package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.constant.FileStorageType;
import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.exception.InvalidOperationException;
import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.entity.FileRecord;
import com.xiaozhanke.questforge.repository.FileRecordRepository;
import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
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
import java.net.MalformedURLException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

/**
 * 文件存储服务
 *
 * @author xiaozhanke
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class FileStorageService {

    private final FileRecordRepository fileRecordRepository;

    /**
     * 文件存储路径
     */
    @Getter
    private final Path fileStorageLocation = Paths.get("files").toAbsolutePath().normalize();

    @PostConstruct
    public void init() {
        try {
            Files.createDirectories(this.fileStorageLocation);
        } catch (Exception e) {
            throw new BusinessException("无法创建文件存储目录", e);
        }
    }

    /**
     * 存储文件
     *
     * @param file 文件
     * @return 文件记录ID
     */
    @Transactional(rollbackFor = Exception.class)
    public Long storeFile(MultipartFile file) {
        // 获取原始文件名
        String originalFilename = file.getOriginalFilename();
        // 校验文件名是否为空
        if (!StringUtils.hasText(originalFilename)) {
            throw new InvalidOperationException("文件上传失败：文件名不能为空");
        }

        // 清理文件名，防止路径遍历
        String cleanFileName = StringUtils.cleanPath(originalFilename);
        if (cleanFileName.contains("..")) {
            throw new InvalidOperationException("文件上传失败：文件名包含非法字符 " + cleanFileName);
        }

        // 获取文件后缀名 (不带点)
        String extension = StringUtils.getFilenameExtension(cleanFileName);

        // 生成存储文件名 (UUID + 后缀)
        String storedName = UUID.randomUUID().toString();
        if (StringUtils.hasText(extension)) {
            storedName += "." + extension;
        }

        // 目标存储路径
        Path targetLocation = this.fileStorageLocation.resolve(storedName);

        try {
            // 使用 DigestInputStream 一边读取流一边计算 MD5，避免重复读取流
            MessageDigest messageDigest = MessageDigest.getInstance("MD5");
            try (DigestInputStream digestInputStream = new DigestInputStream(file.getInputStream(), messageDigest)) {
                // 保存文件到本地
                Files.copy(digestInputStream, targetLocation, StandardCopyOption.REPLACE_EXISTING);
            }

            // 获取计算出的 MD5
            String fileMd5 = DigestUtils.md5DigestAsHex(messageDigest.digest());

            // 保存文件记录到数据库
            FileRecord fileRecord = new FileRecord();
            fileRecord.setOriginalName(cleanFileName);
            fileRecord.setStoredName(storedName);
            fileRecord.setRelativePath(fileStorageLocation.relativize(targetLocation).toString());
            fileRecord.setExtension(extension);
            fileRecord.setFileSize(file.getSize());
            fileRecord.setContentType(file.getContentType());
            fileRecord.setFileMd5(fileMd5);
            fileRecord.setStorageType(FileStorageType.LOCAL);
            FileRecord saved = fileRecordRepository.save(fileRecord);
            return saved.getId();
        } catch (IOException | NoSuchAlgorithmException e) {
            // 发生异常时，尝试删除已上传的文件，避免垃圾文件堆积
            try {
                Files.deleteIfExists(targetLocation);
            } catch (IOException deleteEx) {
                log.error("上传失败后清理文件失败: {}", targetLocation, deleteEx);
            }
            throw new BusinessException("无法存储文件 " + storedName, e);
        } catch (Exception e) {
            // 捕获其他可能的异常（如数据库保存失败），确保文件被清理
            try {
                Files.deleteIfExists(targetLocation);
            } catch (IOException deleteEx) {
                log.error("事务回滚清理文件失败: {}", targetLocation, deleteEx);
            }
            throw e;
        }
    }

    /**
     * 加载文件
     *
     * @param id 文件 ID
     * @return 文件资源
     */
    public ResponseEntity<Resource> loadFile(String id) {
        try {
            // 查询文件记录
            FileRecord fileRecord = getFileRecord(id);

            // 获取文件路径
            Path filePath = this.fileStorageLocation.resolve(fileRecord.getStoredName()).normalize();
            Resource resource = new UrlResource(filePath.toUri());

            // 检查文件是否存在
            if (!resource.exists()) {
                throw new BusinessException(String.format("文件 [%s] 不存在", filePath));
            }
            // 检查文件是否可读
            if (!resource.isReadable()) {
                throw new BusinessException(String.format("文件 [%s] 不可读", filePath));
            }

            // 获取内容类型
            String contentType = fileRecord.getContentType();
            if (contentType == null) {
                contentType = MediaType.APPLICATION_OCTET_STREAM_VALUE;
            }

            // 设置 Content-Disposition 头，处理文件名编码
            ContentDisposition contentDisposition = ContentDisposition.attachment()
                    .filename(fileRecord.getOriginalName(), StandardCharsets.UTF_8)
                    .build();

            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType(contentType))
                    .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition.toString())
                    .body(resource);
        } catch (NumberFormatException e) {
            throw new BusinessException("无效的文件ID: " + id);
        } catch (MalformedURLException e) {
            throw new ResourceNotFoundException("文件路径错误: " + id);
        }
    }

    /**
     * 获取文件记录
     *
     * @param id 文件 ID
     * @return 文件记录
     */
    @Transactional(readOnly = true)
    public FileRecord getFileRecord(String id) {
        try {
            Long fileId = Long.parseLong(id);
            return fileRecordRepository.findById(fileId)
                    .orElseThrow(() -> new ResourceNotFoundException("文件不存在: " + id));
        } catch (NumberFormatException e) {
            throw new BusinessException("无效的文件ID: " + id);
        }
    }

}
