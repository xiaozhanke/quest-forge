package com.xiaozhanke.questforge.blueprint;

import com.xiaozhanke.questforge.constant.enums.ExamSpec;
import com.xiaozhanke.questforge.constant.enums.Subject;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 预设组卷蓝图模板视图对象
 *
 * @author xiaozhanke
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "预设考试蓝图模板")
public class BlueprintTemplateVO {

    @Schema(description = "模板唯一编码")
    private String code;

    @Schema(description = "模板显示名称")
    private String name;

    @Schema(description = "适用学科（为空表示通用模板）")
    private Subject subject;

    @Schema(description = "考试规格")
    private ExamSpec examSpec;

    @Schema(description = "模板说明")
    private String description;

    @Schema(description = "蓝图指标配置")
    private BlueprintConfigDTO config;

}
