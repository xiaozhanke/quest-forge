package com.xiaozhanke.questforge.model.vo;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.xiaozhanke.questforge.model.base.BaseVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * 试卷章节/大题视图对象
 *
 * @author xiaozhanke
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "试卷章节/大题")
public class PaperSectionVO extends BaseVO {

    @Schema(description = "所属试卷ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long paperId;

    @Schema(description = "父章节ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long parentId;

    @Schema(description = "章节名称 (如: 一、选择题)")
    private String name;

    @Schema(description = "背景材料 (Markdown)")
    private String material;

    @Schema(description = "排序")
    private Integer sortOrder;
}
