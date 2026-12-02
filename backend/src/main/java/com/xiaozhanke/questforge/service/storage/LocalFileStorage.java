package com.xiaozhanke.questforge.service.storage;

import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.exception.InvalidOperationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.YearMonth;
import java.util.UUID;

/**
 * 基于本地磁盘分片目录的 FileStorage 实现（按 yyyy/MM/uuid.ext 组织）
 *
 * @author xiaozhanke
 */
@Slf4j
@Component
public class LocalFileStorage implements FileStorage {

    private final Path rootLocation;

    @Autowired
    public LocalFileStorage(@Value("${app.storage.local-dir:./files}") String localDir) {
        this(Paths.get(StringUtils.hasText(localDir) ? localDir : "./files"));
    }

    /**
     * 供单元测试或显式路径初始化使用的构造器
     *
     * @param rootLocation 存储根目录
     */
    public LocalFileStorage(Path rootLocation) {
        if (rootLocation == null) {
            throw new IllegalArgumentException("本地存储根目录不能为空");
        }
        this.rootLocation = rootLocation.toAbsolutePath().normalize();
        initRootDirectory();
    }

    private void initRootDirectory() {
        try {
            Files.createDirectories(this.rootLocation);
            log.info("本地文件存储目录初始化成功: [path={}]", this.rootLocation);
        } catch (IOException e) {
            log.error("无法创建本地文件存储目录: [path={}]", this.rootLocation, e);
            throw new BusinessException("无法创建文件存储目录", e);
        }
    }

    @Override
    public String put(InputStream inputStream, String originalFilename) {
        if (inputStream == null) {
            throw new InvalidOperationException("文件上传失败：文件流不能为空");
        }
        if (!StringUtils.hasText(originalFilename)) {
            throw new InvalidOperationException("文件上传失败：文件名不能为空");
        }
        if (originalFilename.contains("\0") || originalFilename.contains("..")) {
            throw new InvalidOperationException("文件上传失败：文件名包含非法字符 " + originalFilename);
        }
        String cleanFilename = StringUtils.cleanPath(originalFilename);
        String extension = extractSafeExtension(cleanFilename);

        YearMonth currentMonth = YearMonth.now();
        String fileName = UUID.randomUUID().toString();
        if (StringUtils.hasText(extension)) {
            fileName += "." + extension;
        }
        String storageKey = String.format("%04d/%02d/%s", currentMonth.getYear(), currentMonth.getMonthValue(), fileName);
        Path targetPath = resolveSafePath(storageKey);

        try {
            Path parent = targetPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.copy(inputStream, targetPath, StandardCopyOption.REPLACE_EXISTING);
            return storageKey;
        } catch (IOException e) {
            throw new BusinessException("无法存储文件: " + storageKey, e);
        }
    }

    @Override
    public Resource get(String storageKey) {
        Path targetPath = resolveSafePath(storageKey);
        try {
            return new UrlResource(targetPath.toUri());
        } catch (MalformedURLException e) {
            throw new BusinessException("文件路径解析错误: " + storageKey, e);
        }
    }

    @Override
    public void delete(String storageKey) {
        if (!StringUtils.hasText(storageKey)) {
            return;
        }
        Path targetPath = resolveSafePath(storageKey);
        try {
            Files.deleteIfExists(targetPath);
        } catch (IOException e) {
            log.warn("删除本地文件失败: [storageKey={}, path={}]", storageKey, targetPath, e);
        }
    }

    @Override
    public Path getRootLocation() {
        return this.rootLocation;
    }

    private String extractSafeExtension(String cleanFilename) {
        String extension = StringUtils.getFilenameExtension(cleanFilename);
        if (!StringUtils.hasText(extension)) {
            return "";
        }
        if (!extension.matches("^[a-zA-Z0-9]{1,20}$")) {
            throw new InvalidOperationException("文件上传失败：非法文件扩展名 " + extension);
        }
        return extension;
    }

    private Path resolveSafePath(String storageKey) {
        if (!StringUtils.hasText(storageKey) || storageKey.contains("\0")) {
            throw new InvalidOperationException("非法文件路径：路径不能为空或包含空字符");
        }
        String normalizedInput = storageKey.replace('\\', '/').trim();
        if (normalizedInput.startsWith("/") || normalizedInput.contains(":")) {
            throw new InvalidOperationException("非法文件路径：禁止使用绝对路径或盘符路径");
        }
        for (String segment : normalizedInput.split("/")) {
            if ("..".equals(segment)) {
                throw new InvalidOperationException("非法文件路径：禁止路径穿越访问");
            }
        }
        Path resolved = this.rootLocation.resolve(normalizedInput).normalize();
        if (!resolved.startsWith(this.rootLocation) || resolved.equals(this.rootLocation)) {
            throw new InvalidOperationException("非法文件路径：目标路径超出存储根目录");
        }
        return resolved;
    }

}
