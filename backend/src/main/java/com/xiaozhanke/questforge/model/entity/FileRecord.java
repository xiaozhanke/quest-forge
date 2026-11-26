package com.xiaozhanke.questforge.model.entity;

import com.xiaozhanke.questforge.constant.FileStorageType;
import com.xiaozhanke.questforge.constant.enums.FileBizType;
import com.xiaozhanke.questforge.model.base.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.Comment;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

/**
 * 文件记录实体类
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@ToString(callSuper = true)
@Entity
@SQLDelete(sql = "UPDATE file_record SET deleted = 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted = 0")
@Table(
        name = "file_record",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_file_stored_name", columnNames = "stored_name")
        }
)
@Comment("文件记录表")
public class FileRecord extends BaseEntity {

    /**
     * 原始文件名
     */
    @Comment("原始文件名")
    @Column(nullable = false, length = 512)
    private String originalName;

    /**
     * 存储文件名
     */
    @Comment("存储文件名")
    @Column(nullable = false)
    private String storedName;


    /**
     * 文件相对路径
     */
    @Comment("文件相对路径")
    @Column(nullable = false, length = 1024)
    private String relativePath;

    /**
     * 文件扩展名
     */
    @Comment("文件扩展名")
    @Column(length = 20)
    private String extension;

    /**
     * 内容类型 (MIME Type)
     */
    @Comment("内容类型")
    @Column(length = 100)
    private String contentType;

    /**
     * 文件大小（字节）
     */
    @Comment("文件大小（字节）")
    @Column(nullable = false)
    private Long fileSize;

    /**
     * 文件摘要 (MD5)
     * 用于文件去重
     */
    @Comment("文件摘要(MD5)")
    @Column(length = 32)
    private String fileMd5;

    /**
     * 存储类型
     */
    @Comment("存储类型")
    @Column(nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    private FileStorageType storageType;

    /**
     * 相对存储根目录的唯一路径键
     */
    @Comment("存储路径键")
    @Column(length = 1024)
    private String storageKey;

    /**
     * 文件摘要 (SHA-256)
     */
    @Comment("文件摘要(SHA-256)")
    @Column(length = 64)
    private String sha256;

    /**
     * 文件业务用途分类
     */
    @Comment("业务用途分类")
    @Column(length = 30)
    @Enumerated(EnumType.STRING)
    private FileBizType bizType = FileBizType.PAPER_SOURCE;

}
