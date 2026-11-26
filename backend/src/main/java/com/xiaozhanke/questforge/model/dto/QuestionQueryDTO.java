package com.xiaozhanke.questforge.model.dto;

import com.xiaozhanke.questforge.constant.enums.CognitiveLevel;
import com.xiaozhanke.questforge.constant.enums.ContextType;
import com.xiaozhanke.questforge.constant.enums.DifficultyLevel;
import com.xiaozhanke.questforge.constant.enums.Grade;
import com.xiaozhanke.questforge.constant.enums.QuestionType;
import com.xiaozhanke.questforge.constant.enums.ReviewStatus;
import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.constant.enums.ThinkingLevel;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 新版题库多维筛选查询条件
 *
 * @author xiaozhanke
 */
@Data
@Schema(description = "新版题库多维查询参数")
public class QuestionQueryDTO {

    @Schema(description = "学科")
    private Subject subject;

    @Schema(description = "年级")
    private Grade grade;

    @Schema(description = "题型")
    private QuestionType questionType;

    @Schema(description = "难度等级")
    private DifficultyLevel difficultyLevel;

    @Schema(description = "认知水平")
    private CognitiveLevel cognitiveLevel;

    @Schema(description = "思维层级")
    private ThinkingLevel thinkingLevel;

    @Schema(description = "情境类型")
    private ContextType contextType;

    @Schema(description = "审核状态")
    private ReviewStatus status;

    @Schema(description = "来源年份")
    private String sourceYear;

    @Schema(description = "来源地区")
    private String sourceRegion;

    @Schema(description = "关联知识点 ID")
    private Long knowledgePointId;

    @Schema(description = "仅查询独立题（不含题组子题）")
    private Boolean standaloneOnly;

    @Schema(description = "关键词（同时模糊匹配题干、解析与题组共享背景材料）")
    private String keyword;

}
