package com.xiaozhanke.questforge.model.vo;

import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;
import com.xiaozhanke.questforge.enums.PaperItemType;
import com.xiaozhanke.questforge.model.base.BaseVO;
import com.xiaozhanke.questforge.model.dto.SubItemOverrideDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 试卷编排项视图对象
 * <p>同时展开所引用的独立母题或情境题组及其子题详情，供前端组卷预览与细目表展示使用。</p>
 *
 * @author xiaozhanke
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "试卷编排项视图")
public class PaperItemVO extends BaseVO {

    @Schema(description = "所属试卷 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long paperId;

    @Schema(description = "所属大题栏目 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long sectionId;

    @Schema(description = "所属大题栏目名称")
    private String sectionName;

    @Schema(description = "编排项类型 (STANDALONE / GROUP)")
    private PaperItemType itemType;

    @Schema(description = "独立母题 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long questionId;

    @Schema(description = "情境题组 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long groupId;

    @Schema(description = "卷面显示题号")
    private String displayNo;

    @Schema(description = "本卷赋予该项的总分")
    private BigDecimal score;

    @Schema(description = "子问分值微调、显隐与单题替换配置")
    private Map<String, SubItemOverrideDTO> subItemOverrides;

    @Schema(description = "本卷覆写的情境题组标题（可选）")
    private String overrideTitle;

    @Schema(description = "本卷覆写的情境题组开篇共享背景材料（可选）")
    private String overrideSharedMaterial;

    @Schema(description = "卷内排序序号")
    private Integer sortOrder;

    @Schema(description = "独立母题详情（itemType=STANDALONE 时返回）")
    private QuestionBankItemVO question;

    @Schema(description = "情境题组详情（itemType=GROUP 时返回）")
    private QuestionGroupVO group;

}
