package com.xiaozhanke.questforge.model.vo;

import com.xiaozhanke.questforge.enums.ImportFileType;
import com.xiaozhanke.questforge.enums.ImportJobStatus;
import com.xiaozhanke.questforge.enums.WorkspaceActivityType;
import com.xiaozhanke.questforge.enums.WorkspaceBizType;
import com.xiaozhanke.questforge.model.base.BaseVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 工作台业务动态视图对象（统一承载试卷导入任务实时快照与工坊自组试卷动态）
 *
 * @author xiaozhanke
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "工作台业务动态")
public class WorkspaceActivityVO extends BaseVO {

    @Schema(description = "操作人用户名")
    private String actorUsername;

    @Schema(description = "操作人昵称")
    private String actorNickname;

    @Schema(description = "动态类型")
    private WorkspaceActivityType activityType;

    @Schema(description = "动态标题")
    private String title;

    @Schema(description = "动态描述（导入进行中/待校对/失败显示文件名，已完成与自组卷显示试卷名）")
    private String description;

    @Schema(description = "关联业务类型")
    private WorkspaceBizType bizType;

    @Schema(description = "关联业务 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long bizId;

    @Schema(description = "业务排序与展示时间（导入为最新状态时间，自组卷为创建时间）")
    private LocalDateTime eventTime;

    @Schema(description = "关联导入任务实时状态（仅 IMPORT_JOB 类型返回）")
    private ImportJobStatus importStatus;

    @Schema(description = "关联导入任务实时进度 0~100（仅 IMPORT_JOB 类型返回）")
    private Integer importProgress;

    @Schema(description = "关联导入原文件类型（仅 IMPORT_JOB 类型返回）")
    private ImportFileType fileType;

    @Schema(description = "导入生成试卷 ID（已完成导入时返回）")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long generatedPaperId;

    @Schema(description = "导入失败错误信息（失败导入时返回）")
    private String errorMessage;

    @Schema(description = "扩展上下文元数据")
    private Map<String, Object> metadata;

}
