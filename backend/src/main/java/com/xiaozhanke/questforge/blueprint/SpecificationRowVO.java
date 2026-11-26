package com.xiaozhanke.questforge.blueprint;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.xiaozhanke.questforge.constant.enums.CognitiveLevel;
import com.xiaozhanke.questforge.constant.enums.ContextType;
import com.xiaozhanke.questforge.constant.enums.DifficultyLevel;
import com.xiaozhanke.questforge.constant.enums.PaperItemType;
import com.xiaozhanke.questforge.constant.enums.QuestionType;
import com.xiaozhanke.questforge.constant.enums.ThinkingLevel;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * 多维细目表逐题明细行视图对象
 *
 * @author xiaozhanke
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "多维细目表逐题明细行")
public class SpecificationRowVO {

    @Schema(description = "试卷编排项 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long itemId;

    @Schema(description = "所属大题栏目名称")
    private String sectionName;

    @Schema(description = "卷面题号")
    private String displayNo;

    @Schema(description = "编排项类型")
    private PaperItemType itemType;

    @Schema(description = "所属情境题组主题（若为题组子题）")
    private String groupTitle;

    @Schema(description = "母题 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long questionId;

    @Schema(description = "题型编码")
    private QuestionType questionType;

    @Schema(description = "题型中文名称")
    private String questionTypeLabel;

    @Schema(description = "本卷分值")
    private BigDecimal score;

    @Schema(description = "预估难度系数 P 值")
    private BigDecimal difficultyValue;

    @Schema(description = "难度等级")
    private DifficultyLevel difficultyLevel;

    @Schema(description = "难度等级名称")
    private String difficultyLevelLabel;

    @Schema(description = "认知水平")
    private CognitiveLevel cognitiveLevel;

    @Schema(description = "认知水平名称")
    private String cognitiveLevelLabel;

    @Schema(description = "思维层级")
    private ThinkingLevel thinkingLevel;

    @Schema(description = "思维层级名称")
    private String thinkingLevelLabel;

    @Schema(description = "情境类型")
    private ContextType contextType;

    @Schema(description = "情境类型名称")
    private String contextTypeLabel;

    @Schema(description = "学科核心素养列表")
    private List<String> coreCompetencies;

    @Schema(description = "关联知识点列表")
    private List<String> knowledgePoints;

    @Schema(description = "涉及课程模块类型")
    private List<String> moduleTypes;

    @Schema(description = "题干摘要")
    private String stemPreview;

}
