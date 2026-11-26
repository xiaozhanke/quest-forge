package com.xiaozhanke.questforge.model.vo;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.xiaozhanke.questforge.constant.enums.ImportFileType;
import com.xiaozhanke.questforge.constant.enums.ImportJobStatus;
import com.xiaozhanke.questforge.model.base.BaseVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * 试卷导入任务视图对象
 *
 * @author xiaozhanke
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "试卷导入任务")
public class ImportJobVO extends BaseVO {

    @Schema(description = "原文件记录 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long sourceFileId;

    @Schema(description = "原文件名")
    private String fileName;

    @Schema(description = "原文件类型")
    private ImportFileType fileType;

    @Schema(description = "Doc Worker 异步任务 ID")
    private String workerTaskId;

    @Schema(description = "任务状态")
    private ImportJobStatus status;

    @Schema(description = "进度百分比 (0~100)")
    private Integer progress;

    @Schema(description = "失败错误信息")
    private String errorMessage;

    @Schema(description = "原始 Markdown（图片路径已重写）")
    private String rawMarkdown;

    @Schema(description = "教师工坊校对稿 Markdown")
    private String editedMarkdown;

    @Schema(description = "结构化入库生成的试卷 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long generatedPaperId;

    @Schema(description = "创建人")
    private String creator;

}
