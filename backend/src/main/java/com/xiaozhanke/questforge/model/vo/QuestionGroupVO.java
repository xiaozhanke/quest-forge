package com.xiaozhanke.questforge.model.vo;

import com.xiaozhanke.questforge.constant.enums.ContextType;
import com.xiaozhanke.questforge.constant.enums.Grade;
import com.xiaozhanke.questforge.constant.enums.PaperType;
import com.xiaozhanke.questforge.constant.enums.ReviewStatus;
import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.model.base.BaseVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 情境题组视图对象
 *
 * @author xiaozhanke
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "情境题组视图")
public class QuestionGroupVO extends BaseVO {

    @Schema(description = "学科")
    private Subject subject;

    @Schema(description = "年级")
    private Grade grade;

    @Schema(description = "情境主题名称")
    private String title;

    @Schema(description = "共享背景材料")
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

    @Schema(description = "审核人")
    private String reviewedBy;

    @Schema(description = "审核时间")
    private LocalDateTime reviewedTime;

    @Schema(description = "子题列表")
    private List<QuestionBankItemVO> subQuestions;

}
