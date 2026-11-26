package com.xiaozhanke.questforge.model.dto;

import com.xiaozhanke.questforge.constant.enums.CognitiveLevel;
import com.xiaozhanke.questforge.constant.enums.ModuleType;
import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.model.base.BaseDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * 知识点创建与更新数据传输对象
 *
 * @author xiaozhanke
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "知识点保存参数")
public class KnowledgePointDTO extends BaseDTO {

    @Schema(description = "知识点名称", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "知识点名称不能为空")
    private String name;

    @Schema(description = "父知识点 ID")
    private Long parentId;

    @Schema(description = "所属学科", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "学科不能为空")
    private Subject subject;

    @Schema(description = "认知水平要求")
    private CognitiveLevel cognitiveLevel;

    @Schema(description = "课标描述")
    private String description;

    @Schema(description = "层级深度")
    private Integer level;

    @Schema(description = "同级排序")
    private Integer sortOrder;

    @Schema(description = "课程模块类型")
    private ModuleType moduleType;

    @Schema(description = "课程标准对应条目")
    private String curriculumStandard;

}
