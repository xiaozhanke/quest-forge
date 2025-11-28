package com.xiaozhanke.questforge.constant;

import lombok.Getter;

/**
 * 文件存储类型枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum FileStorageType {

    /**
     * 本地存储
     */
    LOCAL("LOCAL", "本地存储"),

    /**
     * MinIO 对象存储
     */
    MINIO("MINIO", "MinIO对象存储"),

    /**
     * 阿里云 OSS
     */
    ALIYUN_OSS("ALIYUN_OSS", "阿里云OSS"),

    /**
     * Amazon S3
     */
    S3("S3", "Amazon S3");

    private final String code;
    private final String description;

    FileStorageType(String code, String description) {
        this.code = code;
        this.description = description;
    }

}
