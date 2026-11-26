package com.xiaozhanke.questforge.model.dto;

import com.xiaozhanke.questforge.constant.enums.ContextType;
import com.xiaozhanke.questforge.constant.enums.Grade;
import com.xiaozhanke.questforge.constant.enums.PaperType;
import com.xiaozhanke.questforge.constant.enums.ReviewStatus;
import com.xiaozhanke.questforge.constant.enums.Subject;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

/**
 * 情境题组创建与更新数据传输对象
 *
 * @author xiaozhanke
 */
@Data
@Schema(description = "情境题组保存参数")
public class QuestionGroupSaveDTO {

    @Schema(description = "学科")
    private Subject subject;

    @Schema(description = "年级")
    private Grade grade;

    @Schema(description = "情境主题名称", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "情境题组标题不能为空")
    private String title;

    @Schema(description = "共享背景材料 (Markdown + LaTeX)")
    private String sharedMaterial;

    @Schema(description = "情境类型")
    private ContextType contextType;

    @Schema(description = "来源年份")
    private String sourceYear;

    @Schema(description = "来源地区")
    private String sourceRegion;

    @Schema(description = "来源试卷类型")
    private PaperType sourcePaperType;

    @Schema(description = "审核状态")
    private ReviewStatus status;

    @Valid
    @Schema(description = "题组下属递进式子题列表")
    private List<QuestionSaveDTO> subQuestions;

}
