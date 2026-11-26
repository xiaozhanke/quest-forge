package com.xiaozhanke.questforge.model.dto;

import com.xiaozhanke.questforge.constant.enums.CognitiveLevel;
import com.xiaozhanke.questforge.constant.enums.DifficultyLevel;
import com.xiaozhanke.questforge.constant.enums.Grade;
import com.xiaozhanke.questforge.constant.enums.PaperType;
import com.xiaozhanke.questforge.constant.enums.QuestionStatus;
import com.xiaozhanke.questforge.constant.enums.QuestionType;
import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.constant.enums.ThinkingLevel;
import com.xiaozhanke.questforge.model.base.BaseDTO;
import com.xiaozhanke.questforge.model.validation.ValidationGroups;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.math.BigDecimal;

/**
 * 试题数据传输对象
 *
 * @author xiaozhanke
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "试题数据传输对象")
public class PaperQuestionDTO extends BaseDTO {

    /**
     * 学科
     */
    @Schema(description = "学科")
    private Subject subject;

    /**
     * 年级
     */
    @Schema(description = "年级")
    private Grade grade;

    /**
     * 题型
     */
    @Schema(description = "题型")
    @NotNull(message = "题型不能为空", groups = {ValidationGroups.Create.class, ValidationGroups.Update.class})
    private QuestionType questionType;

    /**
     * 难度系数 (P值)
     */
    @Schema(description = "难度系数 (P值)")
    @DecimalMin(value = "0.0", message = "P值不能小于0")
    @DecimalMax(value = "1.0", message = "P值不能大于1")
    private BigDecimal difficultyValue;

    /**
     * 难度等级
     */
    @Schema(description = "难度等级")
    private DifficultyLevel difficultyLevel;

    /**
     * 认知水平
     */
    @Schema(description = "认知水平")
    private CognitiveLevel cognitiveLevel;

    /**
     * 思维层级
     */
    @Schema(description = "思维层级")
    private ThinkingLevel thinkingLevel;

    /**
     * 状态
     */
    @Schema(description = "状态")
    private QuestionStatus status;

    /**
     * 题干内容
     * <p>存储格式：Markdown + LaTeX</p>
     * <p>图片处理：嵌入文件服务URL，如 &lt;img src="/api/files/{id}" /&gt;</p>
     */
    @Schema(description = "题干 (Markdown + LaTeX)")
    private String stem;

    /**
     * 选项内容
     * <p>存储格式：JSON 数组字符串</p>
     * <p>示例：[{"key":"A","content":"选项 A 的内容 (Markdown)"}, ...]</p>
     */
    @Schema(description = "选项 (JSON)")
    private String options;

    /**
     * 答案
     * <p>存储格式：Markdown + LaTeX</p>
     * <p>选择题通常存选项Key（如"A"），主观题存参考答案文本</p>
     */
    @Schema(description = "答案 (Markdown + LaTeX)")
    private String answer;

    /**
     * 解析
     * <p>存储格式：Markdown + LaTeX</p>
     */
    @Schema(description = "解析 (Markdown + LaTeX)")
    private String analysis;

    /**
     * 题号
     */
    @Schema(description = "题号")
    private String questionNo;

    /**
     * 分值
     */
    @Schema(description = "分值")
    private BigDecimal score;

    /**
     * 关联试卷 ID
     */
    @Schema(description = "关联试卷 ID")
    private Long paperId;

    /**
     * 试卷标题
     */
    @Schema(description = "试卷标题")
    private String paperTitle;

    /**
     * 试卷年份
     */
    @Schema(description = "试卷年份")
    private String paperYear;

    /**
     * 试卷地区
     */
    @Schema(description = "试卷地区")
    private String paperRegion;

    /**
     * 试卷类型
     */
    @Schema(description = "试卷类型")
    private PaperType paperType;

    /**
     * 关联章节 ID
     */
    @Schema(description = "关联章节 ID")
    private Long sectionId;

    /**
     * 兼容新版通用关键词查询参数
     */
    @Schema(description = "查询关键词（模糊匹配题干）")
    private String keyword;

}