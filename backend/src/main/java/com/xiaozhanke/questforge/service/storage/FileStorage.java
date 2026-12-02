package com.xiaozhanke.questforge.service.storage;

import org.springframework.core.io.Resource;

import java.io.InputStream;
import java.nio.file.Path;

/**
 * 统一文件存储抽象接口
 *
 * @author xiaozhanke
 */
public interface FileStorage {

    /**
     * 写入文件流并返回相对根目录的存储路径键
     *
     * @param inputStream      文件输入流
     * @param originalFilename 原始文件名（用于提取扩展名）
     * @return 相对根目录的存储路径键（如 2026/11/uuid.pdf）
     */
    String put(InputStream inputStream, String originalFilename);

    /**
     * 根据存储路径键读取文件资源
     *
     * @param storageKey 相对根目录的存储路径键
     * @return 文件资源
     */
    Resource get(String storageKey);

    /**
     * 根据存储路径键删除文件
     *
     * @param storageKey 相对根目录的存储路径键
     */
    void delete(String storageKey);

    /**
     * 获取本地存储根目录路径
     *
     * @return 根目录绝对路径
     */
    Path getRootLocation();

}
