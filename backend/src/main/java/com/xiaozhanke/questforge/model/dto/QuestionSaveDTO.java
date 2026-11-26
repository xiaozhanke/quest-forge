package com.xiaozhanke.questforge.model.dto;

import com.xiaozhanke.questforge.constant.enums.CognitiveLevel;
import com.xiaozhanke.questforge.constant.enums.ContextType;
import com.xiaozhanke.questforge.constant.enums.DifficultyLevel;
import com.xiaozhanke.questforge.constant.enums.Grade;
import com.xiaozhanke.questforge.constant.enums.PaperType;
import com.xiaozhanke.questforge.constant.enums.QuestionType;
import com.xiaozhanke.questforge.constant.enums.ReviewStatus;
import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.constant.enums.ThinkingLevel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 题库母题创建与更新数据传输对象
 *
 * @author xiaozhanke
 */
@Data
@Schema(description = "题库母题保存参数")
public class QuestionSaveDTO {

    @Schema(description = "所属情境题组 ID（为空表示独立单题）")
    private Long groupId;

    @Schema(description = "题组内子问序号")
    private Integer subOrder;

    @Schema(description = "子问前局部补充材料")
    private String localMaterial;

    @Schema(description = "学科")
    private Subject subject;

    @Schema(description = "年级")
    private Grade grade;

    @Schema(description = "题型", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "题型不能为空")
    private QuestionType questionType;

    @Schema(description = "题干 (Markdown + LaTeX)", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "题干不能为空")
    private String stem;

    @Schema(description = "选项 (JSON)")
    private String options;

    @Schema(description = "参考答案")
    private String answer;

    @Schema(description = "分步采分点评分标准 (JSON)")
    private String scoringRubric;

    @Schema(description = "解析")
    private String analysis;

    @Schema(description = "难度系数 P 值 (0.0~1.0)")
    @DecimalMin(value = "0.0", message = "P值不能小于0")
    @DecimalMax(value = "1.0", message = "P值不能大于1")
    private BigDecimal difficultyValue;

    @Schema(description = "难度等级")
    private DifficultyLevel difficultyLevel;

    @Schema(description = "认知水平")
    private CognitiveLevel cognitiveLevel;

    @Schema(description = "思维层级")
    private ThinkingLevel thinkingLevel;

    @Schema(description = "情境类型")
    private ContextType contextType;

    @Schema(description = "学科核心素养标签 JSON")
    private String coreCompetencies;

    @Schema(description = "建议分值")
    private BigDecimal recommendedScore;

    @Schema(description = "来源年份")
    private String sourceYear;

    @Schema(description = "来源地区")
    private String sourceRegion;

    @Schema(description = "来源试卷类型")
    private PaperType sourcePaperType;

    @Schema(description = "审核状态")
    private ReviewStatus status;

    @Schema(description = "关联知识点 ID 列表")
    private List<Long> knowledgePointIds;

}
