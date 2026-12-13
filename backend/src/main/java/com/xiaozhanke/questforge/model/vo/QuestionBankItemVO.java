package com.xiaozhanke.questforge.model.vo;

import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;
import com.xiaozhanke.questforge.enums.CognitiveLevel;
import com.xiaozhanke.questforge.enums.ContextType;
import com.xiaozhanke.questforge.enums.DifficultyLevel;
import com.xiaozhanke.questforge.enums.Grade;
import com.xiaozhanke.questforge.enums.PaperType;
import com.xiaozhanke.questforge.enums.QuestionType;
import com.xiaozhanke.questforge.enums.ReviewStatus;
import com.xiaozhanke.questforge.enums.Subject;
import com.xiaozhanke.questforge.enums.ThinkingLevel;
import com.xiaozhanke.questforge.model.base.BaseVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 新版题库母题视图对象
 *
 * @author xiaozhanke
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "题库母题视图")
public class QuestionBankItemVO extends BaseVO {

    @Schema(description = "在当前试卷题组中替换的原槽位子题 ID（仅按卷单题替换时返回）")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long originalSubQuestionId;

    @Schema(description = "所属情境题组 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long groupId;

    @Schema(description = "所属情境题组标题")
    private String groupTitle;

    @Schema(description = "所属情境题组共享材料")
    private String sharedMaterial;

    @Schema(description = "题组内子问序号")
    private Integer subOrder;

    @Schema(description = "局部补充材料")
    private String localMaterial;

    @Schema(description = "学科")
    private Subject subject;

    @Schema(description = "年级")
    private Grade grade;

    @Schema(description = "题型")
    private QuestionType questionType;

    @Schema(description = "题干")
    private String stem;

    @Schema(description = "选项 JSON")
    private String options;

    @Schema(description = "标准答案")
    private String answer;

    @Schema(description = "分步采分点评分标准 JSON")
    private String scoringRubric;

    @Schema(description = "解析")
    private String analysis;

    @Schema(description = "难度系数 P 值")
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

    @Schema(description = "是否已 AI 预标注")
    private Boolean aiAnnotated;

    @Schema(description = "审核人")
    private String reviewedBy;

    @Schema(description = "审核时间")
    private LocalDateTime reviewedTime;

    @Schema(description = "关联知识点 ID 列表")
    private List<Long> knowledgePointIds;

    @Schema(description = "关联知识点名称列表")
    private List<String> knowledgePointNames;

}
