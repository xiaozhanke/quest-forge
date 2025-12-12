package com.xiaozhanke.questforge.model.vo;

import com.xiaozhanke.questforge.constant.FileStorageType;
import com.xiaozhanke.questforge.model.base.BaseVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * 文件记录视图对象
 *
 * @author xiaozhanke
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "文件记录")
public class FileRecordVO extends BaseVO {

    @Schema(description = "原始文件名")
    private String originalName;

    @Schema(description = "存储文件名")
    private String storedName;

    @Schema(description = "文件相对路径")
    private String relativePath;

    @Schema(description = "文件扩展名")
    private String extension;

    @Schema(description = "内容类型")
    private String contentType;

    @Schema(description = "文件大小（字节）")
    private Long fileSize;

    @Schema(description = "文件摘要(MD5)")
    private String fileMd5;

    @Schema(description = "存储类型")
    private FileStorageType storageType;

    @Schema(description = "访问链接")
    private String url;
}
