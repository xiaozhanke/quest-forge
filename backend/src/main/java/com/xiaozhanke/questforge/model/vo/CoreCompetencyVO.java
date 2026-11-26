package com.xiaozhanke.questforge.model.vo;

import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.model.base.BaseVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * 学科核心素养字典视图对象
 *
 * @author xiaozhanke
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "学科核心素养字典")
public class CoreCompetencyVO extends BaseVO {

    @Schema(description = "所属学科")
    private Subject subject;

    @Schema(description = "素养编码")
    private String code;

    @Schema(description = "素养名称")
    private String name;

    @Schema(description = "素养表现说明")
    private String description;

    @Schema(description = "排序序号")
    private Integer sortOrder;

}
