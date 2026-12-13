package com.xiaozhanke.questforge.model.vo.chat;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 试卷 AI 对话参考文件附件视图对象
 *
 * @author xiaozhanke
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "试卷 AI 对话参考文件附件视图对象")
public class PaperChatAttachmentVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "附件主键 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @Schema(description = "关联试卷 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long paperId;

    @Schema(description = "原始文件名")
    private String originalFilename;

    @Schema(description = "文件 MIME 类型")
    private String contentType;

    @Schema(description = "文件大小（字节）")
    private Long fileSize;

    @Schema(description = "DeepSeek 解析用途 (text_recognition / rich_layout_recognition)")
    private String parsePurpose;

    @Schema(description = "DeepSeek Files API 返回的 file_id")
    private String deepseekFileId;

    @Schema(description = "上传时间")
    private LocalDateTime createTime;

}
