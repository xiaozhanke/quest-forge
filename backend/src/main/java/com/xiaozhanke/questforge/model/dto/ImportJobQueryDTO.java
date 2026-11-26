package com.xiaozhanke.questforge.model.dto;

import com.xiaozhanke.questforge.constant.enums.ImportFileType;
import com.xiaozhanke.questforge.constant.enums.ImportJobStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 试卷导入任务分页查询条件
 *
 * @author xiaozhanke
 */
@Data
@Schema(description = "试卷导入任务查询参数")
public class ImportJobQueryDTO {

    @Schema(description = "任务状态")
    private ImportJobStatus status;

    @Schema(description = "原文件类型")
    private ImportFileType fileType;

    @Schema(description = "文件名关键词")
    private String keyword;

}
