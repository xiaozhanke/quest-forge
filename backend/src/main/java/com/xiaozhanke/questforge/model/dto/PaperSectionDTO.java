package com.xiaozhanke.questforge.model.dto;

import com.xiaozhanke.questforge.model.base.BaseDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * 试卷章节/大题数据传输对象
 *
 * @author xiaozhanke
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "试卷章节/大题数据传输对象")
public class PaperSectionDTO extends BaseDTO {

    @Schema(description = "所属试卷 ID")
    private Long paperId;

    @Schema(description = "父章节 ID")
    private Long parentId;

    @Schema(description = "章节名称 (如: 一、选择题)")
    private String name;

    @Schema(description = "背景材料 (Markdown)")
    private String material;

    @Schema(description = "排序")
    private Integer sortOrder;
}
