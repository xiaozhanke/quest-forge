package com.xiaozhanke.questforge.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import lombok.Data;

/**
 * 情境大题写时复制（另存为新大题）请求参数
 * <p>支持在深拷贝原大题及全部递进子问的同时，一并应用新大题标题、开篇材料或某道子问的修改内容。</p>
 *
 * @author xiaozhanke
 */
@Data
@Schema(description = "情境大题克隆保存参数")
public class QuestionGroupCloneDTO {

    @Schema(description = "新大题标题（可选，不传则沿用原标题）")
    private String title;

    @Schema(description = "新大题开篇共享材料（可选，不传则沿用原材料）")
    private String sharedMaterial;

    @Schema(description = "本次同步修改的原属子问 ID（可选）")
    private Long editedQuestionId;

    @Valid
    @Schema(description = "对目标子问应用的修改载荷（与 editedQuestionId 配套使用）")
    private QuestionSaveDTO editedQuestion;

}
