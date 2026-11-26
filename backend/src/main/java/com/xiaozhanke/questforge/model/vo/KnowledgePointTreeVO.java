package com.xiaozhanke.questforge.model.vo;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.xiaozhanke.questforge.constant.enums.CognitiveLevel;
import com.xiaozhanke.questforge.constant.enums.ModuleType;
import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.model.base.BaseVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.util.ArrayList;
import java.util.List;

/**
 * 知识点树形节点视图对象
 *
 * @author xiaozhanke
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "知识点树节点")
public class KnowledgePointTreeVO extends BaseVO {

    @Schema(description = "知识点名称")
    private String name;

    @Schema(description = "父知识点 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long parentId;

    @Schema(description = "所属学科")
    private Subject subject;

    @Schema(description = "认知水平要求")
    private CognitiveLevel cognitiveLevel;

    @Schema(description = "课标描述")
    private String description;

    @Schema(description = "层级深度")
    private Integer level;

    @Schema(description = "同级排序")
    private Integer sortOrder;

    @Schema(description = "课程模块类型")
    private ModuleType moduleType;

    @Schema(description = "课程标准对应条目")
    private String curriculumStandard;

    @Schema(description = "子节点列表")
    private List<KnowledgePointTreeVO> children = new ArrayList<>();

}
